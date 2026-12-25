package com.ltx.trade.web;

import com.ltx.trade.service.PaymentService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 支付渠道回调入口：无登录态，靠 HMAC-SHA256 验签 + ±5 分钟时间戳窗口 + 金额核对鉴权。 */
@RestController
public class PayCallbackController {
    private final PaymentService payments;

    public PayCallbackController(PaymentService payments) { this.payments = payments; }

    @PostMapping("/api/pay/callback")
    public Api.Response<PaymentService.CallbackResult> callback(@RequestBody PaymentService.Callback cb) {
        return Api.ok(payments.handleCallback(cb));
    }
}
