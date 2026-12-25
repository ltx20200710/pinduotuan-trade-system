package com.ltx.trade.mq;
import com.rabbitmq.client.Channel;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import java.nio.charset.StandardCharsets;
/** prod profile：RabbitMQ 手动 ACK 消费，失败 nack 进死信队列。 */
@Component
@Profile({"prod","middleware"})
public class RabbitOrderListener {
    private final OrderMessageConsumer consumer;
    public RabbitOrderListener(OrderMessageConsumer consumer) { this.consumer = consumer; }
    @RabbitListener(queues = RabbitBroker.QUEUE)
    public void onMessage(Message message, Channel channel) throws Exception {
        long tag = message.getMessageProperties().getDeliveryTag();
        try {
            String payload = new String(message.getBody(), StandardCharsets.UTF_8);
            String topic = String.valueOf(message.getMessageProperties().getHeaders().getOrDefault("topic", "ORDER"));
            consumer.onMessage(new MessageBroker.Envelope(message.getMessageProperties().getMessageId(), topic, payload));
            channel.basicAck(tag, false);
        } catch (Exception e) {
            channel.basicNack(tag, false, false); // 不重回队列，经 DLX 进死信
        }
    }
}
