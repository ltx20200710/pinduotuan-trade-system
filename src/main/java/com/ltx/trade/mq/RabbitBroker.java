package com.ltx.trade.mq;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
/** prod profile：真实 RabbitMQ，correlated publisher confirm + 持久化队列 + 死信交换机。 */
@Component
@Profile({"prod","middleware"})
public class RabbitBroker implements MessageBroker {
    public static final String EXCHANGE = "trade.exchange";
    public static final String QUEUE = "trade.order.queue";
    public static final String DLX = "trade.dlx";
    public static final String DLQ = "trade.order.dlq";
    private final RabbitTemplate rabbit;
    public RabbitBroker(RabbitTemplate rabbit, AmqpAdmin admin) {
        this.rabbit = rabbit;
        admin.declareExchange(new DirectExchange(EXCHANGE, true, false));
        admin.declareExchange(new DirectExchange(DLX, true, false));
        admin.declareQueue(QueueBuilder.durable(QUEUE)
                .withArgument("x-dead-letter-exchange", DLX)
                .withArgument("x-dead-letter-routing-key", "dead").build());
        admin.declareQueue(QueueBuilder.durable(DLQ).build());
        admin.declareBinding(BindingBuilder.bind(new Queue(QUEUE)).to(new DirectExchange(EXCHANGE)).with("order"));
        admin.declareBinding(BindingBuilder.bind(new Queue(DLQ)).to(new DirectExchange(DLX)).with("dead"));
    }
    public boolean publish(Envelope e) {
        CorrelationData cd = new CorrelationData(e.messageId());
        Message msg = MessageBuilder.withBody(e.payload().getBytes(java.nio.charset.StandardCharsets.UTF_8))
                .setMessageId(e.messageId()).setHeader("topic", e.topic())
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT).build();
        rabbit.send(EXCHANGE, "order", msg, cd);
        try {
            CorrelationData.Confirm confirm = cd.getFuture().get(5, TimeUnit.SECONDS);
            return confirm != null && confirm.isAck();
        } catch (Exception ex) { return false; }
    }
    public void subscribe(Consumer<Envelope> consumer) {
        // prod 消费由 OrderMessageListener 的 @RabbitListener 承担，此处不重复注册
    }
    public String mode() { return "rabbitmq"; }
}
