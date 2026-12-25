package com.ltx.trade.ratelimit;
import java.lang.annotation.*;
/** 接口限流注解：阈值/窗口/黑名单由动态配置中心下发，免重启生效。 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RateLimit {
    String key() default "";
}
