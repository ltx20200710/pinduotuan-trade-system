package com.ltx.trade.config;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.*;
import java.util.Arrays;
/** Web 配置：鉴权拦截器 + CORS 白名单（配置项 trade.cors.allowed-origins，逗号分隔）。 */
@Configuration
public class WebConfig implements WebMvcConfigurer {
    private final AuthInterceptor auth;
    private final String[] allowedOrigins;
    public WebConfig(AuthInterceptor auth,
                     @Value("${trade.cors.allowed-origins:http://localhost:5173,http://127.0.0.1:5173,http://localhost:8080,http://127.0.0.1:8080}")
                     String allowedOrigins) {
        this.auth = auth;
        this.allowedOrigins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim).filter(s -> !s.isEmpty()).toArray(String[]::new);
    }
    public void addInterceptors(InterceptorRegistry registry) { registry.addInterceptor(auth); }
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins(allowedOrigins)
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("Authorization", "Content-Type", "X-Request-Id")
                .exposedHeaders("X-Request-Id")
                .maxAge(3600);
    }
    /** SPA 前端路由回退：非 api 路径返回 index.html（静态资源除外） */
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addViewController("/").setViewName("forward:/index.html");
    }
}
