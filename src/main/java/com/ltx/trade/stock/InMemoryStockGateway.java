package com.ltx.trade.stock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
/**
 * local profile 库存网关：以同一把锁串行化「库存判断+预扣+用户标记」，语义与 Lua 脚本原子执行一致。
 * 启动时加载 lua/reserve_stock.lua 并记录其哈希，确保脚本与本地逻辑同源维护。
 * prod profile 使用 RedisStockGateway 在 Redis 中执行同一脚本。
 */
@Component
@Profile("!prod & !middleware")
public class InMemoryStockGateway implements StockGateway {
    private static final Logger log = LoggerFactory.getLogger(InMemoryStockGateway.class);
    private final ConcurrentHashMap<Long, AtomicInteger> stock = new ConcurrentHashMap<>();
    private final Set<String> userMarks = ConcurrentHashMap.newKeySet();
    private final Object lock = new Object();
    public InMemoryStockGateway() {
        try {
            String lua = new ClassPathResource("lua/reserve_stock.lua").getContentAsString(StandardCharsets.UTF_8);
            log.info("已加载 Lua 预扣脚本 reserve_stock.lua, length={}, hash={}", lua.length(), lua.hashCode());
        } catch (Exception e) { log.warn("Lua 脚本加载失败", e); }
    }
    public long tryReserve(long activityId, long userId, int quantity) {
        synchronized (lock) {
            AtomicInteger s = stock.get(activityId);
            if (s == null) return -2;
            String mark = activityId + ":" + userId;
            if (userMarks.contains(mark)) return -3;
            if (s.get() < quantity) return -1;
            int remain = s.addAndGet(-quantity);
            userMarks.add(mark);
            return remain;
        }
    }
    public void release(long activityId, long userId, int quantity) {
        synchronized (lock) {
            String mark = activityId + ":" + userId;
            if (!userMarks.remove(mark)) return; // 幂等：无标记不重复回补
            AtomicInteger s = stock.get(activityId);
            if (s != null) s.addAndGet(quantity);
        }
    }
    public void initStock(long activityId, int value) { stock.put(activityId, new AtomicInteger(value)); }
    public void addStock(long activityId, int quantity) {
        stock.computeIfAbsent(activityId, k -> new AtomicInteger(0)).addAndGet(quantity);
    }
    public long remaining(long activityId) {
        AtomicInteger s = stock.get(activityId); return s == null ? -1 : s.get();
    }
    public String mode() { return "local-atomic"; }
}
