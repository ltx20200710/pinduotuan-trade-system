package com.ltx.trade;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ltx.trade.domain.Models.*;
import com.ltx.trade.repo.TradeRepository;
import com.ltx.trade.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
/** 可观测性：X-Request-Id 生成/透传、管理员指标接口权限与数值正确性。 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:obstest;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "trade.message.dispatch-enabled=false", "trade.ratelimit.threshold=10000"})
@AutoConfigureMockMvc
@org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability
class ObservabilityTest {
    @Autowired MockMvc mvc;
    @Autowired OrderService orders;
    @Autowired PaymentService payments;
    @Autowired CatalogService catalog;
    @Autowired TradeRepository repo;
    private final ObjectMapper json = new ObjectMapper();
    private String login(String u, String p) throws Exception {
        MvcResult r = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + u + "\",\"password\":\"" + p + "\"}"))
                .andExpect(status().isOk()).andReturn();
        return json.readTree(r.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data").path("token").asText();
    }
    @Test void requestIdGeneratedAndPropagated() throws Exception {
        // 未带链路 ID：服务端生成并回写响应头
        MvcResult r = mvc.perform(get("/api/health")).andExpect(status().isOk())
                .andExpect(header().exists("X-Request-Id")).andReturn();
        String generated = r.getResponse().getHeader("X-Request-Id");
        assertNotNull(generated);
        assertTrue(generated.matches("[A-Za-z0-9\\-]{1,64}"));
        // 合法链路 ID 透传
        mvc.perform(get("/api/health").header("X-Request-Id", "trace-abc-123"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Request-Id", "trace-abc-123"));
        // 非法字符不透传，替换为新生成值（防日志注入）
        MvcResult bad = mvc.perform(get("/api/health").header("X-Request-Id", "bad id\nwith-newline"))
                .andExpect(status().isOk()).andReturn();
        assertNotEquals("bad id\nwith-newline", bad.getResponse().getHeader("X-Request-Id"));
        // 错误响应同样带链路 ID
        mvc.perform(get("/api/trade/orders/mine")).andExpect(status().isUnauthorized())
                .andExpect(header().exists("X-Request-Id"));
    }
    @Test void metricsRequiresAdminAndValuesAreReal() throws Exception {
        mvc.perform(get("/api/admin/metrics")).andExpect(status().isUnauthorized());
        String user = login("user", "user123");
        mvc.perform(get("/api/admin/metrics").header("Authorization", "Bearer " + user))
                .andExpect(status().isForbidden());
        // 造数：2 单，1 单支付成功，1 单支付失败；死信 1 条
        long uid = repo.insertUser("obs" + System.nanoTime(), "x", "指标用户", "USER", "ALL");
        Product p = catalog.createProduct("指标商品" + System.nanoTime(), "d", "", "数码", 10000, 0, "ON_SALE");
        Activity a = catalog.createActivity(p.id(), "指标团", 8000, 5, "GROUP_PRICE", 0, "ALL", "OPEN", 10, null, null);
        Order o1 = orders.createOrder(uid, a.id(), 1, "req-obs-1-" + uid);
        payments.confirmPayment(uid, o1.orderNo(), true, "WECHAT");
        long uid2 = repo.insertUser("obs2" + System.nanoTime(), "x", "指标用户2", "USER", "ALL");
        Order o2 = orders.createOrder(uid2, a.id(), 1, "req-obs-2-" + uid2);
        payments.confirmPayment(uid2, o2.orderNo(), false, "WECHAT");
        repo.insertDeadLetter("obs-dead-" + uid, "ORDER_CREATED", "{}", "测试死信");

        String admin = login("admin", "admin123");
        MvcResult r = mvc.perform(get("/api/admin/metrics").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Request-Id")).andReturn();
        JsonNode d = json.readTree(r.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
        assertEquals(2, d.path("totalOrders").asLong());
        assertEquals(1, d.path("ordersByStatus").path("PAID").asLong());
        assertEquals(1, d.path("ordersByStatus").path("PAY_FAILED").asLong());
        assertEquals(0, d.path("ordersByStatus").path("LOCKED").asLong());
        assertEquals(2, d.path("todayOrders").asLong());
        assertEquals(2, d.path("payment").path("total").asLong());
        assertEquals(1, d.path("payment").path("paid").asLong());
        assertEquals(1, d.path("payment").path("failed").asLong());
        assertEquals(0.5, d.path("payment").path("successRate").asDouble(), 0.0001);
        assertEquals(1, d.path("deadLetters").asLong());
        assertTrue(d.path("pendingMessages").asLong() >= 2, "订单/支付 outbox 待投递");
        assertTrue(d.path("rateLimitRejected").isNumber());
        assertEquals("in-memory-sliding", d.path("rateLimitCounterMode").asText());
    }
    @Test void prometheusMetricsExposed() throws Exception {
        MvcResult r = mvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk()).andReturn();
        String body = r.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(body.contains("trade_dead_letter_count"), "应暴露死信 Gauge 指标");
        assertTrue(body.contains("trade_reconcile_mismatch_count"), "应暴露对账偏差 Gauge 指标");
    }
}
