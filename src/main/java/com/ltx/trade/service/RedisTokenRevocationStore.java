package com.ltx.trade.service;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import java.time.Duration;
/** prod/middleware profile：Redis 黑名单，key=trade:jwt:revoked:{jti}，TTL 与 token 剩余有效期对齐，多实例共享。 */
@Component
@Profile({"prod", "middleware"})
public class RedisTokenRevocationStore implements TokenRevocationStore {
    private final StringRedisTemplate redis;
    public RedisTokenRevocationStore(StringRedisTemplate redis) { this.redis = redis; }
    private String key(String jti) { return "trade:jwt:revoked:" + jti; }
    public void revoke(String jti, long ttlSeconds) {
        if (jti == null || jti.isBlank() || ttlSeconds <= 0) return;
        redis.opsForValue().set(key(jti), "1", Duration.ofSeconds(ttlSeconds));
    }
    public boolean isRevoked(String jti) {
        if (jti == null || jti.isBlank()) return false;
        return Boolean.TRUE.equals(redis.hasKey(key(jti)));
    }
    public String mode() { return "redis"; }
}
