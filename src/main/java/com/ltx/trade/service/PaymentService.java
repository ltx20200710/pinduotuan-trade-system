package com.ltx.trade.service;
import com.ltx.trade.common.BizException;
import com.ltx.trade.common.PaySignature;
import com.ltx.trade.domain.Models.Order;
import com.ltx.trade.domain.Models.PaymentOrder;
import com.ltx.trade.repo.TradeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Set;
import java.util.UUID;
/**
 * 支付链路：创建支付单 -> 渠道回调 -> 验签落账。
 * 回调校验顺序：字段完整性 -> 时间戳窗口（±5 分钟防重放）-> HMAC-SHA256 验签
 * -> 支付单存在 -> 订单号/金额与支付单核对 -> 状态机条件落账（重复回调幂等）。
 * 支付单流转与订单落账（库存实扣/事件/outbox）在同一事务内完成；
 * 关单后回调由订单状态机走退款补偿，支付单记 COMPENSATED。
 * 回调密钥来自环境变量 PAY_CALLBACK_SECRET；prod 未配置或过短拒绝启动（fail-fast），
 * local 使用明确标注的开发密钥并告警。渠道通知在本地由服务端按同一签名规范生成，
 * 验签与落账逻辑与真实渠道回调完全一致。
 */
@Service
public class PaymentService {
    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    static final String DEV_SECRET = "local-dev-only-pay-callback-secret-do-not-use-in-production";
    static final long TIMESTAMP_WINDOW_SECONDS = 300;
    private final TradeRepository repo;
    private final OrderService orders;
    private final TransactionTemplate tx;
    private final String secret;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.ltx.trade.config.TradeMetrics metrics;
    public PaymentService(TradeRepository repo, OrderService orders, PlatformTransactionManager tm,
                          @Value("${trade.pay.callback-secret:}") String configured, Environment env) {
        boolean prod = Set.of(env.getActiveProfiles()).contains("prod")
                || (env.getActiveProfiles().length == 0 && Set.of(env.getDefaultProfiles()).contains("prod"));
        String value = configured == null ? "" : configured.trim();
        if (value.isEmpty() || DEV_SECRET.equals(value)) {
            if (prod) throw new IllegalStateException(
                    "prod profile 必须通过环境变量 PAY_CALLBACK_SECRET 配置支付回调密钥，拒绝启动");
            log.warn("未设置 PAY_CALLBACK_SECRET，正在使用本地开发密钥（仅限非生产环境，生产部署必须注入 PAY_CALLBACK_SECRET）");
            value = DEV_SECRET;
        } else if (value.length() < 32) {
            throw new IllegalStateException("PAY_CALLBACK_SECRET 长度不足 32 位，拒绝启动");
        }
        this.repo = repo; this.orders = orders; this.tx = new TransactionTemplate(tm); this.secret = value;
    }
    /** 渠道回调报文（金额单位分，timestamp 为秒级 epoch，signature 为 HMAC-SHA256 十六进制）。 */
    public record Callback(String paymentNo, String orderNo, Long amount, String status,
                           String channelTxnNo, Long timestamp, String signature) {}
    public record CallbackResult(String paymentNo, String orderNo, String paymentStatus, String orderStatus) {}

    /** 创建支付单：金额取订单应付金额，渠道走白名单校验。已支付订单不再新建支付单。 */
    public PaymentOrder createPayment(long userId, String orderNo, String channel) {
        String payChannel = OrderService.normalizeChannel(channel);
        Order o = orders.detail(orderNo);
        if (o.userId() != userId) throw BizException.forbidden("无权操作他人订单");
        if ("PAID".equals(o.status())) throw BizException.conflict("订单已支付，请勿重复支付");
        if ("REFUNDED".equals(o.status()) || "COMPENSATED".equals(o.status()))
            throw BizException.conflict("订单已退款/补偿，不能再支付");
        String paymentNo = "PAY" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
                + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
        repo.insertPaymentOrder(paymentNo, o.orderNo(), userId, payChannel, o.payAmount());
        log.info("event=payment_created paymentNo={} orderNo={} channel={} amount={} result=CREATED",
                paymentNo, o.orderNo(), payChannel, o.payAmount());
        return repo.findPaymentByNo(paymentNo).orElseThrow();
    }

    /**
     * 收银台确认支付：生成渠道回调报文并签名后走与外部回调完全相同的验签落账路径。
     * 兼容旧接口契约 {success, channel}：内部先建支付单再回调落账。
     */
    public Order confirmPayment(long userId, String orderNo, boolean success, String channel) {
        Order o = orders.detail(orderNo);
        if (o.userId() != userId) throw BizException.forbidden("无权操作他人订单");
        if ("PAID".equals(o.status())) return o; // 已支付重复点击幂等返回，不新建支付单
        PaymentOrder p = createPayment(userId, orderNo, channel);
        handleCallback(signedCallback(p, success));
        return orders.detail(orderNo);
    }
    /** 按支付单确认（两步契约：先建支付单，再确认）；仅支付单本人可确认。 */
    public Order confirmPaymentByNo(long userId, String paymentNo, boolean success) {
        PaymentOrder p = repo.findPaymentByNo(paymentNo)
                .orElseThrow(() -> BizException.notFound("支付单不存在"));
        if (p.userId() != userId) throw BizException.forbidden("无权操作他人支付单");
        if (!"CREATED".equals(p.status())) return orders.detail(p.orderNo()); // 已落账重复确认幂等
        handleCallback(signedCallback(p, success));
        return orders.detail(p.orderNo());
    }
    private Callback signedCallback(PaymentOrder p, boolean success) {
        String status = success ? "SUCCESS" : "FAILED";
        String txnNo = "TXN" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase();
        long ts = Instant.now().getEpochSecond();
        String sig = PaySignature.sign(secret, p.paymentNo(), p.orderNo(), p.amount(), status, ts, txnNo);
        return new Callback(p.paymentNo(), p.orderNo(), p.amount(), status, txnNo, ts, sig);
    }

    /** 渠道回调入口：验签 -> 核对 -> 落账。伪造/篡改/过期一律拒绝且不改变任何状态。 */
    public CallbackResult handleCallback(Callback cb) {
        if (cb == null || cb.paymentNo() == null || cb.orderNo() == null || cb.amount() == null
                || cb.status() == null || cb.timestamp() == null || cb.signature() == null)
            throw BizException.badRequest("支付回调参数不完整");
        if (!Set.of("SUCCESS", "FAILED").contains(cb.status()))
            throw BizException.badRequest("支付回调状态不合法");
        long now = Instant.now().getEpochSecond();
        if (Math.abs(now - cb.timestamp()) > TIMESTAMP_WINDOW_SECONDS) {
            log.warn("event=pay_callback_rejected paymentNo={} orderNo={} reason=timestamp_out_of_window",
                    cb.paymentNo(), cb.orderNo());
            throw BizException.badRequest("支付回调时间戳超出有效窗口");
        }
        if (!PaySignature.verify(secret, cb.paymentNo(), cb.orderNo(), cb.amount(), cb.status(),
                cb.timestamp(), cb.channelTxnNo(), cb.signature())) {
            log.warn("event=pay_callback_rejected paymentNo={} orderNo={} reason=signature_invalid",
                    cb.paymentNo(), cb.orderNo());
            throw BizException.unauthorized("支付回调验签失败");
        }
        PaymentOrder p = repo.findPaymentByNo(cb.paymentNo())
                .orElseThrow(() -> BizException.notFound("支付单不存在"));
        if (!p.orderNo().equals(cb.orderNo()))
            throw BizException.badRequest("回调订单号与支付单不一致");
        if (p.amount() != cb.amount()) {
            log.warn("event=pay_callback_rejected paymentNo={} orderNo={} reason=amount_mismatch",
                    cb.paymentNo(), cb.orderNo());
            throw BizException.badRequest("回调金额与支付单不一致");
        }
        boolean success = "SUCCESS".equals(cb.status());
        // 已落账支付单的重复回调：幂等返回成功，不重复落账
        if (("PAID".equals(p.status()) || "COMPENSATED".equals(p.status()) || "REFUNDED".equals(p.status())) && success)
            return result(p);
        if ("FAILED".equals(p.status()) && !success) return result(p);
        if (!"CREATED".equals(p.status()))
            throw BizException.conflict("支付单状态不可流转：" + p.status());
        CallbackResult settled = tx.execute(s -> {
            Order before = orders.detail(p.orderNo());
            // 先占支付单状态机（条件更新），并发重复回调只有一个能进入落账
            String target = success ? "PAID" : "FAILED";
            if (repo.transitPayment(p.paymentNo(), target, cb.channelTxnNo()) != 1) return null;
            // 若另一张支付单已完成支付（或已退款/已补偿），本张重复支付单立即走退款补偿，避免重复扣款
            if (success && Set.of("PAID", "REFUNDED", "COMPENSATED").contains(before.status())) {
                repo.markPaymentCompensated(p.paymentNo());
                orders.recordDuplicatePayCompensation(p.orderNo(), p.paymentNo(), p.channel(), p.amount());
                return new CallbackResult(p.paymentNo(), p.orderNo(), "COMPENSATED", before.status());
            }
            Order o = orders.payCallback(p.orderNo(), success, p.channel());
            if (success && "COMPENSATED".equals(o.status())) {
                // 关单后回调：订单已走退款补偿，支付单同步记 COMPENSATED
                repo.markPaymentCompensated(p.paymentNo());
                return new CallbackResult(p.paymentNo(), p.orderNo(), "COMPENSATED", o.status());
            }
            return new CallbackResult(p.paymentNo(), p.orderNo(), target, o.status());
        });
        if (settled == null) { // 并发重复回调：对方已落账，幂等返回当前状态
            return result(repo.findPaymentByNo(p.paymentNo()).orElseThrow());
        }
        if (metrics != null) metrics.recordPaymentCallback(settled.paymentStatus(), p.channel());
        log.info("event=pay_callback_settled paymentNo={} orderNo={} amount={} paymentStatus={} orderStatus={}",
                settled.paymentNo(), settled.orderNo(), p.amount(), settled.paymentStatus(), settled.orderStatus());
        return settled;
    }
    private CallbackResult result(PaymentOrder p) {
        return new CallbackResult(p.paymentNo(), p.orderNo(), p.status(), orders.detail(p.orderNo()).status());
    }
}
