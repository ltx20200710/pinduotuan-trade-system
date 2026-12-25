package com.ltx.trade.ratelimit;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scripting.support.ResourceScriptSource;
import org.springframework.stereotype.Component;
import java.util.List;
/**
 * prod/middleware profile：Redis Lua 固定窗口计数（lua/rate_limit.lua 原子 INCR + 首次 EXPIRE）。
 * key=trade:ratelimit:{接口标识}:{用户/IP 身份}，TTL 与窗口对齐，多实例共享同一计数。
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
        Long r = redis.execute(script, List.of("trade:ratelimit:" + key),
                String.valueOf(threshold), String.valueOf(windowSeconds));
        return r != null && r == 1L;
    }
    public String mode() { return "redis-lua"; }
}
