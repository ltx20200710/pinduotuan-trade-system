package com.ltx.trade.ratelimit;
import com.ltx.trade.common.BizException;
import jakarta.servlet.http.HttpServletRequest;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import java.util.concurrent.atomic.AtomicLong;
/**
 * @RateLimit 切面：按登录用户（无则 IP）+ 接口标识做固定窗口计数，黑名单直接拒绝。
 * 计数走 RateLimitCounter 抽象（local 内存 / prod Redis Lua），阈值/窗口/黑名单由动态配置下发。
 * 拦截累计数（429 + 黑名单 403）供管理端指标接口读取。
 */
@Aspect
@Component
public class RateLimitAspect {
    private static final Logger log = LoggerFactory.getLogger(RateLimitAspect.class);
    private final RateLimitConfig config;
    private final RateLimitCounter counter;
    private final AtomicLong rejected = new AtomicLong();
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.ltx.trade.config.TradeMetrics metrics;
    public RateLimitAspect(RateLimitConfig config, RateLimitCounter counter) {
        this.config = config; this.counter = counter;
    }
    @Around("@annotation(rateLimit)")
    public Object around(ProceedingJoinPoint pjp, RateLimit rateLimit) throws Throwable {
        String identity = currentIdentity();
        if (config.isBlacklisted(identity)) {
            rejected.incrementAndGet();
            if (metrics != null) metrics.recordRateLimitRejected(rateLimit.key(), "blacklist");
            log.warn("event=rate_limit_rejected api={} identity={} reason=blacklist", rateLimit.key(), identity);
            throw BizException.forbidden("账号已被加入黑名单，禁止下单");
        }
        String key = rateLimit.key() + ":" + identity;
        if (!counter.tryAcquire(key, config.threshold(), config.windowSeconds())) {
            rejected.incrementAndGet();
            if (metrics != null) metrics.recordRateLimitRejected(rateLimit.key(), "over_threshold");
            log.warn("event=rate_limit_rejected api={} identity={} reason=over_threshold threshold={}/{}s",
                    rateLimit.key(), identity, config.threshold(), config.windowSeconds());
            throw BizException.tooMany("请求过于频繁，请稍后再试（限流阈值 " + config.threshold() + "/" + config.windowSeconds() + "s）");
        }
        return pjp.proceed();
    }
    public long rejectedCount() { return rejected.get(); }
    public String counterMode() { return counter.mode(); }
    public void clearWindows() { counter.clear(); }
    private String currentIdentity() {
        try {
            ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attrs != null) {
                HttpServletRequest req = attrs.getRequest();
                Object uname = req.getAttribute("username");
                if (uname != null) return String.valueOf(uname);
                Object uid = req.getAttribute("userId");
                if (uid != null) return "user:" + uid;
                return "ip:" + req.getRemoteAddr();
            }
        } catch (Exception ignored) {}
        return "anonymous";
    }
}
