package com.ltx.trade.service;
import com.ltx.trade.common.BizException;
import com.ltx.trade.discount.DiscountEngine;
import com.ltx.trade.domain.Models.*;
import com.ltx.trade.repo.TradeRepository;
import com.ltx.trade.stock.StockGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
/**
 * 交易核心：试算 -> 锁单 -> 支付结算 -> 超时关单/退单补偿。
 * 库存顺序：前置校验 -> 网关原子预扣(Lua语义) -> DB条件更新最终校验+订单+outbox同事务
 *           -> 任一失败回滚预扣；支付实扣，超时/失败/退单释放。验收等式：可用+锁定+已售=总量。
 */
@Service
public class OrderService {
    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private final TradeRepository repo;
    private final AsyncDataLoader loader;
    private final DiscountEngine discount;
    private final StockGateway stockGateway;
    private final MessageService messages;
    private final TransactionTemplate tx;
    private final int expireMinutes;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.ltx.trade.config.TradeMetrics metrics;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.ltx.trade.lock.DistributedLock distributedLock;
    public OrderService(TradeRepository repo, AsyncDataLoader loader, DiscountEngine discount,
                        StockGateway stockGateway, MessageService messages,
                        PlatformTransactionManager tm,
                        @Value("${trade.order-expire-minutes:15}") int expireMinutes) {
        this.repo = repo; this.loader = loader; this.discount = discount;
        this.stockGateway = stockGateway; this.messages = messages;
        this.tx = new TransactionTemplate(tm); this.expireMinutes = expireMinutes;
    }
    /** 收货信息：三项要么全部不传（到店自提/后续补充），要么完整填写。 */
    public record Receiver(String name, String phone, String address) {
        private static final Pattern PHONE = Pattern.compile("^1[3-9]\\d{9}$");
        public static Receiver of(String name, String phone, String address) {
            String n = blankToNull(name), ph = blankToNull(phone), ad = blankToNull(address);
            if (n == null && ph == null && ad == null) return new Receiver(null, null, null);
            if (n == null || ph == null || ad == null)
                throw BizException.badRequest("收货信息不完整，请完整填写收货人、手机号与收货地址");
            if (!PHONE.matcher(ph).matches()) throw BizException.badRequest("收货手机号格式不正确");
            if (n.length() > 64) throw BizException.badRequest("收货人姓名不能超过 64 个字符");
            if (ad.length() > 255) throw BizException.badRequest("收货地址不能超过 255 个字符");
            return new Receiver(n, ph, ad);
        }
        private static String blankToNull(String v) { return v == null || v.isBlank() ? null : v.trim(); }
    }
    public DiscountEngine.TrialResult trial(long userId, long activityId, int quantity) {
        AsyncDataLoader.Loaded d = loader.loadParallel(userId, activityId);
        requireActivityOpen(d.activity());
        return discount.trial(d.user(), d.product(), d.activity(), quantity);
    }
    private void requireActivityOpen(Activity a) {
        if (!"OPEN".equals(a.status())) throw BizException.conflict("活动未开放");
        LocalDateTime now = LocalDateTime.now();
        if (a.startTime() != null && now.isBefore(a.startTime())) throw BizException.conflict("活动尚未开始");
        if (a.endTime() != null && now.isAfter(a.endTime())) throw BizException.conflict("活动已结束");
    }
    public Order createOrder(long userId, long activityId, int quantity, String requestId) {
        return createOrder(userId, activityId, quantity, requestId, Receiver.of(null, null, null));
    }
    public Order createOrder(long userId, long activityId, int quantity, String requestId, Receiver receiver) {
        long startNanos = System.nanoTime();
        Receiver rcv = receiver == null ? Receiver.of(null, null, null) : receiver;
        if (requestId == null || requestId.isBlank()) requestId = UUID.randomUUID().toString();
        var existing = repo.findOrderByRequestId(requestId);
        if (existing.isPresent()) {
            if (metrics != null) metrics.recordOrderLock(System.nanoTime() - startNanos, "idempotent");
            return existing.get(); // 幂等键命中：重复提交返回原单
        }
        AsyncDataLoader.Loaded d = loader.loadParallel(userId, activityId);
        requireActivityOpen(d.activity());
        DiscountEngine.TrialResult trial = discount.trial(d.user(), d.product(), d.activity(), quantity);
        long reserve = stockGateway.tryReserve(activityId, userId, quantity);
        if (reserve == -3) { // 用户标记已存在：返回其进行中订单（重复提交只成一单）
            if (metrics != null) metrics.recordOrderLock(System.nanoTime() - startNanos, "duplicate_user");
            return repo.findActiveOrder(userId, activityId)
                    .orElseThrow(() -> BizException.conflict("已参与该拼团，请勿重复下单"));
        }
        if (reserve == -1) {
            if (metrics != null) metrics.recordOrderLock(System.nanoTime() - startNanos, "out_of_stock");
            throw BizException.conflict("库存不足");
        }
        if (reserve == -2) {
            if (metrics != null) metrics.recordOrderLock(System.nanoTime() - startNanos, "not_initialized");
            throw BizException.conflict("库存未初始化");
        }
        String orderNo = "PT" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
                + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String finalRequestId = requestId;
        try {
            Order order = tx.execute(status -> {
                if (repo.lockStockDb(activityId, quantity) == 0)
                    throw BizException.conflict("库存不足(DB最终校验)");
                Order o = new Order(0, orderNo, finalRequestId, userId, activityId, d.product().id(), quantity,
                        trial.originalAmount(), trial.discountAmount(), trial.payAmount(), "LOCKED", "FORMING",
                        null, LocalDateTime.now().plusMinutes(expireMinutes), LocalDateTime.now(),
                        rcv.name(), rcv.phone(), rcv.address());
                repo.insertOrder(o);
                repo.incrementJoined(activityId, quantity);
                repo.insertEvent(orderNo, "ORDER_LOCKED",
                        "订单已锁定，应付 " + yuan(trial.payAmount()) + "，优惠规则：" + ruleName(trial.appliedRule()));
                messages.enqueue("ORDER_CREATED", orderNo,
                        Map.of("orderNo", orderNo, "userId", userId, "payAmount", trial.payAmount()));
                return repo.findOrderByNo(orderNo).orElseThrow();
            });
            try {
                refreshGroupStatus(activityId);
            } catch (RuntimeException ex) {
                log.warn("event=group_status_refresh_failed activityId={} orderNo={}", activityId, orderNo, ex);
            }
            if (metrics != null) metrics.recordOrderLock(System.nanoTime() - startNanos, "locked");
            log.info("event=order_locked orderNo={} userId={} activityId={} payAmount={} result=LOCKED", orderNo, userId, activityId, trial.payAmount());
            return repo.findOrderByNo(orderNo).orElse(order);
        } catch (DuplicateKeyException e) {
            stockGateway.release(activityId, userId, quantity);
            if (metrics != null) metrics.recordOrderLock(System.nanoTime() - startNanos, "idempotent");
            return repo.findOrderByRequestId(finalRequestId)
                    .orElseThrow(() -> BizException.conflict("重复提交冲突"));
        } catch (RuntimeException e) {
            stockGateway.release(activityId, userId, quantity); // DB失败回滚预扣
            if (metrics != null) metrics.recordOrderLock(System.nanoTime() - startNanos, "failed");
            throw e;
        }
    }
    private static final Set<String> PAY_CHANNELS = Set.of("WECHAT", "ALIPAY", "BANK_CARD");
    /** 支付渠道白名单校验；旧客户端的渠道标识统一映射为微信支付，不落库旧标识。 */
    static String normalizeChannel(String channel) {
        if (channel == null || channel.isBlank() || "MOCK".equalsIgnoreCase(channel.trim())) return "WECHAT";
        String c = channel.trim().toUpperCase();
        if (!PAY_CHANNELS.contains(c)) throw BizException.badRequest("不支持的支付渠道");
        return c;
    }
    static String channelName(String channel) { return switch (channel) { case "ALIPAY" -> "支付宝"; case "BANK_CARD" -> "银行卡"; default -> "微信支付"; }; }
    static String yuan(long cents) { return String.format("¥%.2f", cents / 100.0); }
    private static String ruleName(String appliedRule) {
        int i = appliedRule.indexOf('(');
        return i >= 0 && appliedRule.endsWith(")") ? appliedRule.substring(i + 1, appliedRule.length() - 1) : appliedRule;
    }
    /**
     * 支付落账（渠道回调验签通过后由 PaymentService 调用，旧直连调用亦走此状态机）：
     * 状态机条件更新保证重复回调幂等；关单/取消后收到支付走退款补偿。
     * 订单流转 + 库存实扣 + 事件 + outbox 在同一事务内完成。
     */
    public Order payCallback(String orderNo, boolean success, String channel) {
        String payChannel = normalizeChannel(channel);
        Order o = repo.findOrderByNo(orderNo).orElseThrow(() -> BizException.notFound("订单不存在"));
        if ("PAID".equals(o.status())) return o;
        if (!success) {
            Boolean failedNow = tx.execute(s -> {
                if (repo.transitOrder(orderNo, "LOCKED", "PAY_FAILED", payChannel) != 1) return false;
                releaseLockedInTx(o, "PAY_FAILED", "支付未完成，订单已关闭，库存已释放");
                return true;
            });
            if (Boolean.TRUE.equals(failedNow)) {
                afterReleaseLocked(o);
                log.info("event=pay_failed orderNo={} channel={} result=PAY_FAILED", orderNo, payChannel);
            }
            return repo.findOrderByNo(orderNo).orElseThrow();
        }
        Boolean paidNow = tx.execute(s -> {
            if (repo.transitOrder(orderNo, "LOCKED", "PAID", payChannel) != 1) return false;
            repo.soldStockDb(o.activityId(), o.quantity());
            repo.insertEvent(orderNo, "ORDER_PAID", "支付成功，渠道：" + channelName(payChannel));
            messages.enqueue("ORDER_PAID", orderNo, Map.of("orderNo", orderNo));
            return true;
        });
        if (Boolean.TRUE.equals(paidNow)) {
            refreshGroupStatus(o.activityId());
            log.info("event=pay_settled orderNo={} channel={} amount={} result=PAID", orderNo, payChannel, o.payAmount());
            return repo.findOrderByNo(orderNo).orElseThrow();
        }
        Order cur = repo.findOrderByNo(orderNo).orElseThrow();
        if (Set.of("CLOSED_TIMEOUT", "PAY_FAILED", "CANCELLED").contains(cur.status())) {
            // 订单已关闭后支付到达：退款补偿（状态流转+事件+outbox 同事务），不复活订单
            Boolean compensated = tx.execute(s -> {
                if (repo.transitOrder(orderNo, cur.status(), "COMPENSATED", payChannel) != 1) return false;
                repo.insertEvent(orderNo, "REFUND_COMPENSATION", "订单关闭后收到支付，已触发原路退款补偿");
                messages.enqueue("REFUND_COMPENSATION", orderNo, Map.of("orderNo", orderNo));
                return true;
            });
            if (Boolean.TRUE.equals(compensated))
                log.warn("event=refund_compensation orderNo={} channel={} fromStatus={} result=COMPENSATED",
                        orderNo, payChannel, cur.status());
            return repo.findOrderByNo(orderNo).orElseThrow();
        }
        return cur;
    }
    /**
     * 取消订单：仅本人、仅未支付（LOCKED）订单可取消；条件流转保证并发下只成功一次，
     * 成功后回补库存、回退参团人数、清除下单标记，并写入订单事件与 outbox 消息。
     * 已取消订单重复取消直接返回（幂等）；已支付订单须走退款。
     */
    public Order cancelOrder(long userId, String orderNo) {
        Order o = repo.findOrderByNo(orderNo).orElseThrow(() -> BizException.notFound("订单不存在"));
        if (o.userId() != userId) throw BizException.forbidden("无权操作他人订单");
        if ("CANCELLED".equals(o.status())) return o;
        if ("PAID".equals(o.status())) throw BizException.conflict("订单已支付，如需退单请申请退款");
        Boolean cancelledNow = tx.execute(s -> {
            if (repo.transitOrder(orderNo, "LOCKED", "CANCELLED", null) != 1) return false;
            releaseLockedInTx(o, "ORDER_CANCELLED", "用户取消订单，库存已回补");
            return true;
        });
        if (Boolean.TRUE.equals(cancelledNow)) {
            afterReleaseLocked(o);
            log.info("event=order_cancelled orderNo={} userId={} result=CANCELLED", orderNo, userId);
            return repo.findOrderByNo(orderNo).orElseThrow();
        }
        Order cur = repo.findOrderByNo(orderNo).orElseThrow();
        if ("CANCELLED".equals(cur.status())) return cur;
        throw BizException.conflict("当前状态不可取消：" + cur.status());
    }
    /** 退款：仅已支付（PAID）订单可退款，库存回补、人数回退、标记清除；重复退款幂等。 */
    public Order refund(String orderNo) {
        Order o = repo.findOrderByNo(orderNo).orElseThrow(() -> BizException.notFound("订单不存在"));
        if ("REFUNDED".equals(o.status())) return o;
        Boolean refundedNow = tx.execute(s -> {
            if (repo.transitOrder(orderNo, "PAID", "REFUNDED", null) != 1) return false;
            repo.refundStockDb(o.activityId(), o.quantity());
            repo.incrementJoined(o.activityId(), -o.quantity());
            repo.markPaymentsRefunded(orderNo);
            repo.insertEvent(orderNo, "ORDER_REFUNDED", "退款已完成，款项将原路退回，库存已回补");
            messages.enqueue("ORDER_REFUNDED", orderNo, Map.of("orderNo", orderNo));
            return true;
        });
        if (Boolean.TRUE.equals(refundedNow)) {
            log.info("event=order_refunded orderNo={} amount={} result=REFUNDED", orderNo, o.payAmount());
            stockGateway.release(o.activityId(), o.userId(), o.quantity());
            refreshGroupStatus(o.activityId());
            return repo.findOrderByNo(orderNo).orElseThrow();
        }
        if ("LOCKED".equals(o.status())) throw BizException.conflict("订单尚未支付，可直接取消订单");
        throw BizException.conflict("当前状态不可退款：" + o.status());
    }
    /** 重复支付补偿记录（在调用方事务内执行）：另一张支付单已完成支付时登记补偿事件与 outbox。 */
    public void recordDuplicatePayCompensation(String orderNo, String paymentNo, String channel, long amount) {
        repo.insertEvent(orderNo, "DUPLICATE_PAY_COMPENSATION",
                "检测到重复支付（支付单 " + paymentNo + "），已触发原路退款补偿");
        messages.enqueue("REFUND_COMPENSATION", orderNo,
                Map.of("orderNo", orderNo, "paymentNo", paymentNo, "reason", "DUPLICATE_PAYMENT", "amount", amount));
        log.warn("event=duplicate_pay_compensated orderNo={} paymentNo={} channel={} amount={} result=COMPENSATED",
                orderNo, paymentNo, channel, amount);
    }
    /** 超时关单：扫描过期 LOCKED 订单，状态流转与 DB 库存回补同事务执行。定时任务与测试共用。 */
    public int closeExpiredOrders(LocalDateTime now) {
        int closed = 0;
        for (Order o : repo.findExpiredLocked(now)) {
            Boolean closedNow = tx.execute(s -> {
                if (repo.transitOrder(o.orderNo(), "LOCKED", "CLOSED_TIMEOUT", null) != 1) return false;
                releaseLockedInTx(o, "ORDER_TIMEOUT_CLOSED", "超时未支付，订单已自动关闭，库存已回补");
                return true;
            });
            if (Boolean.TRUE.equals(closedNow)) {
                afterReleaseLocked(o);
                log.info("event=order_timeout_closed orderNo={} result=CLOSED_TIMEOUT", o.orderNo());
                closed++;
            }
        }
        return closed;
    }
    @Scheduled(fixedDelay = 30000)
    public void timeoutScan() {
        Runnable task = () -> {
            int n = closeExpiredOrders(LocalDateTime.now());
            if (n > 0) log.info("超时关单 {} 单", n);
        };
        if (distributedLock != null) distributedLock.runIfAcquired("timeout-scan", 25_000, task);
        else task.run();
    }
    private void releaseLockedInTx(Order o, String event, String detail) {
        repo.releaseStockDb(o.activityId(), o.quantity());
        repo.incrementJoined(o.activityId(), -o.quantity());
        repo.insertEvent(o.orderNo(), event, detail);
        messages.enqueue(event, o.orderNo(), Map.of("orderNo", o.orderNo()));
    }
    private void afterReleaseLocked(Order o) {
        try {
            stockGateway.release(o.activityId(), o.userId(), o.quantity());
        } catch (RuntimeException ex) {
            log.warn("event=stock_gateway_release_failed orderNo={} activityId={}", o.orderNo(), o.activityId(), ex);
        }
        try {
            refreshGroupStatus(o.activityId());
        } catch (RuntimeException ex) {
            log.warn("event=group_status_refresh_failed activityId={} orderNo={}", o.activityId(), o.orderNo(), ex);
        }
    }
    private void refreshGroupStatus(long activityId) {
        repo.findActivity(activityId).ifPresent(a -> {
            String gs = a.joinedCount() >= a.targetSize() ? "SUCCESS" : "FORMING";
            repo.setGroupStatusForActivity(activityId, gs);
        });
    }
    public List<Order> myOrders(long userId) { return repo.listOrdersByUser(userId); }
    public CatalogService.Page<Order> myOrders(long userId, int page, int size) {
        return new CatalogService.Page<>(repo.listOrdersByUser(userId, (page - 1) * size, size),
                repo.countOrdersByUser(userId), page, size);
    }
    /** 按订单号或数字主键解析订单（兼容 /api/orders/{id} 风格路径）。 */
    public Order resolve(String idOrOrderNo) {
        var byNo = repo.findOrderByNo(idOrOrderNo);
        if (byNo.isPresent()) return byNo.get();
        if (idOrOrderNo != null && idOrOrderNo.matches("\\d+")) {
            return repo.findOrderById(Long.parseLong(idOrOrderNo))
                    .orElseThrow(() -> BizException.notFound("订单不存在"));
        }
        throw BizException.notFound("订单不存在");
    }
    public Order detail(String orderNo) {
        return repo.findOrderByNo(orderNo).orElseThrow(() -> BizException.notFound("订单不存在"));
    }
}
