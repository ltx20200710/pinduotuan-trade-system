package com.ltx.trade.ratelimit;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** local profile 配置通道：进程内发布/订阅广播，prod profile 使用 Redis Pub/Sub + 定时快照对账。 */
@Component
@Profile("!prod & !middleware")
public class LocalConfigChannel implements ConfigChannel {
    private static final Logger log = LoggerFactory.getLogger(LocalConfigChannel.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private final List<Consumer<String>> subscribers = new CopyOnWriteArrayList<>();

    public LocalConfigChannel(RateLimitConfig config) {
        subscribe(json -> applyJson(config, json));
    }

    public void subscribe(Consumer<String> c) { subscribers.add(c); }
    public void publish(String json) { subscribers.forEach(c -> c.accept(json)); }
    public String mode() { return "local-event-bus"; }

    public static void applyJson(RateLimitConfig config, String json) {
        if (json == null || json.isBlank()) return;
        try {
            JsonNode root = JSON.readTree(json);
            int threshold = root.path("threshold").asInt(config.threshold());
            int window = root.path("windowSeconds").asInt(config.windowSeconds());
            long version = root.path("version").asLong(0);
            Set<String> black = new HashSet<>();
            JsonNode bl = root.path("blacklist");
            if (bl.isArray()) {
                bl.forEach(n -> { if (n.isTextual()) black.add(n.asText()); });
            }
            config.apply(threshold, window, black, version);
        } catch (Exception e) {
            log.warn("限流配置 JSON 解析失败: {}", e.getMessage());
        }
    }
}
