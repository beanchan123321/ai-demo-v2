//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN
//@AI-GEN:2026-11-09 [NEW] by [GLM] CHB 重放功能
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB - 死信防丢失/防重三整改：①recordOrThrow（DLQ 消费者落库失败抛出触发 RECONSUME_LATER）；②messageId/body 摘要确定性去重键 + Redis SETNX（log_dead_letter 无业务唯一列，重复 DLQ 投递/审计链失败重试不再刷重复行）；③message_body 改按 UTF-8 字节截断（text 列上限 65535 字节，原 60000 字符全 CJK 可达 18 万字节插入失败即丢死信）
package com.aidemo.api.log.service.impl;

import com.aidemo.api.log.consumer.LogTopics;
import com.aidemo.api.log.entity.LogDeadLetter;
import com.aidemo.api.log.mapper.LogDeadLetterMapper;
import com.aidemo.api.log.service.DeadLetterLogService;
import com.aidemo.api.log.support.TruncateUtil;
import com.aidemo.api.log.vo.DeadLetterReplayRequest;
import com.aidemo.api.log.vo.DeadLetterReplayResult;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.IdUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.client.producer.SendResult;
import org.apache.rocketmq.client.producer.SendStatus;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import com.aidemo.common.util.TimeZones;

/**
 * 日志死信 Service 实现
 * 死信已代表"重试耗尽/不可恢复"，落库属审计动作：
 * <ul>
 *   <li>{@link #record}：best-effort，失败吞掉仅打 error 日志（poison 等确定性失败路径）；</li>
 *   <li>{@link #recordOrThrow}：失败抛出（DLQ 消费者路径，落库失败交 MQ 重试，不得静默 ACK）。</li>
 * </ul>
 * 两者共用 Redis SETNX 去重：同一条死信（同 messageId 或同消息体摘要）反复到达只落一条，
 * Redis 异常时按"宁可重复不可丢失"放行落库（去重是防刷，不是防丢）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DeadLetterLogServiceImpl implements DeadLetterLogService {

    /** log_dead_letter.topic / consumer_group 列宽 */
    private static final int TOPIC_MAX = 100;
    /**
     * log_dead_letter.message_body 为 text 列（上限 65535 字节而非字符）：
     * 按 UTF-8 字节截断到 60000 字节，中文等 3 字节字符也不会超列
     * （//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 原按 60000 字符截断，全 CJK 时可达 18 万字节插入失败）
     */
    private static final int MESSAGE_BODY_MAX_BYTES = 60_000;
    /** 单次重放默认/最大条数（分批重投，防一次压垮消费端） */
    private static final int REPLAY_DEFAULT_LIMIT = 500;
    private static final int REPLAY_MAX_LIMIT = 1000;
    /** replay_result 列宽（与 DDL 对齐） */
    private static final int REPLAY_RESULT_MAX = 200;

    /** 死信去重键 TTL：覆盖 MQ 重投窗口与运维重放周期，过期自动释放（防 Redis 键无限累积） */
    static final Duration DEDUP_KEY_TTL = Duration.ofDays(7);

    /**
     * 消费组 → 原业务主题 白名单映射。
     * 重放目标只允许映射到已知日志主题，杜绝把死信内容投到任意主题（依据 代码开发安全规范 COD-GEN-02 输入最小信任）
     */
    private static final Map<String, String> GROUP_TO_TOPIC = Map.of(
            LogTopics.USER_OPERATION_LOG_GROUP, LogTopics.USER_OPERATION_LOG_TOPIC,
            LogTopics.OPERATION_EXCEPTION_LOG_GROUP, LogTopics.OPERATION_EXCEPTION_LOG_TOPIC,
            LogTopics.ACCESS_AUDIT_LOG_GROUP, LogTopics.ACCESS_AUDIT_LOG_TOPIC
    );

    private final LogDeadLetterMapper logDeadLetterMapper;
    private final RocketMQTemplate rocketMQTemplate;
    private final StringRedisTemplate stringRedisTemplate;

    @Override
    public void recordDeadLetter(String topic, String consumerGroup, String messageBody, String failReason) {
        recordDeadLetter(topic, consumerGroup, messageBody, failReason, null);
    }

    @Override
    public void recordDeadLetter(String topic, String consumerGroup, String messageBody, String failReason, String messageId) {
        try {
            doRecord(topic, consumerGroup, messageBody, failReason, messageId);
        } catch (Exception e) {
            log.error("死信记录落库失败（人工排查）: topic={}, consumerGroup={}, message={}, error={}",
                    topic, consumerGroup, messageBody, e.getMessage(), e);
        }
    }

    @Override
    public void recordOrThrow(String topic, String consumerGroup, String messageBody, String failReason, String messageId) {
        doRecord(topic, consumerGroup, messageBody, failReason, messageId);
    }

    /**
     * 落库公共实现（异常向上抛，由调用方决定吞还是抛）。
     * 去重：优先 messageId，缺失时按 topic|group|body 的 SHA-256 摘要生成确定性 key
     * ——log_dead_letter 无业务唯一列（仅雪花主键），重复 DLQ 投递/整批重试只能靠本键在
     * Redis SETNX 层防重（//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB，替代裸插）。
     */
    private void doRecord(String topic, String consumerGroup, String messageBody, String failReason, String messageId) {
        String truncatedTopic = TruncateUtil.truncate(topic, TOPIC_MAX);
        String truncatedGroup = TruncateUtil.truncate(consumerGroup, TOPIC_MAX);
        String truncatedBody = TruncateUtil.truncateUtf8Bytes(messageBody, MESSAGE_BODY_MAX_BYTES);
        String truncatedReason = TruncateUtil.truncate(failReason, TruncateUtil.FAIL_REASON_MAX);

        if (!tryMarkDedupKey(truncatedTopic, truncatedGroup, truncatedBody, messageId)) {
            return; // 重复死信：已落库过，幂等跳过
        }

        LogDeadLetter deadLetter = new LogDeadLetter();
        deadLetter.setId(IdUtil.nextId());
        deadLetter.setTopic(truncatedTopic);
        deadLetter.setConsumerGroup(truncatedGroup);
        deadLetter.setMessageBody(truncatedBody);
        deadLetter.setFailReason(truncatedReason);
        deadLetter.setCreateTime(LocalDateTime.now(TimeZones.CN));
        logDeadLetterMapper.insert(deadLetter);
    }

    /**
     * Redis SETNX 抢去重键：true=首次（应落库），false=重复（跳过）。
     * Redis 异常 fail-open 放行落库并 WARN：去重键是防重手段，绝不能因它丢死信。
     */
    private boolean tryMarkDedupKey(String topic, String consumerGroup, String messageBody, String messageId) {
        String dedupKey;
        if (messageId != null && !messageId.isBlank()) {
            dedupKey = "mid:" + messageId.trim();
        } else {
            dedupKey = "sha256:" + sha256Hex(topic + "|" + consumerGroup + "|" + messageBody);
        }
        String key = "admin-log:dlq:dedup:" + consumerGroup + ":" + dedupKey;
        try {
            Boolean first = stringRedisTemplate.opsForValue().setIfAbsent(key, "1", DEDUP_KEY_TTL);
            if (Boolean.FALSE.equals(first)) {
                log.info("重复死信按去重键跳过落库: key={}", key);
                return false;
            }
            return true;
        } catch (Exception e) {
            log.warn("死信去重键写入失败（fail-open 放行落库）: key={}, error={}", key, e.getMessage());
            return true;
        }
    }

    private static String sha256Hex(String data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(64);
            for (byte b : hashBytes) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            // JVM 自带 SHA-256 必然存在，理论不可达
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }

    /**
     * //@AI-GEN:2026-11-09 [NEW] by [GLM] CHB 死信重放：读待重放死信，按消费组白名单映射回原主题逐条同步重投，
     * 成功即标记 replay_time（无事务包 MQ 发送，发送成功后单独回写，符合"事务内禁止 MQ 同步发送"规范）
     */
    @Override
    public DeadLetterReplayResult replayPending(DeadLetterReplayRequest request) {
        DeadLetterReplayRequest req = request == null ? new DeadLetterReplayRequest() : request;
        if (req.getConsumerGroup() != null && !GROUP_TO_TOPIC.containsKey(req.getConsumerGroup())) {
            throw new BusinessException(400, "未知的日志消费组: " + req.getConsumerGroup());
        }
        int limit = clampLimit(req.getLimit());

        List<LogDeadLetter> pending = logDeadLetterMapper.selectPending(
                req.getConsumerGroup(), req.getStartTime(), limit);

        DeadLetterReplayResult result = new DeadLetterReplayResult();
        for (LogDeadLetter deadLetter : pending) {
            String targetTopic = GROUP_TO_TOPIC.get(deadLetter.getConsumerGroup());
            if (targetTopic == null) {
                // 历史脏数据可能落过未知消费组，跳过不投递
                result.setSkipped(result.getSkipped() + 1);
                continue;
            }
            try {
                // 与 DlqAlertSender 相同的 String payload 发送路径，消费端 RocketMQListener<String> 原样接收
                SendResult sendResult = rocketMQTemplate.syncSend(targetTopic,
                        MessageBuilder.withPayload(deadLetter.getMessageBody()).build());
                if (sendResult != null && sendResult.getSendStatus() == SendStatus.SEND_OK) {
                    logDeadLetterMapper.markReplayed(deadLetter.getId(),
                            TruncateUtil.truncate("OK msgId=" + sendResult.getMsgId(), REPLAY_RESULT_MAX),
                            LocalDateTime.now(TimeZones.CN));
                    result.setReplayed(result.getReplayed() + 1);
                } else {
                    recordReplayFailure(result, deadLetter.getId(),
                            "非OK状态: " + (sendResult == null ? "null" : sendResult.getSendStatus()));
                }
            } catch (Exception e) {
                recordReplayFailure(result, deadLetter.getId(), e.getMessage());
                log.error("死信重放发送失败: id={}, topic={}, error={}", deadLetter.getId(), targetTopic, e.getMessage(), e);
            }
        }
        log.info("死信重放完成: 拉取={}, 成功={}, 跳过={}, 失败={}",
                pending.size(), result.getReplayed(), result.getSkipped(), result.getFailed());
        return result;
    }

    private void recordReplayFailure(DeadLetterReplayResult result, Long id, String reason) {
        result.setFailed(result.getFailed() + 1);
        if (result.getFirstFailReason() == null) {
            result.setFirstFailReason("id=" + id + ": " + reason);
        }
    }

    private int clampLimit(Integer limit) {
        if (limit == null || limit <= 0) {
            return REPLAY_DEFAULT_LIMIT;
        }
        return Math.min(limit, REPLAY_MAX_LIMIT);
    }
}
