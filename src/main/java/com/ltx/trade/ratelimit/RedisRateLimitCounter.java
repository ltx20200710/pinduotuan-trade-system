package com.ltx.trade.ratelimit;

import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scripting.support.ResourceScriptSource;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * prod/middleware profile：Redis ZSET Lua 滑动窗口计数（lua/rate_limit.lua 原子淘汰+计数+写入+PEXPIRE）。
 * key=trade:ratelimit:{接口标识}:{用户/IP 身份}，消除固定窗口临界突刺，多实例共享同一计数。
 */
@Component
@Profile({"prod", "middleware"})
public class RedisRateLimitCounter implements RateLimitCounter {
    private final StringRedisTemplate redis;
    private final DefaultRedisScript<Long> script;

    public RedisRateLimitCounter(StringRedisTemplate redis) {
        this.redis = redis;
        DefaultRedisScript<Long> s = new DefaultRedisScript<>();
        s.setScriptSource(new ResourceScriptSource(new ClassPathResource("lua/rate_limit.lua")));
        s.setResultType(Long.class);
        this.script = s;
    }

    public boolean tryAcquire(String key, int threshold, int windowSeconds) {
        long nowMs = System.currentTimeMillis();
        long windowMs = windowSeconds * 1000L;
        String member = nowMs + ":" + UUID.randomUUID();
        Long r = redis.execute(script, List.of("trade:ratelimit:" + key),
                String.valueOf(threshold), String.valueOf(windowMs), String.valueOf(nowMs), member);
        return r != null && r == 1L;
    }

    public String mode() { return "redis-lua-sliding"; }
}
