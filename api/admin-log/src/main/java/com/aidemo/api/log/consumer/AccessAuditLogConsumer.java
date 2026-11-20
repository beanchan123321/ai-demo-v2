//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S6213：受限标识符 record 改名（语义不变）
//@AI-GEN:2026-10-24 [MOD] by [GLM] CHB
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB - access_uri 改用 ACCESS_URI_MAX=500（列宽 varchar(500)，原误用 URI_MAX=255 截短合法 URI）；saveBatch 返回 0 行按"整批重复消息"幂等成功处理
package com.aidemo.api.log.consumer;

import com.aidemo.common.exception.BusinessException;
import com.aidemo.api.log.entity.AccessAuditLog;
import com.aidemo.api.log.entity.AccessAuditMessage;
import com.aidemo.api.log.service.AccessAuditLogService;
import com.aidemo.api.log.service.DeadLetterLogService;
import com.aidemo.api.log.support.TruncateUtil;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.client.consumer.DefaultMQPushConsumer;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.apache.rocketmq.spring.core.RocketMQPushConsumerLifecycleListener;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 越权日志 RocketMQ 消费者
 * 监听 access-audit-log 主题（网关全量访问日志），批量消费并单事务多行插入
 */
@Slf4j
@Component
@RequiredArgsConstructor
@RocketMQMessageListener(
        topic = LogTopics.ACCESS_AUDIT_LOG_TOPIC,
        consumerGroup = LogTopics.ACCESS_AUDIT_LOG_GROUP,
        // starter 2.3.2 无 rocketmq.consumer.max-reconsume-times 配置项，必须在注解显式声明，否则走默认 16 次
        maxReconsumeTimes = 3
)
public class AccessAuditLogConsumer implements RocketMQListener<String>, RocketMQPushConsumerLifecycleListener {

    /** 每批拉取的消息数：与单事务多行插入配合，降低逐条 insert 的开销 */
    private static final int CONSUME_BATCH_SIZE = 50;

    @Override
    public void prepareStart(DefaultMQPushConsumer consumer) {
        consumer.setConsumeMessageBatchMaxSize(CONSUME_BATCH_SIZE);
    }

    private final AccessAuditLogService accessAuditLogService;
    private final DeadLetterLogService deadLetterLogService;
    private final ObjectMapper objectMapper;

    @Override
    public void onMessage(String raw) {
        List<String> messages = splitMessages(raw);
        List<AccessAuditLog> records = new ArrayList<>(messages.size());
        // 批内 messageId 去重：同批重复消息直接跳过（跨批重复由 message_id 唯一键 + ON DUPLICATE KEY UPDATE 兜底）
        Set<String> seenMessageIds = new HashSet<>();
        //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S135：单条解析/去重/映射提取为 buildRecord（消除循环内多 continue）
        for (String message : messages) {
            AccessAuditLog logRecord = buildRecord(message, seenMessageIds);
            if (logRecord != null) {
                records.add(logRecord);
            }
        }


        try {
            int affected = accessAuditLogService.saveBatch(records);
            if (affected == 0) {
                // ON DUPLICATE KEY UPDATE id=id 把唯一键冲突吞成 0 行受影响：整批都是重复消息
                // （MQ 重投/重试场景），按幂等成功处理，绝不当失败重投（重投会永远重复）
                log.info("越权日志整批为重复消息(共 {} 条, message_id 唯一键冲突)，按幂等成功处理，不重投", records.size());
            }
        } catch (Exception e) {
            log.error("批量保存越权日志失败, 共 {} 条, 触发整批重试: {}", records.size(), e.getMessage(), e);
            // 抛出异常触发 RocketMQ 重试机制（注解声明最多 3 次），重试耗尽后自动进入死信队列 %DLQ%access-audit-log-group
            throw new BusinessException("越权日志处理失败: " + e.getMessage(), e);
        }
    }

    /**
     * 单条消息解析 + 批内去重 + 实体映射；poison/重复返回 null（内部记日志/死信，不中断整批）。
     * //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S135：自 onMessage 循环体提取，语义不变。
     */
    private AccessAuditLog buildRecord(String message, Set<String> seenMessageIds) {
        AccessAuditMessage msg;
        try {
            msg = objectMapper.readValue(message, AccessAuditMessage.class);
        } catch (JsonProcessingException e) {
            // poison message：JSON 非法/字段类型不匹配是确定性错误，重试永远失败，
            // 跳过该条避免阻塞整批，消息体落死信表供人工排查
            log.error("越权日志消息反序列化失败(poison message)，已跳过: message={}", message, e);
            deadLetterLogService.recordDeadLetter(LogTopics.ACCESS_AUDIT_LOG_TOPIC, LogTopics.ACCESS_AUDIT_LOG_GROUP,
                    message, "JSON反序列化失败: " + e.getOriginalMessage());
            return null;
        }

        AccessAuditLog logRecord = new AccessAuditLog();
        // messageId 唯一键 + INSERT ON DUPLICATE KEY UPDATE 实现消费幂等（消息重投/重试时不重复落库）
        String messageId = TruncateUtil.truncate(msg.getMessageId(), TruncateUtil.MESSAGE_ID_MAX);
        if (messageId != null && !seenMessageIds.add(messageId)) {
            log.info("越权日志消息批内重复(messageId={})，跳过: {}", messageId, message);
            return null;
        }
        logRecord.setMessageId(messageId);
        logRecord.setUserId(msg.getUserId());
        logRecord.setUsername(TruncateUtil.truncate(msg.getUsername(), TruncateUtil.USERNAME_MAX));
        logRecord.setAccessUri(TruncateUtil.truncate(msg.getAccessUri(), TruncateUtil.ACCESS_URI_MAX)); //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 原误用 URI_MAX(255) 截短 varchar(500) 列的合法值
        logRecord.setHttpMethod(TruncateUtil.truncate(msg.getHttpMethod(), TruncateUtil.HTTP_METHOD_MAX));
        logRecord.setRequiredPerm(TruncateUtil.truncate(msg.getRequiredPerm(), TruncateUtil.REQUIRED_PERM_MAX));
        logRecord.setIp(TruncateUtil.truncate(msg.getIp(), TruncateUtil.IP_MAX));
        logRecord.setUserAgent(TruncateUtil.truncate(msg.getUserAgent(), TruncateUtil.USER_AGENT_MAX));
        logRecord.setStatusCode(msg.getStatusCode());
        logRecord.setExecutionTime(msg.getExecutionTime());
        logRecord.setSuccess(msg.getSuccess());
        logRecord.setLogType(TruncateUtil.truncate(
                msg.getLogType() == null ? "ACCESS" : msg.getLogType(), 32));
        logRecord.setServiceName(TruncateUtil.truncate(msg.getServiceName(), TruncateUtil.SERVICE_NAME_MAX));
        logRecord.setRequestId(TruncateUtil.truncate(msg.getRequestId(), TruncateUtil.REQUEST_ID_MAX));
        logRecord.setQueryString(TruncateUtil.truncate(msg.getQueryString(), TruncateUtil.QUERY_STRING_MAX));
        logRecord.setErrorMessage(TruncateUtil.truncate(msg.getErrorMessage(), TruncateUtil.ERROR_MESSAGE_MAX));
        return logRecord;
    }

    /** 单对象 / 数组双格式分流：数组逐元素，单对象包装为单元素批 */
    private List<String> splitMessages(String raw) {
        String payload = raw == null ? "" : raw.trim();
        //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S1199/S3599/S108：去除冗余嵌套块与 TypeReference 双大括号初始化
        if (payload.startsWith("[")) {
            try {
                return objectMapper.readValue(payload, new TypeReference<List<String>>() {});
            } catch (JsonProcessingException e) {
                log.error("日志批量消息解析失败(poison message)，整批落死信: payload={{}}", payload, e);
                deadLetterLogService.recordDeadLetter(LogTopics.ACCESS_AUDIT_LOG_TOPIC, LogTopics.ACCESS_AUDIT_LOG_GROUP,
                        payload, "批量JSON解析失败: " + e.getOriginalMessage());
                return List.of();
            }
        }
        return payload.isEmpty() ? List.of() : List.of(payload);
    }

}
