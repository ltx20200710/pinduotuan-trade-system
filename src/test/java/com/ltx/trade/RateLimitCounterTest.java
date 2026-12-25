package com.ltx.trade;
import com.ltx.trade.common.BizException;
import com.ltx.trade.ratelimit.*;
import jakarta.servlet.http.HttpServletRequest;
import org.aspectj.lang.ProceedingJoinPoint;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
/** 限流内存计数边界：恰好阈值放行、超一拒绝、窗口重置、key 隔离、黑名单拒绝。 */
class RateLimitCounterTest {
    @AfterEach void clearContext() { RequestContextHolder.resetRequestAttributes(); }

    @Test void exactThresholdAllowedThenRejected() {
        var counter = new InMemoryRateLimitCounter(new AtomicLong(1_000_000)::get);
        assertTrue(counter.tryAcquire("trial:user", 3, 60));
        assertTrue(counter.tryAcquire("trial:user", 3, 60));
        assertTrue(counter.tryAcquire("trial:user", 3, 60), "恰好达到阈值仍放行");
        assertFalse(counter.tryAcquire("trial:user", 3, 60), "超一拒绝");
        assertFalse(counter.tryAcquire("trial:user", 3, 60));
    }
    @Test void windowResetsAfterExpiry() {
        AtomicLong clock = new AtomicLong(1_000_000);
        var counter = new InMemoryRateLimitCounter(clock::get);
        assertTrue(counter.tryAcquire("trial:user", 1, 60));
        assertFalse(counter.tryAcquire("trial:user", 1, 60));
        clock.addAndGet(59_999);
        assertFalse(counter.tryAcquire("trial:user", 1, 60), "窗口内仍拒绝");
        clock.addAndGet(1); // 到达窗口边界
        assertTrue(counter.tryAcquire("trial:user", 1, 60), "窗口过期后重置放行");
    }
    @Test void slidingWindowPreventsBoundaryBurst() {
        AtomicLong clock = new AtomicLong(1_000_000);
        var counter = new InMemoryRateLimitCounter(clock::get);
        // t=0 放行 1 次，t=55s 放行 1 次（窗口 60s 内阈值 2 已满）
        assertTrue(counter.tryAcquire("burst:u", 2, 60));
        clock.addAndGet(55_000);
        assertTrue(counter.tryAcquire("burst:u", 2, 60));
        // t=61s：t=0 的记录已滑出，仅剩 t=55s 的 1 条，故允许 1 条、第 2 条仍被拦（防临界双倍突刺）
        clock.addAndGet(6_000);
        assertTrue(counter.tryAcquire("burst:u", 2, 60));
        assertFalse(counter.tryAcquire("burst:u", 2, 60), "滑动窗口不得在边界放行双倍突发流量");
    }
    @Test void keysAreIsolatedByApiAndIdentity() {
        var counter = new InMemoryRateLimitCounter(new AtomicLong(1_000_000)::get);
        assertTrue(counter.tryAcquire("trial:alice", 1, 60));
        assertFalse(counter.tryAcquire("trial:alice", 1, 60));
        assertTrue(counter.tryAcquire("trial:bob", 1, 60), "不同用户互不影响");
        assertTrue(counter.tryAcquire("create-order:alice", 1, 60), "不同接口互不影响");
        assertTrue(counter.tryAcquire("trial:ip:127.0.0.1", 1, 60));
    }
    private static RateLimit rateLimit(String key) {
        return new RateLimit() {
            public String key() { return key; }
            public Class<? extends java.lang.annotation.Annotation> annotationType() { return RateLimit.class; }
        };
    }
    @Test void blacklistRejectedAndCounted() throws Throwable {
        RateLimitConfig config = new RateLimitConfig(100, 60);
        config.apply(100, 60, Set.of("baduser"), 1);
        var aspect = new RateLimitAspect(config, new InMemoryRateLimitCounter());
        HttpServletRequest req = mock(HttpServletRequest.class);
        when(req.getAttribute("username")).thenReturn("baduser");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));
        RateLimit ann = rateLimit("trial");
        ProceedingJoinPoint pjp = mock(ProceedingJoinPoint.class);
        BizException e = assertThrows(BizException.class, () -> aspect.around(pjp, ann));
        assertEquals(403, e.getCode());
        assertEquals(1, aspect.rejectedCount(), "黑名单拦截计入累计数");
        verify(pjp, never()).proceed();
        // 非黑名单用户放行且不计数
        when(req.getAttribute("username")).thenReturn("gooduser");
        when(pjp.proceed()).thenReturn("ok");
        assertEquals("ok", aspect.around(pjp, ann));
        assertEquals(1, aspect.rejectedCount());
    }
    @Test void overThresholdCountedInAspect() throws Throwable {
        RateLimitConfig config = new RateLimitConfig(1, 60);
        var aspect = new RateLimitAspect(config, new InMemoryRateLimitCounter());
        HttpServletRequest req = mock(HttpServletRequest.class);
        when(req.getAttribute("username")).thenReturn("user");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));
        RateLimit ann = rateLimit("trial");
        ProceedingJoinPoint pjp = mock(ProceedingJoinPoint.class);
        when(pjp.proceed()).thenReturn("ok");
        assertEquals("ok", aspect.around(pjp, ann));
        BizException e = assertThrows(BizException.class, () -> aspect.around(pjp, ann));
        assertEquals(429, e.getCode());
        assertEquals(1, aspect.rejectedCount());
    }
}
