package com.ltx.trade.stock;
/**
 * 库存网关：对应 Redis + Lua 原子预扣。
 * 返回码与 lua/reserve_stock.lua 一致：>=0 预扣后剩余；-1 库存不足；-2 未初始化；-3 用户已下单标记存在。
 */
public interface StockGateway {
    long tryReserve(long activityId, long userId, int quantity);
    void release(long activityId, long userId, int quantity);
    void initStock(long activityId, int stock);
    void addStock(long activityId, int quantity);
    long remaining(long activityId);
    String mode();
}
