package com.ltx.trade.config;
import com.ltx.trade.repo.TradeRepository;
import com.ltx.trade.stock.StockGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
/** 启动时把 DB 可用库存同步到库存网关（Redis 预热 / 本地网关初始化）。 */
@Component
public class StockInitializer implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(StockInitializer.class);
    private final TradeRepository repo;
    private final StockGateway gateway;
    public StockInitializer(TradeRepository repo, StockGateway gateway) { this.repo = repo; this.gateway = gateway; }
    public void run(ApplicationArguments args) {
        repo.listStock().forEach(s -> gateway.initStock(s.activityId(), s.availableStock()));
        log.info("库存网关初始化完成 mode={} activities={}", gateway.mode(), repo.listStock().size());
    }
}
