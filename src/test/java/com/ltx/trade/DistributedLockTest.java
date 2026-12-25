package com.ltx.trade;

import com.ltx.trade.lock.InMemoryDistributedLock;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** 分布式锁核心语义单测：互斥抢锁、owner 校验防误删、TTL 过期重抢与并发单次执行。 */
class DistributedLockTest {

    @Test
    void mutualExclusionAndOwnerSafeUnlock() {
        InMemoryDistributedLock lock = new InMemoryDistributedLock();
        assertTrue(lock.tryLock("outbox-scan", "owner-a", 5000));
        assertFalse(lock.tryLock("outbox-scan", "owner-b", 5000), "锁持有期间其他实例不得重入抢占");

        assertFalse(lock.unlock("outbox-scan", "owner-b"), "非持有者不得误删他人锁");
        assertFalse(lock.tryLock("outbox-scan", "owner-c", 5000), "误删失败后锁仍由 owner-a 持有");

        assertTrue(lock.unlock("outbox-scan", "owner-a"), "持有者可正常释放锁");
        assertTrue(lock.tryLock("outbox-scan", "owner-b", 5000), "释放后其他实例可成功抢锁");
    }

    @Test
    void expiredLockCanBeReacquiredWithoutDeletingNewOwner() throws InterruptedException {
        InMemoryDistributedLock lock = new InMemoryDistributedLock();
        assertTrue(lock.tryLock("timeout-scan", "slow-node", 60));
        Thread.sleep(90);
        // slow-node 超时后由 fast-node 抢占成功
        assertTrue(lock.tryLock("timeout-scan", "fast-node", 5000));
        // slow-node 延迟执行完释放旧 token：不得误删 fast-node 的锁
        assertFalse(lock.unlock("timeout-scan", "slow-node"));
        assertFalse(lock.tryLock("timeout-scan", "third-node", 5000));
        assertTrue(lock.unlock("timeout-scan", "fast-node"));
    }

    @Test
    void concurrentRunIfAcquiredRunsOnlyOncePerWindow() throws Exception {
        InMemoryDistributedLock lock = new InMemoryDistributedLock();
        int threads = 12;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        AtomicInteger entered = new AtomicInteger();

        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
                ready.countDown();
                try {
                    go.await();
                    lock.runIfAcquired("reconcile", 5000, () -> {
                        entered.incrementAndGet();
                        try { Thread.sleep(80); } catch (InterruptedException ignored) {}
                    });
                } catch (InterruptedException ignored) {
                } finally {
                    done.countDown();
                }
            });
        }
        ready.await();
        go.countDown();
        done.await();
        pool.shutdown();
        assertEquals(1, entered.get(), "12 节点同时触发定时任务时仅允许 1 个节点获得分布式锁执行");
    }
}
