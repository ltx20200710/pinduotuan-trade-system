package com.ltx.trade.ratelimit;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * prod/middleware profile：Redis Pub/Sub 实时广播 + 持久化快照定时对账。
 * 发布时先写入 SNAPSHOT_KEY 持久化最新配置，再经 Pub/Sub 推送免重启生效；
 * 各实例启动时及每 30 秒拉取快照比对版本号，彻底兜底 Pub/Sub at-most-once 丢消息与新扩容实例冷启动问题。
 */
@Component
@Profile({"prod", "middleware"})
public class RedisConfigChannel implements ConfigChannel {
    private static final Logger log = LoggerFactory.getLogger(RedisConfigChannel.class);
    public static final String CHANNEL = "trade:dcc:ratelimit";
    public static final String SNAPSHOT_KEY = "trade:dcc:ratelimit:latest";
    private final StringRedisTemplate redis;
    private final RedisMessageListenerContainer container;
    private final RateLimitConfig config;

    public RedisConfigChannel(StringRedisTemplate redis, RedisMessageListenerContainer container, RateLimitConfig config) {
        this.redis = redis;
        this.container = container;
        this.config = config;
    }

    @PostConstruct
    public void listen() {
        container.addMessageListener((message, pattern) ->
                LocalConfigChannel.applyJson(config, new String(message.getBody(), StandardCharsets.UTF_8)),
                new ChannelTopic(CHANNEL));
        pullSnapshot(); // 实例启动即拉取最新配置，避免新扩容节点落后
    }

    public void publish(String json) {
        redis.opsForValue().set(SNAPSHOT_KEY, json);
        redis.convertAndSend(CHANNEL, json);
    }

    /** 定时对账拉取：Pub/Sub 丢消息时由版本号幂等追平（旧版本会被 RateLimitConfig.apply 忽略）。 */
    @Scheduled(fixedDelayString = "${trade.ratelimit.sync-interval-ms:30000}")
    public void pullSnapshot() {
        try {
            String latest = redis.opsForValue().get(SNAPSHOT_KEY);
            if (latest != null && !latest.isBlank()) {
                LocalConfigChannel.applyJson(config, latest);
            }
        } catch (Exception e) {
            log.warn("event=dcc_snapshot_sync_failed err={}", e.getMessage());
        }
    }

    public String mode() { return "redis-pubsub+sync"; }
}
