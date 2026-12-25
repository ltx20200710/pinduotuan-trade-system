package com.ltx.trade.lock;

import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scripting.support.ResourceScriptSource;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * prod/middleware profile：Redis 分布式锁（SET key token NX PX ttlMs + Lua 原子校验 token 释放）。
 * 杜绝非原子 GET + DEL 在锁超时后误删其他实例持有的锁。
 */
@Component
@Profile({"prod", "middleware"})
public class RedisDistributedLock implements DistributedLock {
    private static final String PREFIX = "trade:lock:";
    private final StringRedisTemplate redis;
    private final DefaultRedisScript<Long> unlockScript;

    public RedisDistributedLock(StringRedisTemplate redis) {
        this.redis = redis;
        DefaultRedisScript<Long> s = new DefaultRedisScript<>();
        s.setScriptSource(new ResourceScriptSource(new ClassPathResource("lua/unlock.lua")));
        s.setResultType(Long.class);
        this.unlockScript = s;
    }

    @Override
    public boolean tryLock(String key, String token, long ttlMs) {
        if (key == null || token == null || ttlMs <= 0) return false;
        Boolean ok = redis.opsForValue().setIfAbsent(PREFIX + key, token, Duration.ofMillis(ttlMs));
        return Boolean.TRUE.equals(ok);
    }

    @Override
    public boolean unlock(String key, String token) {
        if (key == null || token == null) return false;
        Long r = redis.execute(unlockScript, List.of(PREFIX + key), token);
        return r != null && r == 1L;
    }

    @Override
    public String mode() { return "redis-setnx-lua"; }
}
