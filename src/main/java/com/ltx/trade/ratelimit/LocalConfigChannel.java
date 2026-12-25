package com.ltx.trade.ratelimit;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.regex.*;
/** local profile 配置通道：进程内发布/订阅广播，prod profile 使用 Redis Pub/Sub。 */
@Component
@Profile("!prod & !middleware")
public class LocalConfigChannel implements ConfigChannel {
    private final RateLimitConfig config;
    private final List<Consumer<String>> subscribers = new CopyOnWriteArrayList<>();
    public LocalConfigChannel(RateLimitConfig config) {
        this.config = config;
        subscribe(json -> applyJson(config, json));
    }
    public void subscribe(Consumer<String> c) { subscribers.add(c); }
    public void publish(String json) { subscribers.forEach(c -> c.accept(json)); }
    public String mode() { return "local-event-bus"; }
    public static void applyJson(RateLimitConfig config, String json) {
        int threshold = intOf(json, "threshold", config.threshold());
        int window = intOf(json, "windowSeconds", config.windowSeconds());
        long version = longOf(json, "version", 0);
        Set<String> black = new java.util.HashSet<>();
        Matcher m = Pattern.compile("\"blacklist\":\\[([^\\]]*)\\]").matcher(json);
        if (m.find()) {
            Matcher s = Pattern.compile("\"([^\"]+)\"").matcher(m.group(1));
            while (s.find()) black.add(s.group(1));
        }
        config.apply(threshold, window, black, version);
    }
    private static int intOf(String json, String key, int def) {
        Matcher m = Pattern.compile("\"" + key + "\":(\\d+)").matcher(json);
        return m.find() ? Integer.parseInt(m.group(1)) : def;
    }
    private static long longOf(String json, String key, long def) {
        Matcher m = Pattern.compile("\"" + key + "\":(\\d+)").matcher(json);
        return m.find() ? Long.parseLong(m.group(1)) : def;
    }
}
