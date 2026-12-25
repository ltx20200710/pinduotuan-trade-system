package com.ltx.trade.web;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ltx.trade.common.BizException;
import com.ltx.trade.domain.Models.*;
import com.ltx.trade.mq.MessageBroker;
import com.ltx.trade.ratelimit.ConfigChannel;
import com.ltx.trade.ratelimit.RateLimitAspect;
import com.ltx.trade.ratelimit.RateLimitConfig;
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

/** 管理端接口（统一受 AuthInterceptor ADMIN 角色鉴权保护）。 */
@RestController
@RequestMapping("/api/admin")
public class AdminController {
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
    private final com.ltx.trade.lock.DistributedLock distributedLock;

    public AdminController(CatalogService c, TradeRepository r, RateLimitConfig rc, ConfigChannel ch,
                           MessageService m, OrderService o, StockGateway sg, MessageBroker b, AuthService auth,
                           RateLimitAspect rateAspect, AdminMetricsService metrics,
                           com.ltx.trade.lock.DistributedLock distributedLock) {
        this.catalog = c;
        this.repo = r;
        this.rateConfig = rc;
        this.channel = ch;
        this.messages = m;
        this.orders = o;
        this.stockGateway = sg;
        this.broker = b;
        this.auth = auth;
        this.rateAspect = rateAspect;
        this.metrics = metrics;
        this.distributedLock = distributedLock;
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
        m.put("distributedLock", distributedLock.mode());
        return Api.ok(m);
    }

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
    public Api.Response<String> deleteProduct(@PathVariable long id) {
        catalog.deleteProduct(id);
        return Api.ok("deleted");
    }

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
    public Api.Response<String> deleteActivity(@PathVariable long id) {
        catalog.deleteActivity(id);
        return Api.ok("deleted");
    }

    @PostMapping("/activities/{id}/stock")
    public Api.Response<Stock> addStock(@PathVariable long id, @RequestBody StockReq r) {
        if (r.quantity() == null) throw BizException.badRequest("缺少补货数量 quantity");
        return Api.ok(catalog.addStock(id, r.quantity()));
    }

    @GetMapping("/orders")
    public Api.Response<?> allOrders(@RequestParam(required = false) Integer page,
                                     @RequestParam(required = false) Integer size) {
        WebSupport.Paging pg = WebSupport.paging(page, size);
        if (!pg.requested()) return Api.ok(repo.listAllOrders());
        return Api.ok(Api.page(repo.listAllOrders((pg.page() - 1) * pg.size(), pg.size()),
                repo.countAllOrders(), pg.page(), pg.size()));
    }

    @GetMapping("/stock")
    public Api.Response<List<Stock>> stock() { return Api.ok(repo.listStock()); }

    @GetMapping("/ratelimit")
    public Api.Response<Map<String, Object>> rateLimit() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("threshold", rateConfig.threshold());
        m.put("windowSeconds", rateConfig.windowSeconds());
        m.put("version", rateConfig.version());
        m.put("blacklist", rateConfig.blacklist());
        m.put("channel", channel.mode());
        m.put("counterMode", rateAspect.counterMode());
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
            channel.publish(JSON.writeValueAsString(payload));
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
    public Api.Response<String> replay(@PathVariable String messageId) {
        messages.replayDead(messageId);
        return Api.ok("replayed");
    }

    @GetMapping("/users")
    public Api.Response<List<Map<String, Object>>> users() {
        return Api.ok(repo.listUsers().stream().map(this::userView).toList());
    }

    @PutMapping("/users/{id}/disable")
    public Api.Response<Map<String, Object>> disableUser(@PathVariable long id, HttpServletRequest req) {
        return Api.ok(userView(auth.setUserDisabled(WebSupport.userId(req), id, true)));
    }

    @PutMapping("/users/{id}/enable")
    public Api.Response<Map<String, Object>> enableUser(@PathVariable long id, HttpServletRequest req) {
        return Api.ok(userView(auth.setUserDisabled(WebSupport.userId(req), id, false)));
    }

    private Map<String, Object> userView(User u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", u.id());
        m.put("username", u.username());
        m.put("nickname", u.nickname());
        m.put("role", u.role());
        m.put("crowdTag", u.crowdTag());
        m.put("status", u.status());
        return m;
    }

    @PostMapping("/orders/close-expired")
    public Api.Response<Map<String, Integer>> closeExpired() {
        return Api.ok(Map.of("closed", orders.closeExpiredOrders(LocalDateTime.now())));
    }
}
