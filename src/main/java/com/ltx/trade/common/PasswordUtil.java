package com.ltx.trade.common;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.MessageDigest;
import java.util.Base64;
/**
 * 密码哈希：新密码统一使用 BCrypt（强度 12，自带随机盐）。
 * 历史 PBKDF2 哈希仅保留校验能力，用户登录成功后由 AuthService 自动升级为 BCrypt，
 * 避免存量账号被迫重置密码。
 */
public final class PasswordUtil {
    private static final BCryptPasswordEncoder BCRYPT = new BCryptPasswordEncoder(12);
    /** 用户不存在时也执行一次等价校验，抹平响应时间差异，降低账号枚举风险。 */
    private static final String DUMMY_HASH = "$2a$12$l52LmiblGHDsrMyWxfhYdOEICEXf.be01.0rvLHTEvGYMs5bNCo66";
    private PasswordUtil() {}
    public static String hash(String password) { return BCRYPT.encode(password); }
    public static boolean matches(String password, String stored) {
        if (password == null || stored == null) return false;
        if (isBcrypt(stored)) {
            try { return BCRYPT.matches(password, stored); } catch (IllegalArgumentException e) { return false; }
        }
        return matchesLegacyPbkdf2(password, stored);
    }
    /** 账号不存在时调用，返回值恒为 false，仅用于时间等价。 */
    public static boolean matchesDummy(String password) {
        try { BCRYPT.matches(password == null ? "" : password, DUMMY_HASH); } catch (IllegalArgumentException ignored) {}
        return false;
    }
    public static boolean needsUpgrade(String stored) { return stored != null && !isBcrypt(stored); }
    private static boolean isBcrypt(String stored) {
        return stored.startsWith("$2a$") || stored.startsWith("$2b$") || stored.startsWith("$2y$");
    }
    private static boolean matchesLegacyPbkdf2(String password, String stored) {
        try {
            String[] p = stored.split(":");
            if (p.length != 3) return false;
            byte[] salt = Base64.getDecoder().decode(p[1]);
            byte[] expected = Base64.getDecoder().decode(p[2]);
            PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, Integer.parseInt(p[0]), 256);
            byte[] actual = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            return MessageDigest.isEqual(expected, actual);
        } catch (Exception e) { return false; }
    }
}
