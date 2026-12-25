package com.ltx.trade.service;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
/** local profile：进程内黑名单，条目到期后惰性删除 + 定时清理，避免无限增长。 */
@Component
@Profile("!prod & !middleware")
public class InMemoryTokenRevocationStore implements TokenRevocationStore {
    private final ConcurrentHashMap<String, Long> revokedUntil = new ConcurrentHashMap<>();
    public void revoke(String jti, long ttlSeconds) {
        if (jti == null || jti.isBlank() || ttlSeconds <= 0) return;
        if (revokedUntil.size() > 10000) cleanupExpired();
        revokedUntil.put(jti, Instant.now().getEpochSecond() + ttlSeconds);
    }
    public boolean isRevoked(String jti) {
        if (jti == null || jti.isBlank()) return false;
        Long until = revokedUntil.get(jti);
        if (until == null) return false;
        if (until <= Instant.now().getEpochSecond()) { revokedUntil.remove(jti, until); return false; }
        return true;
    }
    @Scheduled(fixedDelay = 600_000)
    public void cleanupExpired() {
        long now = Instant.now().getEpochSecond();
        revokedUntil.entrySet().removeIf(e -> e.getValue() <= now);
    }
    public String mode() { return "in-memory"; }
}
