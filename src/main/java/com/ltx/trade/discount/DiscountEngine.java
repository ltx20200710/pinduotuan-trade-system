package com.ltx.trade.discount;
import com.ltx.trade.common.BizException;
import com.ltx.trade.domain.Models.*;
import org.springframework.stereotype.Component;
import java.util.List;
import java.util.Map;
/**
 * 优惠规则引擎：责任链管顺序（人群过滤 -> 优惠计算 -> 价格校验），策略管金额。
 * 新增优惠类型只需新增 DiscountStrategy 并注册，不改主流程。
 */
@Component
public class DiscountEngine {
    public record TrialResult(long originalAmount, long discountAmount, long payAmount, String appliedRule, List<String> trace) {}
    static final class Context {
        final User user; final Product product; final Activity activity; final int quantity;
        long originalAmount; long discountAmount; long payAmount; String appliedRule = "NONE";
        final java.util.List<String> trace = new java.util.ArrayList<>();
        Context(User u, Product p, Activity a, int q) { user = u; product = p; activity = a; quantity = q; }
    }
    interface DiscountStrategy { long discount(Context ctx); String name(); }
    interface RuleNode { void handle(Context ctx); String name(); }

    private final Map<String, DiscountStrategy> strategies = Map.of(
        "GROUP_PRICE", new DiscountStrategy() {
            public long discount(Context c) { return Math.max(0, c.originalAmount - c.activity.groupPrice() * c.quantity); }
            public String name() { return "拼团价"; } },
        "PERCENT_OFF", new DiscountStrategy() {
            public long discount(Context c) {
                long groupAmount = c.activity.groupPrice() * c.quantity;
                long extra = groupAmount * c.activity.discountValue() / 100;
                return Math.max(0, c.originalAmount - groupAmount) + extra; }
            public String name() { return "拼团价再打折"; } },
        "FIXED_OFF", new DiscountStrategy() {
            public long discount(Context c) {
                long groupAmount = c.activity.groupPrice() * c.quantity;
                return Math.max(0, c.originalAmount - groupAmount) + c.activity.discountValue() * c.quantity; }
            public String name() { return "拼团价再直减"; } },
        "NONE", new DiscountStrategy() {
            public long discount(Context c) { return 0; }
            public String name() { return "无优惠"; } }
    );
    private final List<RuleNode> chain = List.of(
        new RuleNode() { // 节点1 人群过滤
            public String name() { return "人群过滤"; }
            public void handle(Context c) {
                String need = c.activity.crowdTag();
                if (!"ALL".equals(need) && !need.equals(c.user.crowdTag()) && !"ALL".equals(c.user.crowdTag())) {
                    throw BizException.forbidden("该活动仅限" + crowdName(need) + "参与");
                }
                c.trace.add("参与资格确认：本活动面向" + crowdName(need) + "，您符合参与条件");
            } },
        new RuleNode() { // 节点2 优惠计算（策略）
            public String name() { return "优惠计算"; }
            public void handle(Context c) {
                c.originalAmount = c.product.originalPrice() * c.quantity;
                DiscountStrategy s = strategies.getOrDefault(c.activity.discountType(), strategies.get("NONE"));
                c.discountAmount = s.discount(c);
                c.appliedRule = c.activity.discountType() + "(" + s.name() + ")";
                c.payAmount = c.originalAmount - c.discountAmount;
                c.trace.add("优惠计算：" + s.name() + "，原价 " + yuan(c.originalAmount) + "，共优惠 " + yuan(c.discountAmount));
            } },
        new RuleNode() { // 节点3 价格校验
            public String name() { return "价格校验"; }
            public void handle(Context c) {
                if (c.payAmount <= 0) throw BizException.badRequest("价格校验拦截：应付金额必须大于0，当前" + c.payAmount + "分");
                if (c.discountAmount < 0 || c.discountAmount >= c.originalAmount)
                    throw BizException.badRequest("价格校验拦截：优惠金额异常");
                long floor = c.activity.groupPrice() * c.quantity / 2;
                if (c.payAmount < floor) throw BizException.badRequest("价格校验拦截：应付低于拼团价50%下限，疑似配置错误");
                c.trace.add("价格核对无误，应付 " + yuan(c.payAmount));
            } }
    );
    static String crowdName(String tag) { return switch (tag == null ? "ALL" : tag) { case "NEW_USER" -> "新人用户"; case "VIP" -> "VIP 会员"; default -> "全部用户"; }; }
    static String yuan(long cents) { return String.format("¥%.2f", cents / 100.0); }
    public TrialResult trial(User user, Product product, Activity activity, int quantity) {
        if (quantity <= 0 || quantity > 10) throw BizException.badRequest("数量必须在1-10之间");
        Context ctx = new Context(user, product, activity, quantity);
        for (RuleNode node : chain) node.handle(ctx);
        return new TrialResult(ctx.originalAmount, ctx.discountAmount, ctx.payAmount, ctx.appliedRule, List.copyOf(ctx.trace));
    }
}
