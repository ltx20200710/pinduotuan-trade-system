package com.ltx.trade.config;
import com.ltx.trade.common.JwtUtil;
import com.ltx.trade.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import java.io.IOException;
/**
 * 接口鉴权：健康检查、登录注册、商品/活动浏览公开；其余 /api 接口须携带 Bearer JWT；
 * /api/admin/** 额外要求 ADMIN 角色。订单归属校验在服务层按登录用户执行。
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {
    private final AuthService auth;
    public AuthInterceptor(AuthService auth) { this.auth = auth; }
    public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) throws IOException {
        String path = req.getRequestURI();
        if (!path.startsWith("/api/")) return true;
        res.setHeader("X-Content-Type-Options", "nosniff");
        res.setHeader("X-Frame-Options", "DENY");
        res.setHeader("Referrer-Policy", "no-referrer");
        if ("OPTIONS".equals(req.getMethod())) return true; // CORS 预检由 CorsRegistry 处理
        // 仅登录/注册公开；登出、改密等 /api/auth 接口仍须携带有效 token
        if (path.equals("/api/auth/login") || path.equals("/api/auth/register") || path.equals("/api/health")) return true;
        if ("POST".equals(req.getMethod()) && path.equals("/api/pay/callback")) return true; // 渠道回调靠验签鉴权
        if ("GET".equals(req.getMethod()) && (path.startsWith("/api/products") || path.startsWith("/api/activities"))) return true;
        String header = req.getHeader("Authorization");
        JwtUtil.Claims claims = header != null && header.startsWith("Bearer ") ? auth.verify(header.substring(7)) : null;
        if (claims == null) {
            writeError(res, 401, "未登录或登录已过期");
            return false;
        }
        req.setAttribute("userId", claims.userId());
        req.setAttribute("username", claims.username());
        req.setAttribute("role", claims.role());
        if (path.startsWith("/api/admin/") && !"ADMIN".equals(claims.role())) {
            writeError(res, 403, "需要管理员权限");
            return false;
        }
        return true;
    }
    private void writeError(HttpServletResponse res, int code, String message) throws IOException {
        res.setStatus(code);
        res.setContentType("application/json;charset=UTF-8");
        res.getWriter().write("{\"code\":" + code + ",\"message\":\"" + message + "\",\"data\":null}");
    }
}
