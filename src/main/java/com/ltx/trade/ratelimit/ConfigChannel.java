package com.ltx.trade.ratelimit;
/** 配置广播通道：本地为事件总线，prod 为 Redis Pub/Sub（channel=trade:dcc:ratelimit）。 */
public interface ConfigChannel {
    void publish(String json);
    String mode();
}
