package com.ltx.trade.mq;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** prod profile：真实 RabbitMQ，correlated publisher confirm + 持久化队列 + 死信交换机。 */
@Component
@Profile({"prod", "middleware"})
public class RabbitBroker implements MessageBroker {
    private static final Logger log = LoggerFactory.getLogger(RabbitBroker.class);
    public static final String EXCHANGE = "trade.exchange";
    public static final String QUEUE = "trade.order.queue";
    public static final String DLX = "trade.dlx";
    public static final String DLQ = "trade.order.dlq";
    private final RabbitTemplate rabbit;

    public RabbitBroker(RabbitTemplate rabbit, AmqpAdmin admin) {
        this.rabbit = rabbit;
        DirectExchange exchange = new DirectExchange(EXCHANGE, true, false);
        DirectExchange dlx = new DirectExchange(DLX, true, false);
        Queue queue = QueueBuilder.durable(QUEUE)
                .withArgument("x-dead-letter-exchange", DLX)
                .withArgument("x-dead-letter-routing-key", "dead").build();
        Queue dlq = QueueBuilder.durable(DLQ).build();
        admin.declareExchange(exchange);
        admin.declareExchange(dlx);
        admin.declareQueue(queue);
        admin.declareQueue(dlq);
        admin.declareBinding(BindingBuilder.bind(queue).to(exchange).with("order"));
        admin.declareBinding(BindingBuilder.bind(dlq).to(dlx).with("dead"));
    }

    public boolean publish(Envelope e) {
        CorrelationData cd = new CorrelationData(e.messageId());
        Message msg = MessageBuilder.withBody(e.payload().getBytes(StandardCharsets.UTF_8))
                .setMessageId(e.messageId()).setHeader("topic", e.topic())
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT).build();
        rabbit.send(EXCHANGE, "order", msg, cd);
        try {
            CorrelationData.Confirm confirm = cd.getFuture().get(5, TimeUnit.SECONDS);
            boolean ack = confirm != null && confirm.isAck();
            if (!ack) {
                log.warn("event=mq_publish_nack messageId={} topic={} reason={}",
                        e.messageId(), e.topic(), confirm == null ? "null_confirm" : confirm.getReason());
            }
            return ack;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.warn("event=mq_publish_interrupted messageId={} topic={}", e.messageId(), e.topic());
            return false;
        } catch (Exception ex) {
            log.warn("event=mq_publish_error messageId={} topic={} err={}",
                    e.messageId(), e.topic(), ex.getMessage());
            return false;
        }
    }

    public void subscribe(Consumer<Envelope> consumer) {
        // prod 消费由 RabbitOrderListener 的 @RabbitListener 承担，此处不重复注册
    }

    public String mode() { return "rabbitmq"; }
}
