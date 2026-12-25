package com.ltx.trade.service;
import com.ltx.trade.ratelimit.RateLimitAspect;
import com.ltx.trade.repo.TradeRepository;
import org.springframework.stereotype.Service;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
/**
 * 管理端运行指标：全部真实查库/计数，不做估算。
 * 支付成功率 = 渠道成功支付单（PAID+REFUNDED+COMPENSATED）/ 已出结果支付单（成功+FAILED），
 * 无已出结果支付单时为 0。限流拦截累计数为进程启动以来计数（429 + 黑名单 403）。
 */
@Service
public class AdminMetricsService {
    private static final List<String> ORDER_STATUSES = List.of(
            "LOCKED", "PAID", "PAY_FAILED", "CANCELLED", "CLOSED_TIMEOUT", "REFUNDED", "COMPENSATED");
    private final TradeRepository repo;
    private final RateLimitAspect rateAspect;
    public AdminMetricsService(TradeRepository repo, RateLimitAspect rateAspect) {
        this.repo = repo; this.rateAspect = rateAspect;
    }
    public Map<String, Object> metrics() {
        Map<String, Long> byStatus = repo.countOrdersByStatus();
        Map<String, Long> ordersByStatus = new LinkedHashMap<>();
        ORDER_STATUSES.forEach(st -> ordersByStatus.put(st, byStatus.getOrDefault(st, 0L)));
        byStatus.forEach(ordersByStatus::putIfAbsent);
        long totalOrders = ordersByStatus.values().stream().mapToLong(Long::longValue).sum();
        LocalDate today = LocalDate.now();
        long todayOrders = repo.countOrdersCreatedBetween(today.atStartOfDay(), today.plusDays(1).atStartOfDay());

        Map<String, Long> pay = repo.countPaymentsByStatus();
        long paySuccess = pay.getOrDefault("PAID", 0L) + pay.getOrDefault("REFUNDED", 0L)
                + pay.getOrDefault("COMPENSATED", 0L);
        long payFailed = pay.getOrDefault("FAILED", 0L);
        long payAttempted = paySuccess + payFailed;
        double successRate = payAttempted == 0 ? 0.0
                : Math.round(paySuccess * 10000.0 / payAttempted) / 10000.0;
        Map<String, Object> payment = new LinkedHashMap<>();
        payment.put("total", pay.values().stream().mapToLong(Long::longValue).sum());
        payment.put("paid", pay.getOrDefault("PAID", 0L));
        payment.put("failed", payFailed);
        payment.put("compensated", pay.getOrDefault("COMPENSATED", 0L));
        payment.put("refunded", pay.getOrDefault("REFUNDED", 0L));
        payment.put("created", pay.getOrDefault("CREATED", 0L));
        payment.put("successRate", successRate);

        Map<String, Long> msg = repo.countMessagesByStatus();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("totalOrders", totalOrders);
        m.put("ordersByStatus", ordersByStatus);
        m.put("todayOrders", todayOrders);
        m.put("payment", payment);
        m.put("deadLetters", repo.countDeadLetters());
        m.put("pendingMessages", msg.getOrDefault("PENDING", 0L) + msg.getOrDefault("FAILED", 0L));
        m.put("rateLimitRejected", rateAspect.rejectedCount());
        m.put("rateLimitCounterMode", rateAspect.counterMode());
        m.put("generatedAt", LocalDateTime.now().toString());
        return m;
    }
}
