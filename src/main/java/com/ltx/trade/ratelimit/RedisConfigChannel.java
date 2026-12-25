package com.ltx.trade.ratelimit;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.stereotype.Component;
import jakarta.annotation.PostConstruct;
/** prod profile：真实 Redis Pub/Sub 广播限流配置，免重启刷新各实例。 */
@Component
@Profile({"prod","middleware"})
public class RedisConfigChannel implements ConfigChannel {
    public static final String CHANNEL = "trade:dcc:ratelimit";
    private final StringRedisTemplate redis;
    private final RedisMessageListenerContainer container;
    private final RateLimitConfig config;
    public RedisConfigChannel(StringRedisTemplate redis, RedisMessageListenerContainer container, RateLimitConfig config) {
        this.redis = redis; this.container = container; this.config = config;
    }
    @PostConstruct
    public void listen() {
        container.addMessageListener((message, pattern) ->
                LocalConfigChannel.applyJson(config, new String(message.getBody(), java.nio.charset.StandardCharsets.UTF_8)),
                new ChannelTopic(CHANNEL));
    }
    public void publish(String json) { redis.convertAndSend(CHANNEL, json); }
    public String mode() { return "redis-pubsub"; }
}
