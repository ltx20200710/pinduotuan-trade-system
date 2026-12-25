package com.ltx.trade;
import com.ltx.trade.common.BizException;
import com.ltx.trade.common.PaySignature;
import com.ltx.trade.domain.Models.*;
import com.ltx.trade.repo.TradeRepository;
import com.ltx.trade.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import java.time.Instant;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
/** 支付单 + 渠道回调验签链路：正常落账、伪造/篡改/过期拒绝、重复回调幂等、关单后补偿。 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:paytest;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "trade.message.dispatch-enabled=false", "trade.ratelimit.threshold=10000",
        "trade.pay.callback-secret=test-pay-callback-secret-at-least-32-chars"})
@AutoConfigureMockMvc
class PaymentCallbackTest {
    private static final String SECRET = "test-pay-callback-secret-at-least-32-chars";
    @Autowired MockMvc mvc;
    @Autowired OrderService orders;
    @Autowired PaymentService payments;
    @Autowired CatalogService catalog;
    @Autowired TradeRepository repo;
    @Autowired PlatformTransactionManager tm;

    private long newUser() { return repo.insertUser("pay" + System.nanoTime(), "x", "支付用户", "USER", "ALL"); }
    private Activity newActivity(int stock) {
        Product p = catalog.createProduct("支付测试商品" + System.nanoTime(), "d", "", "数码", 10000, 0, "ON_SALE");
        return catalog.createActivity(p.id(), "支付测试团", 8000, 5, "GROUP_PRICE", 0, "ALL", "OPEN", stock, null, null);
    }
    private Order lockedOrder(long uid, Activity a) {
        return orders.createOrder(uid, a.id(), 1, "req-pay-" + uid + "-" + System.nanoTime());
    }
    private String callbackJson(PaymentOrder p, long amount, String status, long ts, String signature) {
        return "{\"paymentNo\":\"" + p.paymentNo() + "\",\"orderNo\":\"" + p.orderNo() + "\",\"amount\":" + amount
                + ",\"status\":\"" + status + "\",\"channelTxnNo\":\"TXN-TEST-1\",\"timestamp\":" + ts
                + ",\"signature\":\"" + signature + "\"}";
    }
    private String signedJson(PaymentOrder p, long amount, String status, long ts) {
        return callbackJson(p, amount, status, ts,
                PaySignature.sign(SECRET, p.paymentNo(), p.orderNo(), amount, status, ts, "TXN-TEST-1"));
    }

    @Test void normalCallbackSettlesOrderAndPayment() throws Exception {
        long uid = newUser(); Activity a = newActivity(3);
        Order o = lockedOrder(uid, a);
        PaymentOrder p = payments.createPayment(uid, o.orderNo(), "WECHAT");
        assertEquals(o.payAmount(), p.amount());
        assertEquals("CREATED", p.status());
        long ts = Instant.now().getEpochSecond();
        mvc.perform(post("/api/pay/callback").contentType(MediaType.APPLICATION_JSON)
                        .content(signedJson(p, p.amount(), "SUCCESS", ts)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.data.orderStatus").value("PAID"));
        assertEquals("PAID", orders.detail(o.orderNo()).status());
        assertEquals("PAID", repo.findPaymentByNo(p.paymentNo()).orElseThrow().status());
        assertEquals(1, catalog.stock(a.id()).soldStock());
        assertEquals(2, catalog.stock(a.id()).availableStock());
    }
    @Test void forgedSignatureRejected() throws Exception {
        long uid = newUser(); Activity a = newActivity(3);
        Order o = lockedOrder(uid, a);
        PaymentOrder p = payments.createPayment(uid, o.orderNo(), "ALIPAY");
        long ts = Instant.now().getEpochSecond();
        // 用错误密钥签名（伪造回调）
        String forged = PaySignature.sign("attacker-guessed-secret-000000000000", p.paymentNo(), p.orderNo(),
                p.amount(), "SUCCESS", ts, "TXN-TEST-1");
        mvc.perform(post("/api/pay/callback").contentType(MediaType.APPLICATION_JSON)
                        .content(callbackJson(p, p.amount(), "SUCCESS", ts, forged)))
                .andExpect(status().isUnauthorized());
        assertEquals("LOCKED", orders.detail(o.orderNo()).status(), "伪造回调不得改变订单状态");
        assertEquals("CREATED", repo.findPaymentByNo(p.paymentNo()).orElseThrow().status());
        assertEquals(0, catalog.stock(a.id()).soldStock());
    }
    @Test void amountTamperedRejected() throws Exception {
        long uid = newUser(); Activity a = newActivity(3);
        Order o = lockedOrder(uid, a);
        PaymentOrder p = payments.createPayment(uid, o.orderNo(), "WECHAT");
        long ts = Instant.now().getEpochSecond();
        // 篡改金额但沿用原签名 -> 验签失败
        String origSig = PaySignature.sign(SECRET, p.paymentNo(), p.orderNo(), p.amount(), "SUCCESS", ts, "TXN-TEST-1");
        mvc.perform(post("/api/pay/callback").contentType(MediaType.APPLICATION_JSON)
                        .content(callbackJson(p, 1, "SUCCESS", ts, origSig)))
                .andExpect(status().isUnauthorized());
        // 金额与支付单不一致（即便签名本身合法）-> 金额核对拒绝
        mvc.perform(post("/api/pay/callback").contentType(MediaType.APPLICATION_JSON)
                        .content(signedJson(p, p.amount() - 100, "SUCCESS", ts)))
                .andExpect(status().isBadRequest());
        assertEquals("LOCKED", orders.detail(o.orderNo()).status());
        assertEquals("CREATED", repo.findPaymentByNo(p.paymentNo()).orElseThrow().status());
    }
    @Test void expiredTimestampRejected() throws Exception {
        long uid = newUser(); Activity a = newActivity(3);
        Order o = lockedOrder(uid, a);
        PaymentOrder p = payments.createPayment(uid, o.orderNo(), "BANK_CARD");
        long expired = Instant.now().getEpochSecond() - 3600; // 超出 ±5 分钟窗口（重放旧回调）
        mvc.perform(post("/api/pay/callback").contentType(MediaType.APPLICATION_JSON)
                        .content(signedJson(p, p.amount(), "SUCCESS", expired)))
                .andExpect(status().isBadRequest());
        assertEquals("LOCKED", orders.detail(o.orderNo()).status());
        assertEquals("CREATED", repo.findPaymentByNo(p.paymentNo()).orElseThrow().status());
    }
    @Test void duplicateCallbackIdempotent() throws Exception {
        long uid = newUser(); Activity a = newActivity(3);
        Order o = lockedOrder(uid, a);
        PaymentOrder p = payments.createPayment(uid, o.orderNo(), "WECHAT");
        String body = signedJson(p, p.amount(), "SUCCESS", Instant.now().getEpochSecond());
        for (int i = 0; i < 2; i++) {
            mvc.perform(post("/api/pay/callback").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.orderStatus").value("PAID"));
        }
        assertEquals(1, catalog.stock(a.id()).soldStock(), "重复回调只落账一次");
        long paidEvents = repo.listEvents(o.orderNo()).stream()
                .filter(e -> e.eventType().equals("ORDER_PAID")).count();
        assertEquals(1, paidEvents);
    }
    @Test void lateCallbackAfterCancelCompensates() throws Exception {
        long uid = newUser(); Activity a = newActivity(3);
        Order o = lockedOrder(uid, a);
        PaymentOrder p = payments.createPayment(uid, o.orderNo(), "WECHAT");
        orders.cancelOrder(uid, o.orderNo());
        mvc.perform(post("/api/pay/callback").contentType(MediaType.APPLICATION_JSON)
                        .content(signedJson(p, p.amount(), "SUCCESS", Instant.now().getEpochSecond())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("COMPENSATED"))
                .andExpect(jsonPath("$.data.orderStatus").value("COMPENSATED"));
        assertEquals("COMPENSATED", repo.findPaymentByNo(p.paymentNo()).orElseThrow().status());
        assertEquals(3, catalog.stock(a.id()).availableStock(), "补偿不复活订单、不再扣库存");
    }
    @Test void cashierConfirmCreatesPaymentOrderAndIsIdempotent() {
        long uid = newUser(); Activity a = newActivity(3);
        Order o = lockedOrder(uid, a);
        Order paid = payments.confirmPayment(uid, o.orderNo(), true, "ALIPAY");
        assertEquals("PAID", paid.status());
        var list = repo.listPaymentsByOrder(o.orderNo());
        assertEquals(1, list.size());
        assertEquals("PAID", list.get(0).status());
        assertEquals("ALIPAY", list.get(0).channel());
        // 已支付重复确认：不新建支付单
        assertEquals("PAID", payments.confirmPayment(uid, o.orderNo(), true, "ALIPAY").status());
        assertEquals(1, repo.listPaymentsByOrder(o.orderNo()).size());
        // 退款后支付单同步 REFUNDED
        orders.refund(o.orderNo());
        assertEquals("REFUNDED", repo.listPaymentsByOrder(o.orderNo()).get(0).status());
        // 他人支付单不可确认
        long other = newUser(); Order o2 = lockedOrder(other, a);
        PaymentOrder p2 = payments.createPayment(other, o2.orderNo(), "WECHAT");
        BizException e = assertThrows(BizException.class, () -> payments.confirmPaymentByNo(uid, p2.paymentNo(), true));
        assertEquals(403, e.getCode());
    }
    @Test void duplicatePaymentOrderCompensated() throws Exception {
        long uid = newUser(); Activity a = newActivity(3);
        Order o = lockedOrder(uid, a);
        PaymentOrder p1 = payments.createPayment(uid, o.orderNo(), "WECHAT");
        PaymentOrder p2 = payments.createPayment(uid, o.orderNo(), "ALIPAY");
        long ts = Instant.now().getEpochSecond();
        // 第一张支付单正常落账
        mvc.perform(post("/api/pay/callback").contentType(MediaType.APPLICATION_JSON)
                        .content(signedJson(p1, p1.amount(), "SUCCESS", ts)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.data.orderStatus").value("PAID"));
        // 第二张支付单迟到支付成功 -> 自动标记 COMPENSATED 触发退款补偿，不双记 PAID
        mvc.perform(post("/api/pay/callback").contentType(MediaType.APPLICATION_JSON)
                        .content(signedJson(p2, p2.amount(), "SUCCESS", ts)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("COMPENSATED"))
                .andExpect(jsonPath("$.data.orderStatus").value("PAID"));
        assertEquals("PAID", repo.findPaymentByNo(p1.paymentNo()).orElseThrow().status());
        assertEquals("COMPENSATED", repo.findPaymentByNo(p2.paymentNo()).orElseThrow().status());
        assertEquals(1, catalog.stock(a.id()).soldStock(), "重复支付单不得重复扣库存");
        assertTrue(repo.listEvents(o.orderNo()).stream()
                .anyMatch(e -> e.eventType().equals("DUPLICATE_PAY_COMPENSATION")));
    }
    @Test void payCallbackSecretFailFastInProd() {
        var prod = new MockEnvironment(); prod.setActiveProfiles("prod");
        assertThrows(IllegalStateException.class, () -> new PaymentService(repo, orders, tm, "", prod));
        assertThrows(IllegalStateException.class, () -> new PaymentService(repo, orders, tm,
                "local-dev-only-pay-callback-secret-do-not-use-in-production", prod));
        assertThrows(IllegalStateException.class, () -> new PaymentService(repo, orders, tm, "too-short", prod));
        var local = new MockEnvironment(); local.setActiveProfiles("local");
        assertNotNull(new PaymentService(repo, orders, tm, "", local), "local 允许开发密钥并告警");
        assertNotNull(new PaymentService(repo, orders, tm, "x".repeat(40), prod));
    }
}
