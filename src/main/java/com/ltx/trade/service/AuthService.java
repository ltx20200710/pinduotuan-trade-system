package com.ltx.trade.service;
import com.ltx.trade.common.*;
import com.ltx.trade.domain.Models.User;
import com.ltx.trade.repo.TradeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import java.util.Set;
import java.util.regex.Pattern;
/**
 * 认证服务：BCrypt 密码校验 + JWT 签发与吊销。
 * 吊销分两层：登出把当前 token 的 jti 写入黑名单（TokenRevocationStore）立即失效；
 * 改密码/管理员禁用递增用户 token_version，全部旧 token 立即失效。
 * JWT 密钥来自环境变量 JWT_SECRET；prod profile 未配置或过短直接拒绝启动（fail-fast），
 * 仅 local 等非生产 profile 允许使用明确标注的开发密钥并打印告警。
 */
@Service
public class AuthService {
    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final String DEV_SECRET = "local-dev-only-jwt-secret-do-not-use-in-production";
    private static final Pattern USERNAME = Pattern.compile("^[A-Za-z0-9_]{3,32}$");
    private final TradeRepository repo;
    private final TokenRevocationStore revocations;
    private final String secret;
    public AuthService(TradeRepository repo, TokenRevocationStore revocations,
                       @Value("${trade.jwt-secret:}") String configured, Environment env) {
        boolean prod = Set.of(env.getActiveProfiles()).contains("prod")
                || (env.getActiveProfiles().length == 0 && Set.of(env.getDefaultProfiles()).contains("prod"));
        String value = configured == null ? "" : configured.trim();
        if (value.isEmpty() || DEV_SECRET.equals(value)) {
            if (prod) throw new IllegalStateException("prod profile 必须通过环境变量 JWT_SECRET 配置 JWT 密钥，拒绝启动");
            log.warn("未设置 JWT_SECRET，正在使用本地开发密钥（仅限非生产环境，生产部署必须注入 JWT_SECRET）");
            value = DEV_SECRET;
        } else if (value.length() < 32) {
            throw new IllegalStateException("JWT_SECRET 长度不足 32 位，拒绝启动");
        }
        this.repo = repo; this.revocations = revocations; this.secret = value;
    }
    public record LoginResult(String token, long userId, String username, String nickname, String role, String crowdTag) {}
    public LoginResult register(String username, String password, String nickname) {
        if (username == null || !USERNAME.matcher(username).matches())
            throw BizException.badRequest("用户名须为 3-32 位字母、数字或下划线");
        if (password == null || password.length() < 8 || password.length() > 72)
            throw BizException.badRequest("密码长度须为 8-72 位");
        String nick = nickname == null || nickname.isBlank() ? username : nickname.trim();
        if (nick.length() > 64) throw BizException.badRequest("昵称长度不能超过 64 个字符");
        if (repo.findUserByUsername(username).isPresent()) throw BizException.conflict("用户名已存在");
        try {
            repo.insertUser(username, PasswordUtil.hash(password), nick, "USER", "NEW_USER");
        } catch (DuplicateKeyException e) {
            throw BizException.conflict("用户名已存在");
        }
        return login(username, password);
    }
    public LoginResult login(String username, String password) {
        User u = repo.findUserByUsername(username == null ? "" : username.trim()).orElse(null);
        if (u == null) {
            PasswordUtil.matchesDummy(password); // 时间等价，避免通过响应耗时枚举账号
            throw BizException.unauthorized("用户名或密码错误");
        }
        if (!PasswordUtil.matches(password, u.passwordHash()))
            throw BizException.unauthorized("用户名或密码错误");
        if ("DISABLED".equals(u.status())) throw BizException.forbidden("账号已被禁用，请联系管理员");
        if (PasswordUtil.needsUpgrade(u.passwordHash())) {
            repo.updatePasswordHash(u.id(), PasswordUtil.hash(password));
            log.info("存量账号密码哈希已升级为 BCrypt userId={}", u.id());
        }
        return new LoginResult(JwtUtil.issue(secret, u.id(), u.username(), u.role(), u.tokenVersion()),
                u.id(), u.username(), u.nickname(), u.role(), u.crowdTag());
    }
    /**
     * 校验 token：签名/过期 -> jti 黑名单（登出吊销）-> 查库复核状态与 token 版本号
     * （禁用/改密后旧 token 失效、降权即时生效），角色以数据库当前值为准。
     */
    public JwtUtil.Claims verify(String token) {
        JwtUtil.Claims claims = JwtUtil.parse(secret, token);
        if (claims == null) return null;
        if (revocations.isRevoked(claims.jti())) return null;
        return repo.findUserById(claims.userId())
                .filter(u -> !"DISABLED".equals(u.status()))
                .filter(u -> u.tokenVersion() == claims.tokenVersion())
                .map(u -> new JwtUtil.Claims(u.id(), u.username(), u.role(), claims.exp(),
                        claims.jti(), claims.iat(), claims.tokenVersion()))
                .orElse(null);
    }
    /** 退出登录：当前 token 的 jti 进黑名单立即失效（TTL=剩余有效期）；无 jti 的旧 token 以版本号递增兜底。 */
    public void logout(String token) {
        JwtUtil.Claims claims = JwtUtil.parse(secret, token);
        if (claims == null) throw BizException.unauthorized("未登录或登录已过期");
        long ttl = claims.exp() - java.time.Instant.now().getEpochSecond();
        if (claims.jti() == null || claims.jti().isBlank()) repo.bumpTokenVersion(claims.userId());
        else revocations.revoke(claims.jti(), ttl);
        log.info("event=user_logout userId={} result=token_revoked", claims.userId());
    }
    /** 修改密码：校验旧密码后更新哈希并递增 token 版本号，返回携带新 token 的登录结果。 */
    public LoginResult changePassword(long userId, String oldPassword, String newPassword) {
        if (newPassword == null || newPassword.length() < 8 || newPassword.length() > 72)
            throw BizException.badRequest("密码长度须为 8-72 位");
        User u = repo.findUserById(userId).orElseThrow(() -> BizException.notFound("用户不存在"));
        if (!PasswordUtil.matches(oldPassword, u.passwordHash()))
            throw BizException.unauthorized("旧密码不正确");
        if (PasswordUtil.matches(newPassword, u.passwordHash()))
            throw BizException.badRequest("新密码不能与旧密码相同");
        repo.updatePasswordAndBumpTokenVersion(userId, PasswordUtil.hash(newPassword));
        log.info("event=password_changed userId={} result=old_tokens_revoked", userId);
        return login(u.username(), newPassword);
    }
    /** 管理员禁用/启用用户：状态流转同时递增 token 版本号，禁用后旧 token 立即失效且不能再登录。 */
    public User setUserDisabled(long operatorId, long userId, boolean disabled) {
        if (operatorId == userId && disabled) throw BizException.badRequest("不能禁用自己的账号");
        User u = repo.findUserById(userId).orElseThrow(() -> BizException.notFound("用户不存在"));
        repo.setUserStatus(userId, disabled ? "DISABLED" : "ACTIVE");
        log.info("event=user_status_changed userId={} status={} operatorId={}",
                userId, disabled ? "DISABLED" : "ACTIVE", operatorId);
        return repo.findUserById(userId).orElseThrow();
    }
}
