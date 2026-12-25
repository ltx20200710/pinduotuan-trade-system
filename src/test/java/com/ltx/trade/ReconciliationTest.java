package com.ltx.trade;

import com.ltx.trade.domain.Models.Activity;
import com.ltx.trade.domain.Models.Product;
import com.ltx.trade.service.CatalogService;
import com.ltx.trade.service.ReconciliationService;
import com.ltx.trade.stock.StockGateway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.*;

/** 库存一致性对账测试：正常通过、偏差告警检出、fix=true 按 DB 账本校准恢复。 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:reconciletest;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "trade.message.dispatch-enabled=false",
        "trade.reconcile.enabled=false"})
class ReconciliationTest {
    @Autowired CatalogService catalog;
    @Autowired StockGateway stockGateway;
    @Autowired ReconciliationService reconciliation;

    @Test void detectsMismatchAndFixesFromDbTruth() {
        Product p = catalog.createProduct("对账测试商品", "d", "", "数码", 10000, 0, "ON_SALE");
        Activity a = catalog.createActivity(p.id(), "对账测试团", 8000, 3, "GROUP_PRICE", 0, "ALL", "OPEN", 10, null, null);

        // 初始一致
        var clean = reconciliation.reconcile(false);
        assertEquals(0, clean.mismatchCount());

        // 人为制造缓存/网关与 DB 偏差（模拟崩溃窗口或标记过期未回补）
        stockGateway.initStock(a.id(), 7);
        var detected = reconciliation.reconcile(false);
        assertEquals(1, detected.mismatchCount());
        assertEquals(0, detected.fixedCount());
        assertEquals(a.id(), detected.mismatches().get(0).activityId());
        assertEquals(10, detected.mismatches().get(0).dbAvailable());
        assertEquals(7, detected.mismatches().get(0).gatewayAvailable());

        // fix=true 以 DB 最终账本校准
        var fixed = reconciliation.reconcile(true);
        assertEquals(1, fixed.fixedCount());
        assertEquals(10, stockGateway.remaining(a.id()));

        // 再次对账恢复 0 偏差
        assertEquals(0, reconciliation.reconcile(false).mismatchCount());
    }
}
