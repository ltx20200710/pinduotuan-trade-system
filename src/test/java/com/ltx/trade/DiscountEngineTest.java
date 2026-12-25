package com.ltx.trade;
import com.ltx.trade.common.BizException;
import com.ltx.trade.discount.DiscountEngine;
import com.ltx.trade.domain.Models.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class DiscountEngineTest {
    private final DiscountEngine engine = new DiscountEngine();
    private User user(String crowd) { return new User(1, "u", "x", "u", "USER", crowd, "ACTIVE", 0); }
    private Product product(long price) { return new Product(1, "p", "", "", "数码", price, 0, "ON_SALE"); }
    private Activity activity(String type, long value, String crowd) {
        return new Activity(1, 1, "a", 45900, 3, 0, type, value, crowd, "OPEN", null, null);
    }
    @Test void percentOffStrategy() {
        var r = engine.trial(user("NEW_USER"), product(59900), activity("PERCENT_OFF", 10, "NEW_USER"), 1);
        assertEquals(59900, r.originalAmount());
        assertEquals(59900 - 45900 + 4590, r.discountAmount());
        assertEquals(41310, r.payAmount());
        assertEquals(3, r.trace().size());
    }
    @Test void fixedOffStrategy() {
        var a = new Activity(2, 1, "a", 32900, 2, 0, "FIXED_OFF", 2000, "ALL", "OPEN", null, null);
        var r = engine.trial(user("NORMAL"), product(39900), a, 2);
        assertEquals(79800, r.originalAmount());
        assertEquals(61800, r.payAmount());
    }
    @Test void groupPriceStrategy() {
        var r = engine.trial(user("NORMAL"), product(59900), activity("GROUP_PRICE", 0, "ALL"), 1);
        assertEquals(45900, r.payAmount());
    }
    @Test void crowdFilterRejects() {
        BizException e = assertThrows(BizException.class,
                () -> engine.trial(user("NORMAL"), product(59900), activity("PERCENT_OFF", 10, "VIP"), 1));
        assertEquals(403, e.getCode());
    }
    @Test void priceCheckRejectsExcessiveDiscount() {
        // 直减金额过大 -> 应付低于拼团价50%下限，价格校验节点拦截
        var a = new Activity(3, 1, "a", 45900, 3, 0, "FIXED_OFF", 40000, "ALL", "OPEN", null, null);
        BizException e = assertThrows(BizException.class,
                () -> engine.trial(user("NORMAL"), product(59900), a, 1));
        assertEquals(400, e.getCode());
        assertTrue(e.getMessage().contains("价格校验"));
    }
    @Test void quantityValidation() {
        assertThrows(BizException.class, () -> engine.trial(user("NORMAL"), product(100), activity("NONE", 0, "ALL"), 0));
    }
}
