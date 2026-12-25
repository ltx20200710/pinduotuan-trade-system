package com.ltx.trade.service;
/**
 * JWT 吊销黑名单存储：登出时把当前 token 的 jti 写入黑名单，
 * TTL 与 token 剩余有效期对齐，过期后自动清除。local 内存实现，prod Redis 实现。
 */
public interface TokenRevocationStore {
    void revoke(String jti, long ttlSeconds);
    boolean isRevoked(String jti);
    String mode();
}
