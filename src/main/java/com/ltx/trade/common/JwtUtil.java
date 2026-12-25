package com.ltx.trade.common;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
/**
 * JWT（HS256）签发与校验。payload 含 sub/username/role/iat/exp，
 * 以及 jti（单 token 吊销标识，登出黑名单用）与 tv（用户 token 版本号，
 * 改密码/管理员禁用时递增使全部旧 token 失效）。
 */
public final class JwtUtil {
    private JwtUtil() {}
    public record Claims(long userId, String username, String role, long exp, String jti, long iat, int tokenVersion) {
        public Claims(long userId, String username, String role, long exp) {
            this(userId, username, role, exp, "", 0, 0);
        }
    }
    public static String issue(String secret, long userId, String username, String role) {
        return issue(secret, userId, username, role, 0);
    }
    public static String issue(String secret, long userId, String username, String role, int tokenVersion) {
        long iat = Instant.now().getEpochSecond();
        long exp = iat + 24 * 3600;
        String header = b64("{\"alg\":\"HS256\",\"typ\":\"JWT\"}");
        String payload = b64("{\"sub\":" + userId + ",\"username\":\"" + escape(username) + "\",\"role\":\""
                + escape(role) + "\",\"tv\":" + tokenVersion + ",\"jti\":\"" + UUID.randomUUID()
                + "\",\"iat\":" + iat + ",\"exp\":" + exp + "}");
        String data = header + "." + payload;
        return data + "." + sign(secret, data);
    }
    public static Claims parse(String secret, String token) {
        try {
            if (token == null || token.length() > 4096) return null;
            String[] p = token.split("\\.");
            if (p.length != 3) return null;
            // 固定校验 alg=HS256，拒绝 alg=none / 算法混淆类 token
            String headerJson = new String(Base64.getUrlDecoder().decode(p[0]), StandardCharsets.UTF_8);
            if (!"HS256".equals(extractOrNull(headerJson, "\"alg\"\\s*:\\s*\"([^\"]+)\""))) return null;
            if (!MessageDigestEquals.equals(sign(secret, p[0] + "." + p[1]), p[2])) return null;
            String json = new String(Base64.getUrlDecoder().decode(p[1]), StandardCharsets.UTF_8);
            long exp = Long.parseLong(extract(json, "\"exp\":(\\d+)"));
            if (exp < Instant.now().getEpochSecond()) return null;
            String tv = extractOrNull(json, "\"tv\":(\\d+)");
            String iat = extractOrNull(json, "\"iat\":(\\d+)");
            String jti = extractOrNull(json, "\"jti\":\"([^\"]+)\"");
            return new Claims(Long.parseLong(extract(json, "\"sub\":(\\d+)")),
                    extract(json, "\"username\":\"([^\"]+)\""), extract(json, "\"role\":\"([^\"]+)\""), exp,
                    jti == null ? "" : jti, iat == null ? 0 : Long.parseLong(iat),
                    tv == null ? 0 : Integer.parseInt(tv));
        } catch (Exception e) { return null; }
    }
    private static String escape(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
    private static String extract(String s, String regex) {
        String v = extractOrNull(s, regex);
        if (v == null) throw new IllegalArgumentException("missing claim");
        return v;
    }
    private static String extractOrNull(String s, String regex) {
        Matcher m = Pattern.compile(regex).matcher(s);
        return m.find() ? m.group(1) : null;
    }
    private static String b64(String s) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }
    private static String sign(String secret, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
    private static final class MessageDigestEquals {
        static boolean equals(String a, String b) {
            return java.security.MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
        }
    }
}
