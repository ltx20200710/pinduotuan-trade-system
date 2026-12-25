package com.ltx.trade.service;
import com.ltx.trade.domain.Models.LocalMessage;
import com.ltx.trade.mq.MessageBroker;
import com.ltx.trade.mq.OrderMessageConsumer;
import com.ltx.trade.repo.TradeRepository;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
/**
 * 本地消息表（outbox）投递器：
 * 业务事务内同库落消息 -> 投递器轮询发送 -> 生产者确认成功标 SENT；
 * 消费失败按退避重试，超上限进死信表；定时补偿扫描重发悬挂消息。
 */
@Service
public class MessageService {
    private static final Logger log = LoggerFactory.getLogger(MessageService.class);
    private final TradeRepository repo;
    private final MessageBroker broker;
    private final OrderMessageConsumer consumer;
    private final int maxRetry;
    private final boolean dispatchEnabled;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.ltx.trade.lock.DistributedLock distributedLock;
    public MessageService(TradeRepository repo, MessageBroker broker, OrderMessageConsumer consumer,
                          @Value("${trade.message.max-retry:3}") int maxRetry,
                          @Value("${trade.message.dispatch-enabled:true}") boolean dispatchEnabled) {
        this.repo = repo; this.broker = broker; this.consumer = consumer;
        this.maxRetry = maxRetry; this.dispatchEnabled = dispatchEnabled;
    }
    @PostConstruct
    public void subscribe() { broker.subscribe(consumer::onMessage); }
    private static final ObjectMapper JSON = new ObjectMapper();
    /** 结构化 payload 入队：统一 Jackson 序列化，避免手工拼接 JSON。 */
    public String enqueue(String topic, String bizKey, Map<String, ?> payload) {
        try { return enqueue(topic, bizKey, JSON.writeValueAsString(payload)); }
        catch (JsonProcessingException e) { throw new IllegalStateException("消息序列化失败", e); }
    }
    public String enqueue(String topic, String bizKey, String payload) {
        String messageId = UUID.randomUUID().toString().replace("-", "");
        repo.insertMessage(messageId, topic, bizKey, payload);
        return messageId;
    }
    /** 投递一轮到期消息，返回成功数。补偿任务与手动触发共用此方法。 */
    public int dispatchDue() {
        List<LocalMessage> due = repo.findDispatchable(LocalDateTime.now(), 50);
        int ok = 0;
        for (LocalMessage m : due) if (dispatchOne(m)) ok++;
        return ok;
    }
    public boolean dispatchOne(LocalMessage m) {
        try {
            boolean confirmed = broker.publish(new MessageBroker.Envelope(m.messageId(), m.topic(), m.payload()));
            if (!confirmed) throw new IllegalStateException("生产者确认失败");
            repo.markMessageSent(m.messageId());
            return true;
        } catch (Exception e) {
            int retry = m.retryCount() + 1;
            if (retry > maxRetry) {
                repo.markMessageFailed(m.messageId(), retry, null, true);
                repo.insertDeadLetter(m.messageId(), m.topic(), m.payload(), String.valueOf(e.getMessage()));
                log.warn("event=dead_letter messageId={} topic={} bizKey={} retry={} result=DEAD", m.messageId(), m.topic(), m.bizKey(), retry);
            } else {
                long backoffSec = (long) Math.pow(2, retry); // 指数退避 2/4/8s
                repo.markMessageFailed(m.messageId(), retry, LocalDateTime.now().plusSeconds(backoffSec), false);
                log.warn("event=message_dispatch_failed messageId={} topic={} retry={} backoffSeconds={} result=FAILED", m.messageId(), m.topic(), retry, backoffSec);
            }
            return false;
        }
    }
    /** 定时补偿：重发 PENDING/FAILED 悬挂消息（分布式锁防多实例并发重复扫描）。 */
    @Scheduled(fixedDelay = 5000)
    public void compensationScan() {
        if (!dispatchEnabled) return;
        Runnable task = () -> {
            int n = dispatchDue();
            if (n > 0) log.info("补偿扫描投递成功 {} 条", n);
        };
        if (distributedLock != null) distributedLock.runIfAcquired("outbox-scan", 4_500, task);
        else task.run();
    }
    public void replayDead(String messageId) {
        repo.resetMessageForReplay(messageId);
        repo.findMessage(messageId).ifPresent(this::dispatchOne);
    }
}
