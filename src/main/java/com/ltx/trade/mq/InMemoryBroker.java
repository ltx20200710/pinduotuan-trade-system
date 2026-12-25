package com.ltx.trade.mq;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
/**
 * local profile 消息通道：进程内同步投递，消费异常向上抛出以触发重试/死信；
 * publish 返回 true 表示生产者确认成功。语义对齐 RabbitMQ confirm + manual ack，
 * prod profile 使用 RabbitBroker 接入真实 RabbitMQ。
 */
@Component
@Profile("!prod & !middleware")
public class InMemoryBroker implements MessageBroker {
    private static final Logger log = LoggerFactory.getLogger(InMemoryBroker.class);
    private final List<Consumer<Envelope>> consumers = new CopyOnWriteArrayList<>();
    public boolean publish(Envelope e) {
        log.info("消息投递 topic={} messageId={}", e.topic(), e.messageId());
        for (Consumer<Envelope> c : consumers) c.accept(e);
        return true;
    }
    public void subscribe(Consumer<Envelope> consumer) { consumers.add(consumer); }
    public String mode() { return "local-broker"; }
}
