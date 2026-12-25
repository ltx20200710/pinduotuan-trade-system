package com.ltx.trade.ratelimit;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;

/**
 * local profile：进程内滑动窗口计数（与 prod Redis ZSET Lua 脚本语义一致，消除固定窗口临界突刺）。
 * 全部读写与清理走 ConcurrentHashMap.compute 原子执行，无并发脱钩竞态。
 */
@Component
@Profile("!prod & !middleware")
public class InMemoryRateLimitCounter implements RateLimitCounter {
    private final ConcurrentHashMap<String, Deque<Long>> windows = new ConcurrentHashMap<>();
    private final AtomicBoolean purging = new AtomicBoolean(false);
    private final LongSupplier clock;

    @Autowired
    public InMemoryRateLimitCounter() { this(System::currentTimeMillis); }

    /** 测试可注入时钟验证滑动窗口与临界突刺边界。 */
    public InMemoryRateLimitCounter(LongSupplier clock) { this.clock = clock; }

    public boolean tryAcquire(String key, int threshold, int windowSeconds) {
        long now = clock.getAsLong();
        long windowMillis = windowSeconds * 1000L;
        maybePurge(now, windowMillis);
        boolean[] allowed = {false};
        windows.compute(key, (k, q) -> {
            Deque<Long> deque = q == null ? new ArrayDeque<>() : q;
            while (!deque.isEmpty() && now - deque.peekFirst() >= windowMillis) deque.pollFirst();
            if (deque.size() < threshold) {
                deque.addLast(now);
                allowed[0] = true;
            }
            return deque.isEmpty() ? null : deque;
        });
        return allowed[0];
    }

    private void maybePurge(long now, long windowMillis) {
        if (windows.size() <= 10_000 || !purging.compareAndSet(false, true)) return;
        try {
            for (String key : windows.keySet()) {
                windows.computeIfPresent(key, (k, deque) -> {
                    while (!deque.isEmpty() && now - deque.peekFirst() >= windowMillis) deque.pollFirst();
                    return deque.isEmpty() ? null : deque;
                });
            }
        } finally {
            purging.set(false);
        }
    }

    public String mode() { return "in-memory-sliding"; }
    public void clear() { windows.clear(); }
}
