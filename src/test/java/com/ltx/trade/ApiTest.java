package com.ltx.trade;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import com.ltx.trade.ratelimit.RateLimitAspect;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:apitest;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "trade.message.dispatch-enabled=false"})
@AutoConfigureMockMvc
class ApiTest {
    @Autowired MockMvc mvc;
    @Autowired RateLimitAspect aspect;
    private final ObjectMapper json = new ObjectMapper();
    // 登录 token 全类复用，避免每个用例重复 BCrypt 校验拖慢套件（token 有效期 24 小时）
    private static String adminToken, userToken;
    @BeforeEach void login() throws Exception {
        aspect.clearWindows();
        if (adminToken == null) adminToken = token("admin", "admin123");
        if (userToken == null) userToken = token("user", "user123");
        // 复位限流配置
        mvc.perform(put("/api/admin/ratelimit").header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"threshold\":60,\"windowSeconds\":60,\"blacklist\":[]}")).andExpect(status().isOk());
        aspect.clearWindows();
    }
    private String token(String u, String p) throws Exception {
        MvcResult r = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + u + "\",\"password\":\"" + p + "\"}"))
                .andExpect(status().isOk()).andReturn();
        return json.readTree(r.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data").path("token").asText();
    }

    private String registerUser() throws Exception {
        String name = "u" + System.nanoTime();
        MvcResult reg = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + name + "\",\"password\":\"secret123\",\"nickname\":\"测试用户\"}"))
                .andExpect(status().isOk()).andReturn();
        return json.readTree(reg.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data").path("token").asText();
    }
    private JsonNode createOrder(String tk, long activityId, String extra) throws Exception {
        MvcResult r = mvc.perform(post("/api/trade/orders").header("Authorization", "Bearer " + tk)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"activityId\":" + activityId + ",\"quantity\":1,\"requestId\":\"req-"
                                + System.nanoTime() + "\"" + extra + "}"))
                .andExpect(status().isOk()).andReturn();
        return json.readTree(r.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
    }
    private int availableStock(long activityId) throws Exception {
        MvcResult r = mvc.perform(get("/api/activities/" + activityId)).andExpect(status().isOk()).andReturn();
        return json.readTree(r.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data").path("stock").path("availableStock").asInt();
    }
    @Test void healthAndCatalogPublic() throws Exception {
        mvc.perform(get("/api/health")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("UP"));
        mvc.perform(get("/api/products")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").exists());
        mvc.perform(get("/api/activities")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].activity.title").exists())
                .andExpect(jsonPath("$.data[0].stock.availableStock").exists());
    }
    @Test void unauthenticatedAndForbidden() throws Exception {
        mvc.perform(get("/api/trade/orders/mine")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/orders").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"user\",\"password\":\"bad\"}"))
                .andExpect(status().isUnauthorized());
    }
    @Test void adminCrudProductAndActivity() throws Exception {
        MvcResult r = mvc.perform(post("/api/admin/products").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"测试新品\",\"description\":\"d\",\"imageUrl\":\"\",\"originalPrice\":5000,\"status\":\"ON_SALE\"}"))
                .andExpect(status().isOk()).andReturn();
        long pid = json.readTree(r.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data").path("id").asLong();
        mvc.perform(put("/api/admin/products/" + pid).header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"测试新品改\",\"description\":\"d2\",\"imageUrl\":\"\",\"originalPrice\":6000,\"status\":\"ON_SALE\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.name").value("测试新品改"));
        MvcResult ra = mvc.perform(post("/api/admin/activities").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + pid + ",\"title\":\"新品团\",\"groupPrice\":4500,\"targetSize\":2,\"discountType\":\"GROUP_PRICE\",\"discountValue\":0,\"crowdTag\":\"ALL\",\"status\":\"OPEN\",\"stock\":10}"))
                .andExpect(status().isOk()).andReturn();
        long aid = json.readTree(ra.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data").path("id").asLong();
        mvc.perform(post("/api/admin/activities/" + aid + "/stock").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":5}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.availableStock").value(15));
        mvc.perform(delete("/api/admin/activities/" + aid).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        mvc.perform(delete("/api/admin/products/" + pid).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
    }
    @Test void integrationTrialLockPayMine() throws Exception {
        // 注册新用户走完整流程（新人人群可参加活动1）
        String name = "api" + System.nanoTime();
        MvcResult reg = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + name + "\",\"password\":\"secret123\",\"nickname\":\"接口用户\"}"))
                .andExpect(status().isOk()).andReturn();
        String tk = json.readTree(reg.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data").path("token").asText();
        mvc.perform(post("/api/trade/trial").header("Authorization", "Bearer " + tk)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"activityId\":1,\"quantity\":1}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.payAmount").value(41310));
        MvcResult created = mvc.perform(post("/api/trade/orders").header("Authorization", "Bearer " + tk)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"activityId\":1,\"quantity\":1,\"requestId\":\"api-req-" + name + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("LOCKED")).andReturn();
        String orderNo = json.readTree(created.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data").path("orderNo").asText();
        mvc.perform(post("/api/trade/orders/" + orderNo + "/pay").header("Authorization", "Bearer " + tk)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"success\":true,\"channel\":\"WECHAT\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PAID"))
                .andExpect(jsonPath("$.data.payChannel").value("WECHAT"));
        mvc.perform(get("/api/trade/orders/mine").header("Authorization", "Bearer " + tk))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].orderNo").value(orderNo));
        mvc.perform(get("/api/trade/orders/" + orderNo).header("Authorization", "Bearer " + tk))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.events[0].eventType").exists());
    }
    @Test void rateLimitDynamicThresholdAndBlacklist() throws Exception {
        // 动态改阈值为2：前2次试算放行，第3次429
        mvc.perform(put("/api/admin/ratelimit").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"threshold\":2,\"windowSeconds\":60,\"blacklist\":[]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.threshold").value(2));
        aspect.clearWindows();
        for (int i = 0; i < 2; i++) {
            mvc.perform(post("/api/trade/trial").header("Authorization", "Bearer " + userToken)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"activityId\":2,\"quantity\":1}"))
                    .andExpect(status().isOk());
        }
        mvc.perform(post("/api/trade/trial").header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"activityId\":2,\"quantity\":1}"))
                .andExpect(status().isTooManyRequests());
        // 动态改回大阈值后立即生效（免重启）
        mvc.perform(put("/api/admin/ratelimit").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"threshold\":100,\"windowSeconds\":60,\"blacklist\":[]}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/trade/trial").header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"activityId\":2,\"quantity\":1}"))
                .andExpect(status().isOk());
        // 黑名单拒绝
        mvc.perform(put("/api/admin/ratelimit").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"threshold\":100,\"windowSeconds\":60,\"blacklist\":[\"user\"]}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/trade/trial").header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"activityId\":2,\"quantity\":1}"))
                .andExpect(status().isForbidden());
    }

    @Test void healthDoesNotLeakInternalsButAdminSystemDoes() throws Exception {
        mvc.perform(get("/api/health")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("UP"))
                .andExpect(jsonPath("$.data.stockMode").doesNotExist())
                .andExpect(jsonPath("$.data.brokerMode").doesNotExist())
                .andExpect(jsonPath("$.data.configChannel").doesNotExist());
        mvc.perform(get("/api/admin/system").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/system").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.stockMode").exists())
                .andExpect(jsonPath("$.data.brokerMode").exists());
        mvc.perform(post("/api/admin/products").header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"越权商品\",\"originalPrice\":100}"))
                .andExpect(status().isForbidden());
    }
    @Test void searchCategoryAndPagination() throws Exception {
        MvcResult kw = mvc.perform(get("/api/products").param("keyword", "耳机"))
                .andExpect(status().isOk()).andReturn();
        JsonNode kwList = json.readTree(kw.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
        assertTrue(kwList.size() >= 1);
        assertTrue(kwList.get(0).path("name").asText().contains("耳机"));
        MvcResult cat = mvc.perform(get("/api/products").param("category", "数码"))
                .andExpect(status().isOk()).andReturn();
        JsonNode catList = json.readTree(cat.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
        assertTrue(catList.size() >= 3);
        catList.forEach(n -> assertEquals("数码", n.path("category").asText()));
        MvcResult act = mvc.perform(get("/api/activities").param("category", "食品"))
                .andExpect(status().isOk()).andReturn();
        JsonNode actList = json.readTree(act.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
        assertTrue(actList.size() >= 1);
        assertEquals("食品", actList.get(0).path("product").path("category").asText());
        assertEquals("/images/food.webp", actList.get(0).path("product").path("imageUrl").asText());
        assertTrue(actList.get(0).path("activity").path("endTime").isTextual());
        // 注入式关键字只按字面匹配，不返回全表
        MvcResult inj = mvc.perform(get("/api/products").param("keyword", "' OR '1'='1"))
                .andExpect(status().isOk()).andReturn();
        assertEquals(0, json.readTree(inj.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data").size());
        MvcResult pct = mvc.perform(get("/api/products").param("keyword", "%"))
                .andExpect(status().isOk()).andReturn();
        assertEquals(0, json.readTree(pct.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data").size());
        // 显式分页返回 {list,total,page,size}，默认仍为数组（上方断言已覆盖）
        mvc.perform(get("/api/products").param("page", "1").param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.list.length()").value(5))
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.size").value(5));
        MvcResult page1 = mvc.perform(get("/api/products").param("page", "1").param("size", "5")).andReturn();
        long total = json.readTree(page1.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data").path("total").asLong();
        assertTrue(total >= 12, "种子商品至少 12 个，实际 " + total);
        mvc.perform(get("/api/products").param("page", "0")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/products").param("size", "101")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/activities").param("keyword", "坚果").param("page", "1").param("size", "10"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1));
    }
    @Test void cancelOrderRestoresStockAndOwnershipEnforced() throws Exception {
        String tkA = registerUser(), tkB = registerUser();
        int before = availableStock(3);
        JsonNode order = createOrder(tkA, 3,
                ",\"receiverName\":\"张三\",\"receiverPhone\":\"13800138000\",\"receiverAddress\":\"上海市徐汇区漕溪北路 1 号\"");
        assertEquals("LOCKED", order.path("status").asText());
        assertEquals("张三", order.path("receiverName").asText());
        assertEquals("13800138000", order.path("receiverPhone").asText());
        assertEquals("上海市徐汇区漕溪北路 1 号", order.path("receiverAddress").asText());
        assertEquals(before - 1, availableStock(3));
        long id = order.path("id").asLong();
        String orderNo = order.path("orderNo").asText();
        // 他人不可取消/查看/退款
        mvc.perform(post("/api/orders/" + id + "/cancel").header("Authorization", "Bearer " + tkB))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/trade/orders/" + orderNo).header("Authorization", "Bearer " + tkB))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/orders/" + id + "/refund").header("Authorization", "Bearer " + tkB))
                .andExpect(status().isForbidden());
        // 本人按数字主键取消，库存回补；重复取消幂等
        mvc.perform(post("/api/orders/" + id + "/cancel").header("Authorization", "Bearer " + tkA))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CANCELLED"));
        assertEquals(before, availableStock(3));
        mvc.perform(post("/api/trade/orders/" + orderNo + "/cancel").header("Authorization", "Bearer " + tkA))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CANCELLED"));
        // 已取消订单不可退款；取消后支付到达走退款补偿
        mvc.perform(post("/api/orders/" + id + "/refund").header("Authorization", "Bearer " + tkA))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/trade/orders/" + orderNo + "/pay").header("Authorization", "Bearer " + tkA)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"success\":true,\"channel\":\"WECHAT\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("COMPENSATED"));
    }
    @Test void refundOnlyForPaidOrders() throws Exception {
        String tk = registerUser();
        JsonNode order = createOrder(tk, 6, "");
        String orderNo = order.path("orderNo").asText();
        // 未支付不可退款，应取消
        mvc.perform(post("/api/trade/orders/" + orderNo + "/refund").header("Authorization", "Bearer " + tk))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/trade/orders/" + orderNo + "/pay").header("Authorization", "Bearer " + tk)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"success\":true,\"channel\":\"ALIPAY\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PAID"))
                .andExpect(jsonPath("$.data.payChannel").value("ALIPAY"));
        // 已支付不可取消
        mvc.perform(post("/api/orders/" + orderNo + "/cancel").header("Authorization", "Bearer " + tk))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/orders/" + orderNo + "/refund").header("Authorization", "Bearer " + tk))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("REFUNDED"));
        mvc.perform(post("/api/orders/" + orderNo + "/refund").header("Authorization", "Bearer " + tk))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("REFUNDED"));
    }
    @Test void receiverValidation() throws Exception {
        String tk = registerUser();
        mvc.perform(post("/api/trade/orders").header("Authorization", "Bearer " + tk)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"activityId\":7,\"quantity\":1,\"requestId\":\"rcv-bad-"
                                + System.nanoTime() + "\",\"receiverName\":\"李四\",\"receiverPhone\":\"12345\",\"receiverAddress\":\"某地址\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/trade/orders").header("Authorization", "Bearer " + tk)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"activityId\":7,\"quantity\":1,\"requestId\":\"rcv-part-"
                                + System.nanoTime() + "\",\"receiverName\":\"李四\"}"))
                .andExpect(status().isBadRequest());
        // 不传收货信息仍可下单（兼容既有调用），回显为空
        JsonNode order = createOrder(tk, 7, "");
        assertEquals("LOCKED", order.path("status").asText());
        assertTrue(order.path("receiverName").isMissingNode() || order.path("receiverName").isNull());
    }
    @Test void corsWhitelistAndErrorResponsesDoNotLeak() throws Exception {
        mvc.perform(options("/api/products")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
        mvc.perform(options("/api/products")
                        .header("Origin", "https://evil.example.com")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
        MvcResult bad = mvc.perform(post("/api/trade/trial").header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{bad-json"))
                .andExpect(status().isBadRequest()).andReturn();
        String body = bad.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertFalse(body.contains("Exception") || body.contains("SQL") || body.contains("at com.ltx"));
        mvc.perform(get("/api/products/abc")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/no-such-endpoint").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("接口不存在"));
    }
}
