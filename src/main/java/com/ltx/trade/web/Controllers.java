package com.ltx.trade.web;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ltx.trade.common.BizException;
import com.ltx.trade.discount.DiscountEngine;
import com.ltx.trade.domain.Models.*;
import com.ltx.trade.mq.MessageBroker;
import com.ltx.trade.ratelimit.*;
import com.ltx.trade.repo.TradeRepository;
import com.ltx.trade.service.*;
import com.ltx.trade.stock.StockGateway;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
/**
 * REST 接口层：只做参数接收、分页参数解析与归属校验转发，业务规则在服务层。
 * 列表接口默认返回数组（兼容现有前端）；显式传 page/size 时返回 {list,total,page,size}。
 */
public final class Controllers {
    private Controllers() {}
    static long userId(HttpServletRequest req) { return (Long) req.getAttribute("userId"); }
    private record Paging(int page, int size, boolean requested) {}
    private static Paging paging(Integer page, Integer size) {
        if (page == null && size == null) return new Paging(1, Integer.MAX_VALUE, false);
        int p = page == null ? 1 : page;
        int s = size == null ? 20 : size;
        if (p < 1) throw BizException.badRequest("page 须大于等于 1");
        if (s < 1 || s > 100) throw BizException.badRequest("size 须在 1-100 之间");
        return new Paging(p, s, true);
    }

    @RestController
    public static class Health {
        /** 公开健康检查只暴露存活状态，内部组件模式见管理端 /api/admin/system。 */
        @GetMapping("/api/health")
        public Api.Response<Map<String, String>> health() {
            return Api.ok(Map.of("status", "UP"));
        }
    }
    @RestController
    @RequestMapping("/api/auth")
    public static class Auth {
        private final AuthService auth;
        public Auth(AuthService a) { auth = a; }
        public record AuthReq(String username, String password, String nickname) {}
        public record ChangePasswordReq(String oldPassword, String newPassword) {}
        @PostMapping("/register")
        public Api.Response<AuthService.LoginResult> register(@RequestBody AuthReq r) {
            return Api.ok(auth.register(r.username(), r.password(), r.nickname()));
        }
        @PostMapping("/login")
        public Api.Response<AuthService.LoginResult> login(@RequestBody AuthReq r) {
            return Api.ok(auth.login(r.username(), r.password()));
        }
        /** 退出登录：当前 token 立即吊销（黑名单），前端清掉本地 token 即可。 */
        @PostMapping("/logout")
        public Api.Response<String> logout(HttpServletRequest req) {
            String header = req.getHeader("Authorization");
            auth.logout(header != null && header.startsWith("Bearer ") ? header.substring(7) : "");
            return Api.ok("logged-out");
        }
        /** 修改密码：成功后旧 token 全部失效，返回新 token，前端须用返回值替换本地 token。 */
        @PostMapping("/change-password")
        public Api.Response<AuthService.LoginResult> changePassword(@RequestBody ChangePasswordReq r,
                                                                    HttpServletRequest req) {
            return Api.ok(auth.changePassword(userId(req), r.oldPassword(), r.newPassword()));
        }
    }
    @RestController
    public static class Catalog {
        private final CatalogService catalog;
        public Catalog(CatalogService c) { catalog = c; }
        @GetMapping("/api/products")
        public Api.Response<?> products(@RequestParam(required = false) String keyword,
                                        @RequestParam(required = false) String category,
                                        @RequestParam(required = false) Integer page,
                                        @RequestParam(required = false) Integer size) {
            Paging pg = paging(page, size);
            var result = catalog.products(keyword, category, pg.page(), pg.size());
            return Api.ok(pg.requested()
                    ? Api.page(result.list(), result.total(), result.page(), result.size())
                    : result.list());
        }
        @GetMapping("/api/products/{id}")
        public Api.Response<Product> product(@PathVariable long id) { return Api.ok(catalog.product(id)); }
        @GetMapping("/api/activities")
        public Api.Response<?> activities(@RequestParam(required = false) String keyword,
                                          @RequestParam(required = false) String category,
                                          @RequestParam(required = false) Integer page,
                                          @RequestParam(required = false) Integer size) {
            Paging pg = paging(page, size);
            var result = catalog.activities(keyword, category, pg.page(), pg.size());
            List<Map<String, Object>> list = activityViews(result.list());
            return Api.ok(pg.requested() ? Api.page(list, result.total(), result.page(), result.size()) : list);
        }
        @GetMapping("/api/activities/{id}")
        public Api.Response<Map<String, Object>> activity(@PathVariable long id) {
            return Api.ok(activityView(catalog.activity(id)));
        }
        private Map<String, Object> activityView(Activity a) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("activity", a);
            m.put("product", catalog.product(a.productId()));
            m.put("stock", catalog.stock(a.id()));
            return m;
        }
        /** 列表拼装走批量查询（商品/库存各一次 IN 查询），避免 N+1。 */
        private List<Map<String, Object>> activityViews(List<Activity> activities) {
            Map<Long, Product> products = catalog.productsByIds(
                    activities.stream().map(Activity::productId).toList());
            Map<Long, Stock> stocks = catalog.stocksByActivityIds(
                    activities.stream().map(Activity::id).toList());
            return activities.stream().map(a -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("activity", a);
                m.put("product", products.get(a.productId()));
                m.put("stock", stocks.get(a.id()));
                return m;
            }).toList();
        }
    }
    @RestController
    public static class Trade {
        private final OrderService orders;
        private final PaymentService payments;
        private final TradeRepository repo;
        public Trade(OrderService o, PaymentService p, TradeRepository r) { orders = o; payments = p; repo = r; }
        public record TrialReq(long activityId, int quantity) {}
        public record CreateReq(long activityId, int quantity, String requestId,
                                String receiverName, String receiverPhone, String receiverAddress) {}
        public record PayReq(Boolean success, String channel) {}
        public record CreatePaymentReq(String channel) {}
        public record ConfirmPaymentReq(Boolean success) {}
        @PostMapping("/api/trade/trial")
        @RateLimit(key = "trial")
        public Api.Response<DiscountEngine.TrialResult> trial(@RequestBody TrialReq r, HttpServletRequest req) {
            return Api.ok(orders.trial(userId(req), r.activityId(), r.quantity()));
        }
        @PostMapping("/api/trade/orders")
        @RateLimit(key = "create-order")
        public Api.Response<Order> create(@RequestBody CreateReq r, HttpServletRequest req) {
            OrderService.Receiver receiver = OrderService.Receiver.of(
                    r.receiverName(), r.receiverPhone(), r.receiverAddress());
            return Api.ok(orders.createOrder(userId(req), r.activityId(), r.quantity(), r.requestId(), receiver));
        }
        /**
         * 收银台支付（兼容既有前端契约 {success, channel} -> Order）：
         * 服务端创建支付单后生成渠道回调并验签落账，不再直接采信客户端上报结果。
         */
        @PostMapping({"/api/trade/orders/{orderNo}/pay", "/api/orders/{orderNo}/pay"})
        public Api.Response<Order> pay(@PathVariable String orderNo, @RequestBody PayReq r, HttpServletRequest req) {
            if (r.success() == null) throw BizException.badRequest("缺少支付结果 success");
            Order o = orders.resolve(orderNo);
            return Api.ok(payments.confirmPayment(userId(req), o.orderNo(), r.success(), r.channel()));
        }
        /** 两步支付契约第一步：为订单创建支付单，返回支付单号/金额/渠道/状态。 */
        @PostMapping("/api/trade/orders/{orderNo}/payments")
        public Api.Response<PaymentOrder> createPayment(@PathVariable String orderNo,
                                                        @RequestBody(required = false) CreatePaymentReq r,
                                                        HttpServletRequest req) {
            Order o = orders.resolve(orderNo);
            return Api.ok(payments.createPayment(userId(req), o.orderNo(), r == null ? null : r.channel()));
        }
        /** 两步支付契约第二步：确认支付单结果，服务端生成渠道回调验签落账，返回订单。 */
        @PostMapping("/api/trade/payments/{paymentNo}/confirm")
        public Api.Response<Order> confirmPayment(@PathVariable String paymentNo,
                                                  @RequestBody ConfirmPaymentReq r, HttpServletRequest req) {
            if (r.success() == null) throw BizException.badRequest("缺少支付结果 success");
            return Api.ok(payments.confirmPaymentByNo(userId(req), paymentNo, r.success()));
        }
        /** 取消未支付订单：{id} 可为订单号或数字主键。 */
        @PostMapping({"/api/trade/orders/{id}/cancel", "/api/orders/{id}/cancel"})
        public Api.Response<Order> cancel(@PathVariable String id, HttpServletRequest req) {
            Order o = orders.resolve(id);
            return Api.ok(orders.cancelOrder(userId(req), o.orderNo()));
        }
        /** 已支付订单退款：{id} 可为订单号或数字主键。 */
        @PostMapping({"/api/trade/orders/{id}/refund", "/api/orders/{id}/refund"})
        public Api.Response<Order> refund(@PathVariable String id, HttpServletRequest req) {
            Order o = orders.resolve(id);
            if (o.userId() != userId(req)) throw BizException.forbidden("无权操作他人订单");
            return Api.ok(orders.refund(o.orderNo()));
        }
        @GetMapping("/api/trade/orders/mine")
        public Api.Response<?> mine(@RequestParam(required = false) Integer page,
                                    @RequestParam(required = false) Integer size,
                                    HttpServletRequest req) {
            Paging pg = paging(page, size);
            if (!pg.requested()) return Api.ok(orders.myOrders(userId(req)));
            var result = orders.myOrders(userId(req), pg.page(), pg.size());
            return Api.ok(Api.page(result.list(), result.total(), result.page(), result.size()));
        }
        @GetMapping({"/api/trade/orders/{orderNo}", "/api/orders/{orderNo}"})
        public Api.Response<Map<String, Object>> detail(@PathVariable String orderNo, HttpServletRequest req) {
            Order o = orders.resolve(orderNo);
            boolean admin = "ADMIN".equals(req.getAttribute("role"));
            if (o.userId() != userId(req) && !admin) throw BizException.forbidden("无权查看他人订单");
            return Api.ok(Map.of("order", o, "events", repo.listEvents(o.orderNo())));
        }
    }
    /** 渠道回调入口：无登录态，靠 HMAC-SHA256 验签 + 时间戳窗口 + 金额核对鉴权。 */
    @RestController
    public static class PayCallback {
        private final PaymentService payments;
        public PayCallback(PaymentService p) { payments = p; }
        @PostMapping("/api/pay/callback")
        public Api.Response<PaymentService.CallbackResult> callback(@RequestBody PaymentService.Callback cb) {
            return Api.ok(payments.handleCallback(cb));
        }
    }
    @RestController
    @RequestMapping("/api/admin")
    public static class Admin {
        private static final Pattern BLACKLIST_ENTRY = Pattern.compile("^[A-Za-z0-9_:\\-.]{1,64}$");
        private static final ObjectMapper JSON = new ObjectMapper();
        private final CatalogService catalog;
        private final TradeRepository repo;
        private final RateLimitConfig rateConfig;
        private final ConfigChannel channel;
        private final MessageService messages;
        private final OrderService orders;
        private final StockGateway stockGateway;
        private final MessageBroker broker;
        private final AuthService auth;
        private final RateLimitAspect rateAspect;
        private final AdminMetricsService metrics;
        public Admin(CatalogService c, TradeRepository r, RateLimitConfig rc, ConfigChannel ch,
                     MessageService m, OrderService o, StockGateway sg, MessageBroker b, AuthService auth,
                     RateLimitAspect rateAspect, AdminMetricsService metrics) {
            catalog = c; repo = r; rateConfig = rc; channel = ch;
            messages = m; orders = o; stockGateway = sg; broker = b; this.auth = auth;
            this.rateAspect = rateAspect; this.metrics = metrics;
        }
        public record ProductReq(String name, String description, String imageUrl, String category,
                                 long originalPrice, Integer salesCount, String status) {}
        public record ActivityReq(long productId, String title, long groupPrice, int targetSize,
                                  String discountType, long discountValue, String crowdTag, String status, int stock,
                                  LocalDateTime startTime, LocalDateTime endTime) {}
        public record RateReq(int threshold, int windowSeconds, List<String> blacklist) {}
        public record StockReq(Integer quantity) {}
        /** 内部组件模式仅管理员可见（公开健康检查不外露）。 */
        @GetMapping("/system")
        public Api.Response<Map<String, String>> system() {
            Map<String, String> m = new LinkedHashMap<>();
            m.put("status", "UP");
            m.put("stockMode", stockGateway.mode());
            m.put("brokerMode", broker.mode());
            m.put("configChannel", channel.mode());
            m.put("rateLimitCounter", rateAspect.counterMode());
            return Api.ok(m);
        }
        /** 运行指标（仅管理员）：订单量/状态分布、支付成功率、死信、限流拦截累计，真实查库。 */
        @GetMapping("/metrics")
        public Api.Response<Map<String, Object>> metrics() { return Api.ok(metrics.metrics()); }
        @PostMapping("/products")
        public Api.Response<Product> createProduct(@RequestBody ProductReq r) {
            return Api.ok(catalog.createProduct(r.name(), r.description(), r.imageUrl(), r.category(),
                    r.originalPrice(), r.salesCount(), r.status()));
        }
        @PutMapping("/products/{id}")
        public Api.Response<Product> updateProduct(@PathVariable long id, @RequestBody ProductReq r) {
            return Api.ok(catalog.updateProduct(id, r.name(), r.description(), r.imageUrl(), r.category(),
                    r.originalPrice(), r.salesCount(), r.status()));
        }
        @DeleteMapping("/products/{id}")
        public Api.Response<String> deleteProduct(@PathVariable long id) { catalog.deleteProduct(id); return Api.ok("deleted"); }
        @PostMapping("/activities")
        public Api.Response<Activity> createActivity(@RequestBody ActivityReq r) {
            return Api.ok(catalog.createActivity(r.productId(), r.title(), r.groupPrice(), r.targetSize(),
                    r.discountType(), r.discountValue(), r.crowdTag(), r.status(), r.stock(),
                    r.startTime(), r.endTime()));
        }
        @PutMapping("/activities/{id}")
        public Api.Response<Activity> updateActivity(@PathVariable long id, @RequestBody ActivityReq r) {
            return Api.ok(catalog.updateActivity(id, r.title(), r.groupPrice(), r.targetSize(),
                    r.discountType(), r.discountValue(), r.crowdTag(), r.status(),
                    r.startTime(), r.endTime()));
        }
        @DeleteMapping("/activities/{id}")
        public Api.Response<String> deleteActivity(@PathVariable long id) { catalog.deleteActivity(id); return Api.ok("deleted"); }
        @PostMapping("/activities/{id}/stock")
        public Api.Response<Stock> addStock(@PathVariable long id, @RequestBody StockReq r) {
            if (r.quantity() == null) throw BizException.badRequest("缺少补货数量 quantity");
            return Api.ok(catalog.addStock(id, r.quantity()));
        }
        @GetMapping("/orders")
        public Api.Response<?> allOrders(@RequestParam(required = false) Integer page,
                                         @RequestParam(required = false) Integer size) {
            Paging pg = paging(page, size);
            if (!pg.requested()) return Api.ok(repo.listAllOrders());
            return Api.ok(Api.page(repo.listAllOrders((pg.page() - 1) * pg.size(), pg.size()),
                    repo.countAllOrders(), pg.page(), pg.size()));
        }
        @GetMapping("/stock")
        public Api.Response<List<Stock>> stock() { return Api.ok(repo.listStock()); }
        @GetMapping("/ratelimit")
        public Api.Response<Map<String, Object>> rateLimit() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("threshold", rateConfig.threshold()); m.put("windowSeconds", rateConfig.windowSeconds());
            m.put("version", rateConfig.version()); m.put("blacklist", rateConfig.blacklist());
            m.put("channel", channel.mode()); m.put("counterMode", rateAspect.counterMode());
            m.put("rejectedCount", rateAspect.rejectedCount());
            return Api.ok(m);
        }
        @PutMapping("/ratelimit")
        public Api.Response<Map<String, Object>> updateRateLimit(@RequestBody RateReq r) {
            if (r.threshold() <= 0 || r.threshold() > 100_000) throw BizException.badRequest("限流阈值须在 1-100000 之间");
            if (r.windowSeconds() <= 0 || r.windowSeconds() > 3600) throw BizException.badRequest("限流窗口须在 1-3600 秒之间");
            List<String> blacklist = r.blacklist() == null ? List.of() : r.blacklist();
            if (blacklist.size() > 100 || blacklist.stream().anyMatch(s -> s == null || !BLACKLIST_ENTRY.matcher(s).matches()))
                throw BizException.badRequest("黑名单条目不合法");
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("threshold", r.threshold());
            payload.put("windowSeconds", r.windowSeconds());
            payload.put("version", rateConfig.version() + 1);
            payload.put("blacklist", blacklist);
            try {
                channel.publish(JSON.writeValueAsString(payload)); // 经 Pub/Sub 广播，订阅方刷新配置免重启
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("限流配置序列化失败", e);
            }
            return rateLimit();
        }
        @GetMapping("/messages")
        public Api.Response<List<LocalMessage>> messages() { return Api.ok(repo.listMessages()); }
        @GetMapping("/dead-letters")
        public Api.Response<List<DeadLetter>> deadLetters() { return Api.ok(repo.listDeadLetters()); }
        @PostMapping("/messages/dispatch")
        public Api.Response<Map<String, Integer>> dispatch() { return Api.ok(Map.of("sent", messages.dispatchDue())); }
        @PostMapping("/dead-letters/{messageId}/replay")
        public Api.Response<String> replay(@PathVariable String messageId) { messages.replayDead(messageId); return Api.ok("replayed"); }
        /** 用户列表（仅管理员）：不含密码哈希与 token 版本号。 */
        @GetMapping("/users")
        public Api.Response<List<Map<String, Object>>> users() {
            return Api.ok(repo.listUsers().stream().map(this::userView).toList());
        }
        /** 禁用用户：旧 token 立即失效且不能再登录；启用后需重新登录。返回不含密码哈希的用户视图。 */
        @PutMapping("/users/{id}/disable")
        public Api.Response<Map<String, Object>> disableUser(@PathVariable long id, HttpServletRequest req) {
            return Api.ok(userView(auth.setUserDisabled(userId(req), id, true)));
        }
        @PutMapping("/users/{id}/enable")
        public Api.Response<Map<String, Object>> enableUser(@PathVariable long id, HttpServletRequest req) {
            return Api.ok(userView(auth.setUserDisabled(userId(req), id, false)));
        }
        private Map<String, Object> userView(User u) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", u.id()); m.put("username", u.username()); m.put("nickname", u.nickname());
            m.put("role", u.role()); m.put("crowdTag", u.crowdTag()); m.put("status", u.status());
            return m;
        }
        @PostMapping("/orders/close-expired")
        public Api.Response<Map<String, Integer>> closeExpired() {
            return Api.ok(Map.of("closed", orders.closeExpiredOrders(LocalDateTime.now())));
        }
    }
}
