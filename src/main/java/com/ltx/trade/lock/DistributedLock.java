package com.ltx.trade.lock;

import java.util.UUID;

/**
 * 分布式锁抽象：保护超时关单、Outbox 补偿扫描与库存定时对账等 @Scheduled 任务，
 * 避免多实例部署时并发重复扫描同一批数据。
 * 语义对齐：带 TTL 抢锁 + 仅允许持有相同 token 的调用者释放（防超时后误删他人锁）。
 */
public interface DistributedLock {
    boolean tryLock(String key, String token, long ttlMs);

    boolean unlock(String key, String token);

    String mode();

    /** 抢锁执行任务；未抢到锁直接跳过返回 false，执行完毕在 finally 中按 token 安全释放。 */
    default boolean runIfAcquired(String key, long ttlMs, Runnable task) {
        String token = UUID.randomUUID().toString();
        if (!tryLock(key, token, ttlMs)) return false;
        try {
            task.run();
            return true;
        } finally {
            unlock(key, token);
        }
    }
}
