package com.ltx.trade.mq;
import java.util.function.Consumer;
/** 消息通道抽象：local profile 为进程内投递，prod profile 为 RabbitMQ；两者语义一致（生产者确认+消费幂等）。 */
public interface MessageBroker {
    record Envelope(String messageId, String topic, String payload) {}
    /** @return 生产者确认（publisher confirm）是否成功 */
    boolean publish(Envelope envelope);
    void subscribe(Consumer<Envelope> consumer);
    String mode();
}
