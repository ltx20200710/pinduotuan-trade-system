package com.ltx.trade.web;

import com.ltx.trade.common.BizException;
import com.ltx.trade.discount.DiscountEngine;
import com.ltx.trade.domain.Models.Order;
import com.ltx.trade.domain.Models.PaymentOrder;
import com.ltx.trade.ratelimit.RateLimit;
import com.ltx.trade.repo.TradeRepository;
import com.ltx.trade.service.OrderService;
import com.ltx.trade.service.PaymentService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 交易接口：试算、锁单、支付、取消、退款与我的订单查询。 */
@RestController
public class TradeController {
    private final OrderService orders;
    private final PaymentService payments;
    private final TradeRepository repo;

    public TradeController(OrderService orders, PaymentService payments, TradeRepository repo) {
        this.orders = orders;
        this.payments = payments;
        this.repo = repo;
    }

    public record TrialReq(long activityId, int quantity) {}
    public record CreateReq(long activityId, int quantity, String requestId,
                            String receiverName, String receiverPhone, String receiverAddress) {}
    public record PayReq(Boolean success, String channel) {}
    public record CreatePaymentReq(String channel) {}
    public record ConfirmPaymentReq(Boolean success) {}

    @PostMapping("/api/trade/trial")
    @RateLimit(key = "trial")
    public Api.Response<DiscountEngine.TrialResult> trial(@RequestBody TrialReq r, HttpServletRequest req) {
        return Api.ok(orders.trial(WebSupport.userId(req), r.activityId(), r.quantity()));
    }

    @PostMapping("/api/trade/orders")
    @RateLimit(key = "create-order")
    public Api.Response<Order> create(@RequestBody CreateReq r, HttpServletRequest req) {
        OrderService.Receiver receiver = OrderService.Receiver.of(
                r.receiverName(), r.receiverPhone(), r.receiverAddress());
        return Api.ok(orders.createOrder(WebSupport.userId(req), r.activityId(), r.quantity(), r.requestId(), receiver));
    }

    /** 收银台支付（兼容既有前端契约）：服务端建支付单并生成渠道签名回调验签落账。 */
    @PostMapping({"/api/trade/orders/{orderNo}/pay", "/api/orders/{orderNo}/pay"})
    public Api.Response<Order> pay(@PathVariable String orderNo, @RequestBody PayReq r, HttpServletRequest req) {
        if (r.success() == null) throw BizException.badRequest("缺少支付结果 success");
        Order o = orders.resolve(orderNo);
        return Api.ok(payments.confirmPayment(WebSupport.userId(req), o.orderNo(), r.success(), r.channel()));
    }

    /** 两步支付第一步：为订单创建支付单。 */
    @PostMapping("/api/trade/orders/{orderNo}/payments")
    public Api.Response<PaymentOrder> createPayment(@PathVariable String orderNo,
                                                    @RequestBody(required = false) CreatePaymentReq r,
                                                    HttpServletRequest req) {
        Order o = orders.resolve(orderNo);
        return Api.ok(payments.createPayment(WebSupport.userId(req), o.orderNo(), r == null ? null : r.channel()));
    }

    /** 两步支付第二步：确认支付单结果并验签落账。 */
    @PostMapping("/api/trade/payments/{paymentNo}/confirm")
    public Api.Response<Order> confirmPayment(@PathVariable String paymentNo,
                                              @RequestBody ConfirmPaymentReq r, HttpServletRequest req) {
        if (r.success() == null) throw BizException.badRequest("缺少支付结果 success");
        return Api.ok(payments.confirmPaymentByNo(WebSupport.userId(req), paymentNo, r.success()));
    }

    @PostMapping({"/api/trade/orders/{id}/cancel", "/api/orders/{id}/cancel"})
    public Api.Response<Order> cancel(@PathVariable String id, HttpServletRequest req) {
        Order o = orders.resolve(id);
        return Api.ok(orders.cancelOrder(WebSupport.userId(req), o.orderNo()));
    }

    @PostMapping({"/api/trade/orders/{id}/refund", "/api/orders/{id}/refund"})
    public Api.Response<Order> refund(@PathVariable String id, HttpServletRequest req) {
        Order o = orders.resolve(id);
        if (o.userId() != WebSupport.userId(req)) throw BizException.forbidden("无权操作他人订单");
        return Api.ok(orders.refund(o.orderNo()));
    }

    @GetMapping("/api/trade/orders/mine")
    public Api.Response<?> mine(@RequestParam(required = false) Integer page,
                                @RequestParam(required = false) Integer size,
                                HttpServletRequest req) {
        WebSupport.Paging pg = WebSupport.paging(page, size);
        if (!pg.requested()) return Api.ok(orders.myOrders(WebSupport.userId(req)));
        var result = orders.myOrders(WebSupport.userId(req), pg.page(), pg.size());
        return Api.ok(Api.page(result.list(), result.total(), result.page(), result.size()));
    }

    @GetMapping({"/api/trade/orders/{orderNo}", "/api/orders/{orderNo}"})
    public Api.Response<Map<String, Object>> detail(@PathVariable String orderNo, HttpServletRequest req) {
        Order o = orders.resolve(orderNo);
        boolean admin = "ADMIN".equals(req.getAttribute("role"));
        if (o.userId() != WebSupport.userId(req) && !admin) throw BizException.forbidden("无权查看他人订单");
        return Api.ok(Map.of("order", o, "events", repo.listEvents(o.orderNo())));
    }
}
