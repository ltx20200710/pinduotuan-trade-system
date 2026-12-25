package com.ltx.trade.service;

import com.ltx.trade.domain.Models.Stock;
import com.ltx.trade.repo.TradeRepository;
import com.ltx.trade.stock.StockGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 库存一致性对账服务：
 * 1) 校验每个活动的 DB 库存等式（available + locked + sold == total）；
 * 2) 校验库存网关（local 内存 / prod Redis Lua）可用库存与 DB available_stock 是否一致；
 * 3) 检测到偏差时记录结构化告警日志，fix=true 时以 DB 最终账本为准校准库存网关。
 */
@Service
public class ReconciliationService {
    private static final Logger log = LoggerFactory.getLogger(ReconciliationService.class);
    private final TradeRepository repo;
    private final StockGateway stockGateway;
    private final boolean enabled;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.ltx.trade.config.TradeMetrics metrics;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.ltx.trade.lock.DistributedLock distributedLock;

    public ReconciliationService(TradeRepository repo, StockGateway stockGateway,
                                 @Value("${trade.reconcile.enabled:true}") boolean enabled) {
        this.repo = repo;
        this.stockGateway = stockGateway;
        this.enabled = enabled;
    }

    public record Item(long activityId, int dbTotal, int dbAvailable, int dbLocked, int dbSold,
                       long gatewayAvailable, boolean equationOk, boolean gatewayMatched, boolean fixed) {}

    public record Report(String checkedAt, String gatewayMode, int totalChecked,
                         int mismatchCount, int equationBrokenCount, int fixedCount, List<Item> mismatches) {}

    public Report reconcile(boolean fix) {
        List<Stock> stocks = repo.listStock();
        List<Item> mismatches = new ArrayList<>();
        int eqBroken = 0;
        int fixedCount = 0;
        for (Stock s : stocks) {
            boolean eqOk = s.availableStock() + s.lockedStock() + s.soldStock() == s.totalStock();
            long gw = stockGateway.remaining(s.activityId());
            boolean gwMatch = gw == s.availableStock();
            boolean fixed = false;
            if (!eqOk) {
                eqBroken++;
                log.error("event=stock_equation_broken activityId={} total={} available={} locked={} sold={}",
                        s.activityId(), s.totalStock(), s.availableStock(), s.lockedStock(), s.soldStock());
            }
            if (!gwMatch) {
                log.warn("event=stock_reconcile_mismatch activityId={} dbAvailable={} gatewayAvailable={} fix={}",
                        s.activityId(), s.availableStock(), gw, fix);
                if (fix && eqOk) {
                    stockGateway.initStock(s.activityId(), s.availableStock());
                    fixed = true;
                    fixedCount++;
                    log.info("event=stock_reconcile_fixed activityId={} resetTo={}",
                            s.activityId(), s.availableStock());
                }
            }
            if (!eqOk || !gwMatch) {
                mismatches.add(new Item(s.activityId(), s.totalStock(), s.availableStock(),
                        s.lockedStock(), s.soldStock(), gw, eqOk, gwMatch, fixed));
            }
        }
        if (metrics != null) metrics.setReconcileMismatchCount(mismatches.size());
        return new Report(LocalDateTime.now().toString(), stockGateway.mode(),
                stocks.size(), mismatches.size(), eqBroken, fixedCount, mismatches);
    }

    /** 定时巡检：默认每 5 分钟执行一次（分布式锁防多实例并发巡检，只告警不自动改写）。 */
    @Scheduled(fixedDelayString = "${trade.reconcile.interval-ms:300000}",
            initialDelayString = "${trade.reconcile.initial-delay-ms:60000}")
    public void scheduledCheck() {
        if (!enabled) return;
        Runnable task = () -> {
            Report r = reconcile(false);
            if (r.mismatchCount() > 0) {
                log.warn("event=stock_reconcile_summary checked={} mismatches={} equationBroken={}",
                        r.totalChecked(), r.mismatchCount(), r.equationBrokenCount());
            }
        };
        if (distributedLock != null) distributedLock.runIfAcquired("reconcile-scan", 60_000, task);
        else task.run();
    }
}
