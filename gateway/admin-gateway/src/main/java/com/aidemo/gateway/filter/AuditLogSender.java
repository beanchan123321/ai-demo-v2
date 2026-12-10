//@AI-GEN:2026-11-29 [MOD] by [GLM] CHB ADV-152 Sonar 存量修复（CRITICAL S134 停机清刷嵌套抽取、
// MAJOR S109/S2211、MINOR S1213/S2221；行为保持重构）
package com.aidemo.gateway.filter;

import com.aidemo.common.util.SensitiveTextMasker;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * access-audit-log 审计消息发送器（访问日志与鉴权失败审计共用）。
 * broker 流控/不可用导致 asyncSend 失败时，消息体（含原 messageId，消费端幂等）
 * 进入有界内存队列由后台线程定期重发；队列满则丢弃并计入丢弃数，按分钟汇总告警。
 * 限流触发时段短暂，内存缓冲足以覆盖；进程崩溃时缓冲丢失属于接受范围内（详见交付说明）。
 */
@Slf4j
@Component
public class AuditLogSender {

    private static final String TOPIC = "access-audit-log";
    /** 缓冲上限：按峰值审计流量（约 100/s）× 重试窗口（分钟级）估算，超限即丢弃 */
    private static final int BUFFER_CAPACITY = 10_000;
    private static final long RETRY_INTERVAL_SECONDS = 5;
    /** 单轮重发条数上限：避免重试风暴进一步压垮 broker */
    private static final int MAX_DRAIN_PER_ROUND = 500;
    /** 单条消息最大重试次数：超过即丢弃计数（毒消息不得永久占据有界缓冲，挤掉新事件） */
    private static final int MAX_RETRY_PER_MESSAGE = 5;
    /** 丢弃告警节流窗口（毫秒）：避免缓冲满时刷屏 */
    private static final long DROP_WARN_INTERVAL_MS = 60_000L;
    /** 停机单条同步发送超时（毫秒） */
    private static final int SHUTDOWN_SYNC_SEND_TIMEOUT_MS = 3000;
    /** 停机清刷总时长上限（毫秒）：避免串行 3s 超时 × N 条挂死停机 */
    private static final long SHUTDOWN_FLUSH_DEADLINE_MS = 15_000L;

    /** 重试条目：携带已尝试次数 */
    private record RetryEntry(String messageJson, int attempts) {
    }

    private final RocketMQTemplate rocketMQTemplate;
    private final ArrayBlockingQueue<RetryEntry> buffer = new ArrayBlockingQueue<>(BUFFER_CAPACITY);
    private final AtomicLong droppedCount = new AtomicLong();
    private final AtomicLong bufferedCount = new AtomicLong();
    private final AtomicLong lastDropWarnAt = new AtomicLong();
    private final ScheduledExecutorService retryExecutor;
    private final AtomicBoolean stopped = new AtomicBoolean(false);

    public AuditLogSender(@org.springframework.lang.Nullable RocketMQTemplate rocketMQTemplate) {
        this.rocketMQTemplate = rocketMQTemplate;
        this.retryExecutor = Executors.newSingleThreadScheduledExecutor((Runnable r) -> {
            Thread t = new Thread(r, "audit-log-retry");
            t.setDaemon(true);
            return t;
        });
        this.retryExecutor.scheduleWithFixedDelay(this::drainBuffer,
                RETRY_INTERVAL_SECONDS, RETRY_INTERVAL_SECONDS, TimeUnit.SECONDS);
    }

    /**
     * 异步发送审计消息；messageId 已在 payload 内，重发不换 ID（消费端幂等去重）
     */
    public void send(String messageJson, String scene, String brief) {
        String maskedJson = maskAuditPayload(messageJson);
        if (rocketMQTemplate == null) {
            log.warn("RocketMQTemplate unavailable, skip audit log [{}]: {}", scene, brief);
            return;
        }
        doSend(new RetryEntry(maskedJson, 0), scene, brief);
    }

    static String maskAuditPayload(String raw) {
        if (raw == null || raw.isBlank()) {
            return raw;
        }
        String masked = SensitiveTextMasker.maskPhone(raw);
        masked = SensitiveTextMasker.maskResidentIdCards(masked);
        return SensitiveTextMasker.maskApiKeys(masked);
    }

    private void doSend(RetryEntry entry, String scene, String brief) {
        try {
            rocketMQTemplate.asyncSend(TOPIC,
                    MessageBuilder.withPayload(entry.messageJson()).build(),
                    new org.apache.rocketmq.client.producer.SendCallback() {
                        @Override
                        public void onSuccess(org.apache.rocketmq.client.producer.SendResult result) {
                            log.debug("审计日志发送成功 [{}]: msgId={}", scene, result.getMsgId());
                        }

                        @Override
                        public void onException(Throwable error) {
                            offerBuffer(entry, scene, brief, error);
                        }
                    });
        } catch (Exception e) {
            offerBuffer(entry, scene, brief, e);
        }
    }

    private void offerBuffer(RetryEntry entry, String scene, String brief, Throwable cause) {
        if (entry.attempts() >= MAX_RETRY_PER_MESSAGE) {
            // 毒消息封顶丢弃：不再重新入队，避免永久占据有界缓冲挤掉新事件
            long dropped = droppedCount.incrementAndGet();
            warnDropThrottled("审计日志重试超限丢弃: droppedTotal={}, scene={}, attempts={}, error={}",
                    new Object[]{dropped, scene, entry.attempts(), cause.getMessage()});
            return;
        }
        bufferedCount.incrementAndGet();
        if (buffer.offer(new RetryEntry(entry.messageJson(), entry.attempts() + 1))) {
            log.warn("审计日志发送失败已入重试队列 [{}] {}, attempts={}, queueSize={}, error={}",
                    scene, brief, entry.attempts() + 1, buffer.size(), cause.getMessage());
        } else {
            long dropped = droppedCount.incrementAndGet();
            // 丢弃告警按 60s 节流，避免缓冲满时刷屏
            warnDropThrottled("审计日志缓冲已满开始丢弃: droppedTotal={}, scene={}, sample={}",
                    new Object[]{dropped, scene, brief});
        }
    }

    /** 丢弃告警按 DROP_WARN_INTERVAL_MS 节流：同一窗口内仅记录第一条 */
    private void warnDropThrottled(String pattern, Object[] args) {
        long now = System.currentTimeMillis();
        long last = lastDropWarnAt.get();
        if (now - last > DROP_WARN_INTERVAL_MS && lastDropWarnAt.compareAndSet(last, now)) {
            log.error(pattern, args);
        }
    }

    /**
     * 重试一轮：从队列取一批重新发送；发送仍失败的消息会在回调里重新入队（带计数，超限丢弃）。
     * 调度线程的任何未捕获异常都会永久终止本轮及后续 drain（ScheduledExecutorService 静默取消），
     * 因此整体包 try/catch
     */
    private void drainBuffer() {
        try {
            if (stopped.get() || buffer.isEmpty()) {
                return;
            }
            List<RetryEntry> batch = new ArrayList<>();
            buffer.drainTo(batch, MAX_DRAIN_PER_ROUND);
            for (RetryEntry entry : batch) {
                doSend(entry, "retry", "queued");
            }
        } catch (RuntimeException e) {
            log.error("审计重试轮次异常（已隔离，调度继续）: {}", e.getMessage(), e);
        }
    }

    /** 停机单条同步发送：失败仅告警并放弃该条 */
    private void syncSendOnShutdown(RetryEntry entry) {
        try {
            rocketMQTemplate.syncSend(TOPIC, MessageBuilder.withPayload(entry.messageJson()).build(),
                    SHUTDOWN_SYNC_SEND_TIMEOUT_MS);
        } catch (Exception e) {
            log.error("停机审计日志清刷失败(消息放弃): error={}", e.getMessage());
        }
    }

    /** 停机时尽力再重试一轮，缓冲未清空部分只能放弃（进程生命周期内已尽力） */
    @PreDestroy
    public void flushOnShutdown() {
        stopped.set(true);
        retryExecutor.shutdown();
        try {
            if (rocketMQTemplate != null && !buffer.isEmpty()) {
                List<RetryEntry> batch = new ArrayList<>();
                buffer.drainTo(batch);
                flushBatchOnShutdown(batch);
            }
        } catch (Exception e) {
            log.warn("停机审计日志清刷异常: {}", e.getMessage());
        }
        long dropped = droppedCount.get();
        if (dropped > 0) {
            log.warn("AuditLogSender 停机统计: lifetimeDropped={}", dropped);
        }
    }

    /**
     * 停机清刷一批：总时长超 SHUTDOWN_FLUSH_DEADLINE_MS 即中止，剩余条数按未发送条目计算
     * （与原实现 batch.size() - batch.indexOf(entry) 口径一致）。
     */
    private void flushBatchOnShutdown(List<RetryEntry> batch) {
        long deadline = System.currentTimeMillis() + SHUTDOWN_FLUSH_DEADLINE_MS;
        for (RetryEntry entry : batch) {
            if (System.currentTimeMillis() > deadline) {
                log.error("停机审计清刷超时中止，剩余 {} 条放弃", batch.size() - batch.indexOf(entry));
                break;
            }
            syncSendOnShutdown(entry);
        }
    }
}
