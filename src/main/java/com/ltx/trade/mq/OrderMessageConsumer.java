package com.ltx.trade.mq;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ltx.trade.repo.TradeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 订单消息消费者：以 messageId 消费记录表唯一键做幂等，
 * 重复投递直接跳过；处理失败回滚消费标记并抛异常，由投递层指数退避重试/进死信。
 * payload JSON 中顶层布尔字段 "forceFail": true 用于故障注入测试重试与死信链路。
 */
@Component
public class OrderMessageConsumer {
    private static final Logger log = LoggerFactory.getLogger(OrderMessageConsumer.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private final TradeRepository repo;

    public OrderMessageConsumer(TradeRepository repo) { this.repo = repo; }

    public void onMessage(MessageBroker.Envelope e) {
        if (!repo.tryMarkConsumed(e.messageId())) {
            log.info("重复消息已幂等跳过 messageId={}", e.messageId());
            return;
        }
        try {
            JsonNode root = parsePayload(e.payload());
            if (root != null && root.path("forceFail").asBoolean(false)) {
                throw new IllegalStateException("下游服务处理异常");
            }
            String orderNo = root != null && root.hasNonNull("orderNo") ? root.get("orderNo").asText() : null;
            if (orderNo != null && !orderNo.isBlank()) {
                repo.insertEvent(orderNo, e.topic(), topicDetail(e.topic()));
            }
            log.info("消息消费成功 topic={} messageId={}", e.topic(), e.messageId());
        } catch (RuntimeException ex) {
            repo.unmarkConsumed(e.messageId()); // 失败回滚消费标记，允许重试真正重处理
            throw ex;
        }
    }

    private JsonNode parsePayload(String payload) {
        if (payload == null || payload.isBlank()) return null;
        try {
            return JSON.readTree(payload);
        } catch (Exception ex) {
            log.warn("消息 payload 非合法 JSON，跳过字段提取 err={}", ex.getMessage());
            return null;
        }
    }

    /** 订单事件文案：面向用户展示，不暴露消息 ID 等内部标识。 */
    private String topicDetail(String topic) {
        return switch (topic) {
            case "ORDER_CREATED" -> "订单创建通知已处理";
            case "ORDER_PAID" -> "支付成功通知已处理";
            case "ORDER_CANCELLED" -> "订单取消通知已处理";
            case "ORDER_REFUNDED" -> "退款通知已处理";
            case "REFUND_COMPENSATION" -> "退款补偿通知已处理";
            case "ORDER_TIMEOUT_CLOSED" -> "订单超时关闭通知已处理";
            case "PAY_FAILED" -> "支付失败通知已处理";
            default -> "订单状态通知已处理";
        };
    }
}
