package com.ltx.trade.domain;
import java.time.LocalDateTime;
/** 领域模型（与数据库表一一对应，金额单位均为分）。 */
public final class Models {
    private Models() {}
    public record User(long id, String username, String passwordHash, String nickname, String role, String crowdTag,
                       String status, int tokenVersion) {}
    public record Product(long id, String name, String description, String imageUrl, String category,
                          long originalPrice, int salesCount, String status) {}
    public record Activity(long id, long productId, String title, long groupPrice, int targetSize, int joinedCount,
                           String discountType, long discountValue, String crowdTag, String status,
                           LocalDateTime startTime, LocalDateTime endTime) {}
    public record Stock(long activityId, int totalStock, int availableStock, int lockedStock, int soldStock) {}
    public record Order(long id, String orderNo, String requestId, long userId, long activityId, long productId,
                        int quantity, long originalAmount, long discountAmount, long payAmount, String status,
                        String groupStatus, String payChannel, LocalDateTime expireAt, LocalDateTime createdAt,
                        String receiverName, String receiverPhone, String receiverAddress) {}
    public record LocalMessage(long id, String messageId, String topic, String bizKey, String payload,
                               String status, int retryCount, LocalDateTime nextRetryAt, LocalDateTime createdAt) {}
    public record DeadLetter(long id, String messageId, String topic, String payload, String reason, LocalDateTime createdAt) {}
    public record OrderEvent(long id, String orderNo, String eventType, String detail, LocalDateTime createdAt) {}
    /** 支付单：一次收银台支付尝试对应一张支付单，渠道回调按支付单号验签落账。 */
    public record PaymentOrder(long id, String paymentNo, String orderNo, long userId, String channel, long amount,
                               String status, String channelTxnNo, LocalDateTime createdAt, LocalDateTime paidAt) {}
}
