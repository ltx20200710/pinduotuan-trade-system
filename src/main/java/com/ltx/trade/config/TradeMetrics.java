package com.ltx.trade.config;

import com.ltx.trade.repo.TradeRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 业务可观测性指标（Micrometer -> /actuator/prometheus）：
 * 统一采集锁单耗时分布、支付回调结果计数、限流拦截计数、库存对账偏差与死信积压，
 * 供 Prometheus 抓取与 Grafana 告警看板消费。
 */
@Component
public class TradeMetrics {
    private final MeterRegistry registry;
    private final AtomicInteger lastReconcileMismatch = new AtomicInteger(0);

    public TradeMetrics(MeterRegistry registry, TradeRepository repo) {
        this.registry = registry;
        Gauge.builder("trade_reconcile_mismatch_count", lastReconcileMismatch, AtomicInteger::get)
                .description("最近一次库存对账检出的偏差活动数")
                .register(registry);
        Gauge.builder("trade_dead_letter_count", repo, TradeRepository::countDeadLetters)
                .description("当前待处理死信消息数")
                .register(registry);
    }

    public void recordOrderLock(long durationNanos, String result) {
        Timer.builder("trade_order_lock_seconds")
                .description("拼团锁单耗时分布")
                .tag("result", result)
                .register(registry)
                .record(durationNanos, TimeUnit.NANOSECONDS);
    }

    public void recordPaymentCallback(String status, String channel) {
        Counter.builder("trade_payment_callback_total")
                .description("支付回调处理计数")
                .tag("status", status == null ? "UNKNOWN" : status)
                .tag("channel", channel == null ? "UNKNOWN" : channel)
                .register(registry)
                .increment();
    }

    public void recordRateLimitRejected(String api, String reason) {
        Counter.builder("trade_ratelimit_rejected_total")
                .description("接口限流/黑名单拦截计数")
                .tag("api", api == null ? "unknown" : api)
                .tag("reason", reason == null ? "unknown" : reason)
                .register(registry)
                .increment();
    }

    public void setReconcileMismatchCount(int count) {
        lastReconcileMismatch.set(Math.max(0, count));
    }
}
