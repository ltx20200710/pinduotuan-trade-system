package com.ltx.trade;
import com.ltx.trade.repo.TradeRepository;
import com.ltx.trade.service.CatalogService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import static org.junit.jupiter.api.Assertions.*;
/** 数据层：关键索引齐备、活动列表批量查询正确（防 N+1 回归）。 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:datalayertest;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "trade.message.dispatch-enabled=false"})
class DataLayerTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired TradeRepository repo;
    @Autowired CatalogService catalog;
    @Test void keyIndexesExist() {
        Set<String> indexes = jdbc.queryForList(
                "SELECT DISTINCT LOWER(INDEX_NAME) FROM INFORMATION_SCHEMA.INDEXES WHERE LOWER(TABLE_SCHEMA)='public'",
                String.class).stream().collect(Collectors.toSet());
        for (String idx : List.of("idx_order_user_status", "idx_order_activity", "idx_order_status_expire",
                "idx_order_created_at", "idx_message_status_retry", "idx_message_biz_key", "idx_event_order_no",
                "idx_activity_product", "idx_activity_status_end", "idx_product_category",
                "idx_payment_order_no", "idx_payment_user_status", "idx_payment_status_created")) {
            assertTrue(indexes.contains(idx), "缺少索引 " + idx + "，现有: " + indexes);
        }
    }
    @Test void batchQueriesForActivityList() {
        var activities = repo.listActivities();
        assertFalse(activities.isEmpty());
        var products = catalog.productsByIds(activities.stream().map(a -> a.productId()).toList());
        var stocks = catalog.stocksByActivityIds(activities.stream().map(a -> a.id()).toList());
        for (var a : activities) {
            assertNotNull(products.get(a.productId()), "活动 " + a.id() + " 商品批量查询缺失");
            assertNotNull(stocks.get(a.id()), "活动 " + a.id() + " 库存批量查询缺失");
            assertEquals(catalog.product(a.productId()).name(), products.get(a.productId()).name());
            assertEquals(catalog.stock(a.id()).availableStock(), stocks.get(a.id()).availableStock());
        }
        assertTrue(repo.findProductsByIds(List.of()).isEmpty());
        assertTrue(repo.findStockByActivityIds(List.of()).isEmpty());
    }
}
