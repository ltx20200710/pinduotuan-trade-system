package com.ltx.trade;
import com.ltx.trade.common.BizException;
import com.ltx.trade.domain.Models.*;
import com.ltx.trade.mq.MessageBroker;
import com.ltx.trade.mq.OrderMessageConsumer;
import com.ltx.trade.repo.TradeRepository;
import com.ltx.trade.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:flowtest;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "trade.message.dispatch-enabled=false", "trade.ratelimit.threshold=10000"})
class TradeFlowTest {
    @Autowired OrderService orders;
    @Autowired CatalogService catalog;
    @Autowired AsyncDataLoader loader;
    @Autowired TradeRepository repo;
    @Autowired MessageService messages;
    @Autowired OrderMessageConsumer consumer;
    @Autowired AuthService auth;

    private long newUser(String name) {
        return repo.insertUser(name + System.nanoTime(), "x", name, "USER", "ALL");
    }
    private Activity newActivity(int stock, int target) {
        Product p = catalog.createProduct("测试商品" + System.nanoTime(), "desc", "", "数码", 10000, 0, "ON_SALE");
        return catalog.createActivity(p.id(), "测试团", 8000, target, "GROUP_PRICE", 0, "ALL", "OPEN", stock, null, null);
    }
    private void assertStockEquation(long activityId) {
        Stock s = catalog.stock(activityId);
        assertEquals(s.totalStock(), s.availableStock() + s.lockedStock() + s.soldStock(),
                "可用+锁定+已售=总量");
    }

    @Test void asyncLoadEqualsSerial() {
        var parallel = loader.loadParallel(2, 1);
        var serial = loader.loadSerial(2, 1);
        assertEquals(serial.user().username(), parallel.user().username());
        assertEquals(serial.activity().title(), parallel.activity().title());
        assertEquals(serial.product().name(), parallel.product().name());
        assertEquals(serial.stock().totalStock(), parallel.stock().totalStock());
    }
    @Test void fullFlowTrialLockPayQuery() {
        long uid = newUser("flow");
        Activity a = newActivity(10, 2);
        var trial = orders.trial(uid, a.id(), 1);
        assertEquals(8000, trial.payAmount());
        Order o = orders.createOrder(uid, a.id(), 1, "req-flow-" + uid);
        assertEquals("LOCKED", o.status());
        Order paid = orders.payCallback(o.orderNo(), true, "WECHAT");
        assertEquals("PAID", paid.status());
        Order again = orders.payCallback(o.orderNo(), true, "WECHAT"); // 重复回调幂等
        assertEquals("PAID", again.status());
        assertEquals(1, orders.myOrders(uid).size());
        assertStockEquation(a.id());
        Stock s = catalog.stock(a.id());
        assertEquals(9, s.availableStock()); assertEquals(1, s.soldStock());
    }
    @Test void duplicateSubmitOnlyOneOrder() {
        long uid = newUser("dup");
        Activity a = newActivity(10, 5);
        Order first = orders.createOrder(uid, a.id(), 1, "req-dup-" + uid);
        Order sameRequest = orders.createOrder(uid, a.id(), 1, "req-dup-" + uid);
        Order sameUserNewRequest = orders.createOrder(uid, a.id(), 1, "req-dup2-" + uid);
        assertEquals(first.orderNo(), sameRequest.orderNo());
        assertEquals(first.orderNo(), sameUserNewRequest.orderNo());
        assertEquals(1, orders.myOrders(uid).size());
        assertStockEquation(a.id());
    }
    @Test void concurrentGrabNoOversell() throws Exception {
        Activity a = newActivity(5, 100);
        int threads = 20;
        List<Long> users = new ArrayList<>();
        for (int i = 0; i < threads; i++) users.add(newUser("grab" + i));
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> futures = new ArrayList<>();
        for (long uid : users) {
            futures.add(pool.submit(() -> {
                start.await();
                try { return orders.createOrder(uid, a.id(), 1, "req-grab-" + uid).orderNo(); }
                catch (BizException e) { return "FAIL:" + e.getMessage(); }
            }));
        }
        start.countDown();
        long success = 0;
        for (Future<String> f : futures) if (!f.get(10, TimeUnit.SECONDS).startsWith("FAIL")) success++;
        pool.shutdownNow();
        assertEquals(5, success, "20人抢5库存只能成5单");
        Stock s = catalog.stock(a.id());
        assertEquals(0, s.availableStock()); assertEquals(5, s.lockedStock());
        assertStockEquation(a.id());
    }
    @Test void timeoutCloseReleasesStockAndLatePayCompensates() {
        long uid = newUser("timeout");
        Activity a = newActivity(3, 5);
        Order o = orders.createOrder(uid, a.id(), 1, "req-timeout-" + uid);
        assertEquals(2, catalog.stock(a.id()).availableStock());
        int closed = orders.closeExpiredOrders(LocalDateTime.now().plusDays(1));
        assertTrue(closed >= 1);
        assertEquals("CLOSED_TIMEOUT", orders.detail(o.orderNo()).status());
        assertEquals(3, catalog.stock(a.id()).availableStock());
        assertStockEquation(a.id());
        Order late = orders.payCallback(o.orderNo(), true, "WECHAT"); // 关单后支付到达 -> 补偿
        assertEquals("COMPENSATED", late.status());
        assertTrue(repo.listEvents(o.orderNo()).stream().anyMatch(e -> e.eventType().equals("REFUND_COMPENSATION")));
    }
    @Test void payFailAndRefundReleaseStock() {
        long uid = newUser("payfail");
        Activity a = newActivity(2, 5);
        Order o = orders.createOrder(uid, a.id(), 1, "req-pf-" + uid);
        Order failed = orders.payCallback(o.orderNo(), false, "WECHAT");
        assertEquals("PAY_FAILED", failed.status());
        assertEquals(2, catalog.stock(a.id()).availableStock());

        long uid2 = newUser("refund");
        Order o2 = orders.createOrder(uid2, a.id(), 1, "req-rf-" + uid2);
        orders.payCallback(o2.orderNo(), true, "WECHAT");
        assertEquals(1, catalog.stock(a.id()).soldStock());
        Order refunded = orders.refund(o2.orderNo());
        assertEquals("REFUNDED", refunded.status());
        assertEquals(2, catalog.stock(a.id()).availableStock());
        assertEquals("REFUNDED", orders.refund(o2.orderNo()).status()); // 重复退单幂等
        assertStockEquation(a.id());
    }
    @Test void groupSuccessWhenTargetReached() {
        Activity a = newActivity(10, 2);
        long u1 = newUser("g1"), u2 = newUser("g2");
        orders.createOrder(u1, a.id(), 1, "req-g1-" + u1);
        Order second = orders.createOrder(u2, a.id(), 1, "req-g2-" + u2);
        assertEquals("SUCCESS", second.groupStatus());
    }
    @Test void messageIdempotentConsumeAndDeadLetterAndCompensation() {
        // 重复消费幂等
        String mid = messages.enqueue("ORDER_CREATED", "TEST1", "{\"orderNo\":\"NOPE1\"}");
        var env = new MessageBroker.Envelope(mid, "ORDER_CREATED", "{\"orderNo\":\"NOPE1\"}");
        consumer.onMessage(env);
        consumer.onMessage(env); // 第二次应跳过不抛异常
        // 失败重试 -> 死信
        String failId = messages.enqueue("ORDER_CREATED", "TEST2", "{\"orderNo\":\"NOPE2\",\"forceFail\":true}");
        for (int i = 0; i < 5; i++) {
            var m = repo.findMessage(failId).orElseThrow();
            if ("DEAD".equals(m.status())) break;
            messages.dispatchOne(m);
        }
        assertEquals("DEAD", repo.findMessage(failId).orElseThrow().status());
        assertTrue(repo.listDeadLetters().stream().anyMatch(d -> d.messageId().equals(failId)));
        // 补偿重发：正常消息经 dispatchDue 投递成功标 SENT
        String okId = messages.enqueue("ORDER_PAID", "TEST3", "{\"orderNo\":\"NOPE3\"}");
        messages.dispatchDue();
        assertEquals("SENT", repo.findMessage(okId).orElseThrow().status());
    }
    @Test void authRegisterLoginAndWrongPassword() {
        String name = "auth" + System.nanoTime();
        var reg = auth.register(name, "secret123", "昵称");
        assertNotNull(reg.token());
        assertEquals(name, auth.login(name, "secret123").username());
        assertThrows(BizException.class, () -> auth.login(name, "wrong-pass"));
        assertThrows(BizException.class, () -> auth.register(name, "secret123", "x"));
        // 种子账号
        assertEquals("ADMIN", auth.login("admin", "admin123").role());
        assertEquals("user", auth.login("user", "user123").username());
    }

    @Test void cancelReleasesStockJoinedAndWritesOutbox() {
        long uid = newUser("cancel"), other = newUser("cancel-other");
        Activity a = newActivity(4, 5);
        Order o = orders.createOrder(uid, a.id(), 2, "req-cancel-" + uid);
        assertEquals(2, catalog.stock(a.id()).availableStock());
        assertEquals(2, catalog.activity(a.id()).joinedCount());
        // 他人不可取消
        BizException forbidden = assertThrows(BizException.class, () -> orders.cancelOrder(other, o.orderNo()));
        assertEquals(403, forbidden.getCode());
        Order cancelled = orders.cancelOrder(uid, o.orderNo());
        assertEquals("CANCELLED", cancelled.status());
        assertEquals(4, catalog.stock(a.id()).availableStock());
        assertEquals(0, catalog.stock(a.id()).lockedStock());
        assertEquals(0, catalog.activity(a.id()).joinedCount());
        assertStockEquation(a.id());
        assertTrue(repo.listEvents(o.orderNo()).stream().anyMatch(e -> e.eventType().equals("ORDER_CANCELLED")));
        assertTrue(repo.listMessages().stream().anyMatch(m -> m.topic().equals("ORDER_CANCELLED")
                && m.bizKey().equals(o.orderNo())), "取消应写入 outbox 消息");
        // 重复取消幂等，不重复回补
        assertEquals("CANCELLED", orders.cancelOrder(uid, o.orderNo()).status());
        assertEquals(4, catalog.stock(a.id()).availableStock());
        // 取消后可重新下单（用户标记已清除）
        Order again = orders.createOrder(uid, a.id(), 1, "req-cancel-again-" + uid);
        assertEquals("LOCKED", again.status());
        orders.payCallback(again.orderNo(), true, "WECHAT");
        BizException conflict = assertThrows(BizException.class, () -> orders.cancelOrder(uid, again.orderNo()));
        assertEquals(409, conflict.getCode());
    }
    @Test void seedCatalogIsRichAndConsistent() {
        var seedProducts = repo.listProducts().stream().filter(p -> p.id() <= 12).toList();
        assertEquals(12, seedProducts.size());
        var categories = seedProducts.stream().map(Product::category).collect(java.util.stream.Collectors.toSet());
        assertTrue(categories.containsAll(Set.of("数码", "家居", "服饰", "美妆", "食品", "玩具")), "分类覆盖: " + categories);
        for (Product p : seedProducts) {
            assertTrue(p.imageUrl().startsWith("/images/") && p.imageUrl().endsWith(".webp"), p.name());
            assertTrue(p.salesCount() > 0 && p.originalPrice() > 0, p.name());
        }
        var seedActivities = repo.listActivities().stream().filter(a -> a.id() <= 12).toList();
        assertEquals(12, seedActivities.size());
        for (Activity a : seedActivities) {
            Product p = catalog.product(a.productId());
            assertTrue(a.groupPrice() < p.originalPrice(), a.title());
            assertTrue(a.joinedCount() <= a.targetSize(), a.title());
            assertNotNull(a.endTime(), a.title());
            assertTrue(a.endTime().isAfter(LocalDateTime.now()), "活动未过期: " + a.title());
            assertTrue(a.startTime() == null || a.startTime().isBefore(a.endTime()), a.title());
            assertStockEquation(a.id());
            assertTrue(catalog.stock(a.id()).availableStock() > 0, a.title());
        }
        assertTrue(seedActivities.stream().anyMatch(a -> a.joinedCount() == a.targetSize()), "至少一个已成团活动");
        assertTrue(seedActivities.stream().anyMatch(a -> a.joinedCount() < a.targetSize()), "至少一个拼团中活动");
    }
    @Test void bcryptSeedAndLegacyHashUpgradeOnLogin() {
        for (String name : new String[]{"admin", "user", "vip"}) {
            String hash = repo.findUserByUsername(name).orElseThrow().passwordHash();
            assertTrue(hash.startsWith("$2a$12$"), name + " 应为 BCrypt 哈希");
        }
        // 存量 PBKDF2 哈希（旧种子格式）登录成功后自动升级为 BCrypt
        String legacyName = "legacy" + System.nanoTime();
        repo.insertUser(legacyName,
                "120000:cGluZHVvdHVhbi1zYWx0:T8LnA5nY8XWp9Co92gj2VrHTJCwzgYzlbGl3DyijSss=",
                "存量用户", "USER", "NORMAL");
        assertEquals(legacyName, auth.login(legacyName, "user123").username());
        assertTrue(repo.findUserByUsername(legacyName).orElseThrow().passwordHash().startsWith("$2a$12$"));
        assertEquals(legacyName, auth.login(legacyName, "user123").username());
    }
    @Test void payChannelWhitelistAndLegacyMapping() {
        long uid = newUser("channel");
        Activity a = newActivity(3, 5);
        Order o = orders.createOrder(uid, a.id(), 1, "req-channel-" + uid);
        BizException bad = assertThrows(BizException.class,
                () -> orders.payCallback(o.orderNo(), true, "BITCOIN"));
        assertEquals(400, bad.getCode());
        assertEquals("LOCKED", orders.detail(o.orderNo()).status(), "非法渠道不应改变订单状态");
        Order paid = orders.payCallback(o.orderNo(), true, "MOCK"); // 旧客户端标识映射为微信支付
        assertEquals("PAID", paid.status());
        assertEquals("WECHAT", paid.payChannel());
    }
    @Test void receiverAndExpiredActivityValidation() {
        assertThrows(BizException.class, () -> OrderService.Receiver.of("张三", "12345", "地址"));
        assertThrows(BizException.class, () -> OrderService.Receiver.of("张三", null, null));
        assertEquals("13800138000", OrderService.Receiver.of(" 张三 ", "13800138000", " 地址 ").phone());
        long uid = newUser("expired");
        Product p = catalog.createProduct("过期活动商品" + System.nanoTime(), "d", "", "家居", 10000, 0, "ON_SALE");
        Activity expired = catalog.createActivity(p.id(), "已结束的团", 8000, 2, "GROUP_PRICE", 0, "ALL", "OPEN", 10,
                LocalDateTime.now().minusDays(2), LocalDateTime.now().minusHours(1));
        BizException e = assertThrows(BizException.class, () -> orders.trial(uid, expired.id(), 1));
        assertEquals(409, e.getCode());
        assertThrows(BizException.class, () -> orders.createOrder(uid, expired.id(), 1, "req-expired-" + uid));
    }

    @Test void jwtSecretFailFastInProd() {
        var prod = new org.springframework.mock.env.MockEnvironment();
        prod.setActiveProfiles("prod");
        assertThrows(IllegalStateException.class, () -> new AuthService(repo, new InMemoryTokenRevocationStore(), "", prod));
        assertThrows(IllegalStateException.class,
                () -> new AuthService(repo, new InMemoryTokenRevocationStore(), "local-dev-only-jwt-secret-do-not-use-in-production", prod));
        assertThrows(IllegalStateException.class, () -> new AuthService(repo, new InMemoryTokenRevocationStore(), "too-short", prod));
        var local = new org.springframework.mock.env.MockEnvironment();
        local.setActiveProfiles("local");
        assertNotNull(new AuthService(repo, new InMemoryTokenRevocationStore(), "", local), "local 允许开发密钥并告警");
        assertNotNull(new AuthService(repo, new InMemoryTokenRevocationStore(), "x".repeat(40), prod), "prod 注入足够长密钥可启动");
    }
}
