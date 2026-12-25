package com.ltx.trade.lock;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * local profile：进程内原子分布式锁仿真（ConcurrentHashMap.compute + 过期时间 + token 归属校验），
 * 与 prod Redis SET NX PX + Lua 原子释放语义完全一致。
 */
@Component
@Profile("!prod & !middleware")
public class InMemoryDistributedLock implements DistributedLock {
    private record Entry(String token, long expireAtMs) {}

    private final Map<String, Entry> locks = new ConcurrentHashMap<>();

    @Override
    public boolean tryLock(String key, String token, long ttlMs) {
        if (key == null || token == null || ttlMs <= 0) return false;
        long now = System.currentTimeMillis();
        boolean[] acquired = {false};
        locks.compute(key, (k, existing) -> {
            if (existing == null || existing.expireAtMs() <= now) {
                acquired[0] = true;
                return new Entry(token, now + ttlMs);
            }
            return existing;
        });
        return acquired[0];
    }

    @Override
    public boolean unlock(String key, String token) {
        if (key == null || token == null) return false;
        boolean[] released = {false};
        locks.computeIfPresent(key, (k, existing) -> {
            if (token.equals(existing.token())) {
                released[0] = true;
                return null;
            }
            return existing;
        });
        return released[0];
    }

    @Override
    public String mode() { return "local-atomic"; }
}
