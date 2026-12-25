package com.ltx.trade.stock;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scripting.support.ResourceScriptSource;
import org.springframework.stereotype.Component;
import java.util.List;
/** prod profile：真实 Redis 执行 lua/reserve_stock.lua / release_stock.lua 原子脚本。 */
@Component
@Profile({"prod","middleware"})
public class RedisStockGateway implements StockGateway {
    private final StringRedisTemplate redis;
    private final DefaultRedisScript<Long> reserveScript;
    private final DefaultRedisScript<Long> releaseScript;
    public RedisStockGateway(StringRedisTemplate redis) {
        this.redis = redis;
        this.reserveScript = script("lua/reserve_stock.lua");
        this.releaseScript = script("lua/release_stock.lua");
    }
    private DefaultRedisScript<Long> script(String path) {
        DefaultRedisScript<Long> s = new DefaultRedisScript<>();
        s.setScriptSource(new ResourceScriptSource(new ClassPathResource(path)));
        s.setResultType(Long.class);
        return s;
    }
    private String stockKey(long a) { return "trade:stock:" + a; }
    private String markKey(long a, long u) { return "trade:mark:" + a + ":" + u; }
    public long tryReserve(long activityId, long userId, int quantity) {
        Long r = redis.execute(reserveScript, List.of(stockKey(activityId), markKey(activityId, userId)),
                String.valueOf(quantity), "86400");
        return r == null ? -2 : r;
    }
    public void release(long activityId, long userId, int quantity) {
        redis.execute(releaseScript, List.of(stockKey(activityId), markKey(activityId, userId)), String.valueOf(quantity));
    }
    public void initStock(long activityId, int value) { redis.opsForValue().set(stockKey(activityId), String.valueOf(value)); }
    public void addStock(long activityId, int quantity) { redis.opsForValue().increment(stockKey(activityId), quantity); }
    public long remaining(long activityId) {
        String v = redis.opsForValue().get(stockKey(activityId));
        return v == null ? -1 : Long.parseLong(v);
    }
    public String mode() { return "redis-lua"; }
}
