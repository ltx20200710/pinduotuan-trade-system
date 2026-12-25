package com.ltx.trade.common;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
/**
 * 支付渠道回调签名：HMAC-SHA256，签名串为
 * paymentNo.orderNo.amount.status.timestamp.channelTxnNo（amount 单位分，timestamp 为秒级 epoch）。
 * 渠道侧与服务端共用同一规范串；验签使用常量时间比较，避免时序侧信道。
 */
public final class PaySignature {
    private PaySignature() {}
    public static String canonical(String paymentNo, String orderNo, long amount, String status,
                                   long timestamp, String channelTxnNo) {
        return paymentNo + "." + orderNo + "." + amount + "." + status + "." + timestamp + "."
                + (channelTxnNo == null ? "" : channelTxnNo);
    }
    public static String sign(String secret, String paymentNo, String orderNo, long amount, String status,
                              long timestamp, String channelTxnNo) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] raw = mac.doFinal(canonical(paymentNo, orderNo, amount, status, timestamp, channelTxnNo)
                    .getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(raw);
        } catch (Exception e) { throw new IllegalStateException("支付回调签名计算失败", e); }
    }
    public static boolean verify(String secret, String paymentNo, String orderNo, long amount, String status,
                                 long timestamp, String channelTxnNo, String signature) {
        if (signature == null || signature.isBlank()) return false;
        String expected = sign(secret, paymentNo, orderNo, amount, status, timestamp, channelTxnNo);
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                signature.trim().toLowerCase().getBytes(StandardCharsets.UTF_8));
    }
}
