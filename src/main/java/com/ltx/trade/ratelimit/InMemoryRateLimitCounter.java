package com.ltx.trade.ratelimit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongSupplier;
/** local profile：进程内固定窗口计数（窗口自首次请求起算），与 Redis Lua 实现语义一致。 */
@Component
@Profile("!prod & !middleware")
public class InMemoryRateLimitCounter implements RateLimitCounter {
    private record Window(long startMillis, AtomicInteger count) {}
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final LongSupplier clock;
    @Autowired
    public InMemoryRateLimitCounter() { this(System::currentTimeMillis); }
    /** 测试可注入时钟验证窗口重置边界。 */
    public InMemoryRateLimitCounter(LongSupplier clock) { this.clock = clock; }
    public boolean tryAcquire(String key, int threshold, int windowSeconds) {
        long now = clock.getAsLong();
        long windowMillis = windowSeconds * 1000L;
        if (windows.size() > 10000) // 防窗口表无限增长：清理已过期窗口
            windows.entrySet().removeIf(e -> now - e.getValue().startMillis() >= windowMillis);
        Window w = windows.compute(key, (k, old) ->
                (old == null || now - old.startMillis() >= windowMillis) ? new Window(now, new AtomicInteger(0)) : old);
        return w.count().incrementAndGet() <= threshold;
    }
    public String mode() { return "in-memory"; }
    public void clear() { windows.clear(); }
}
