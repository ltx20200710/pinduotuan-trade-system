package com.ltx.trade.ratelimit;
/**
 * 限流计数抽象：固定窗口计数，key 含接口标识与用户/IP 身份（如 trial:user）。
 * local 为进程内内存实现，prod 为 Redis Lua 原子计数（多实例共享同一窗口）。
 */
public interface RateLimitCounter {
    /** 窗口内计数 +1，计数不超过阈值返回 true（放行），超限返回 false。 */
    boolean tryAcquire(String key, int threshold, int windowSeconds);
    String mode();
    /** 清空窗口（仅内存实现有意义，供测试复位；Redis 实现为无操作）。 */
    default void clear() {}
}
