package com.ltx.trade.ratelimit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
/**
 * 动态配置中心（DCC）：保存限流阈值/窗口/黑名单与版本号。
 * 管理端修改后经 ConfigChannel（本地事件总线 / prod Redis Pub/Sub）广播，
 * 各实例收到后调用 apply() 刷新，免重启。Pub/Sub 可能丢消息，靠版本号+定时对账兜底。
 */
@Component
public class RateLimitConfig {
    private static final Logger log = LoggerFactory.getLogger(RateLimitConfig.class);
    private static final com.fasterxml.jackson.databind.ObjectMapper JSON =
            new com.fasterxml.jackson.databind.ObjectMapper();
    private final AtomicInteger threshold;
    private final AtomicInteger windowSeconds;
    private final AtomicLong version = new AtomicLong(0);
    private final Set<String> blacklist = ConcurrentHashMap.newKeySet();
    public RateLimitConfig(@Value("${trade.ratelimit.threshold:60}") int threshold,
                           @Value("${trade.ratelimit.window-seconds:60}") int windowSeconds) {
        this.threshold = new AtomicInteger(threshold);
        this.windowSeconds = new AtomicInteger(windowSeconds);
    }
    public int threshold() { return threshold.get(); }
    public int windowSeconds() { return windowSeconds.get(); }
    public long version() { return version.get(); }
    public Set<String> blacklist() { return Set.copyOf(blacklist); }
    public boolean isBlacklisted(String identity) { return blacklist.contains(identity); }
    public synchronized long apply(int newThreshold, int newWindow, Set<String> newBlacklist, long newVersion) {
        if (newVersion <= version.get() && newVersion != 0) return version.get();
        threshold.set(newThreshold); windowSeconds.set(newWindow);
        blacklist.clear(); blacklist.addAll(newBlacklist);
        long v = newVersion == 0 ? version.incrementAndGet() : newVersion;
        version.set(v);
        log.info("限流配置已刷新 version={} threshold={}/{}s blacklist={}", v, newThreshold, newWindow, newBlacklist);
        return v;
    }
    public String snapshotJson() {
        try {
            return JSON.writeValueAsString(java.util.Map.of(
                    "threshold", threshold(), "windowSeconds", windowSeconds(),
                    "version", version(), "blacklist", blacklist()));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("限流配置序列化失败", e);
        }
    }
}
