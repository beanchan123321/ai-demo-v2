// 2026-12-03：源头单写收口——统一写入 user_operation_log（含审计标签与快照），由数仓 CDC + DWD 派生等保审计表
package com.aidemo.api.log.consumer;

import com.aidemo.api.log.entity.OperationLogMessage;
import com.aidemo.api.log.entity.UserOperationLog;
import com.aidemo.api.log.service.DeadLetterLogService;
import com.aidemo.api.log.service.UserOperationLogService;
import com.aidemo.api.log.support.TruncateUtil;
import com.aidemo.common.exception.BusinessException;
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
 * 用户操作日志 RocketMQ 消费者
 * 监听 user-operation-log 主题，批量消费并单事务多行插入 user_operation_log。
 * <p>自 2026-12-03 起，审计事件统一在 user_operation_log 中通过 is_audit/risk_level/resource_type 等字段打标；
 * 等保审计表由 SeaTunnel CDC -> Doris ODS -> dwd_admin_audit_log 清洗派生。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
@RocketMQMessageListener(
        topic = LogTopics.USER_OPERATION_LOG_TOPIC,
        consumerGroup = LogTopics.USER_OPERATION_LOG_GROUP,
        maxReconsumeTimes = 3
)
public class UserOperationLogConsumer implements RocketMQListener<String>, RocketMQPushConsumerLifecycleListener {

    private static final int CONSUME_BATCH_SIZE = 50;

    /** 兼容旧版生产端未显式传 isAudit 时的兜底安全关键模块 */
    private static final Set<String> LEGACY_SECURITY_MODULES = Set.of(
            "用户管理", "角色管理", "角色组管理", "权限管理", "菜单管理", "部门管理", "组织管理", "系统配置", "认证"
    );

    private static final Set<String> READ_ONLY_OPERATION_PREFIXES = Set.of("get", "list", "query", "分页查询", "查询", "获取");

    private final UserOperationLogService userOperationLogService;
    private final DeadLetterLogService deadLetterLogService;
    private final ObjectMapper objectMapper;

    @Override
    public void prepareStart(DefaultMQPushConsumer consumer) {
        consumer.setConsumeMessageBatchMaxSize(CONSUME_BATCH_SIZE);
    }

    private List<String> splitMessages(String raw) {
        String payload = raw == null ? "" : raw.trim();
        if (payload.startsWith("[")) {
            try {
                return objectMapper.readValue(payload, new TypeReference<List<String>>() {});
            } catch (JsonProcessingException e) {
                log.error("操作日志批量消息解析失败(poison message)，整批落死信: payload={}", payload, e);
                deadLetterLogService.recordDeadLetter(LogTopics.USER_OPERATION_LOG_TOPIC, LogTopics.USER_OPERATION_LOG_GROUP,
                        payload, "批量JSON解析失败: " + e.getOriginalMessage());
                return List.of();
            }
        }
        return payload.isEmpty() ? List.of() : List.of(payload);
    }

    @Override
    public void onMessage(String raw) {
        List<String> messages = splitMessages(raw);
        List<UserOperationLog> records = new ArrayList<>(messages.size());
        Set<String> seenMessageIds = new HashSet<>();
        for (String message : messages) {
            UserOperationLog logEntity = buildRecord(message, seenMessageIds);
            if (logEntity != null) {
                records.add(logEntity);
            }
        }

        if (!records.isEmpty()) {
            try {
                int affected = userOperationLogService.saveBatch(records);
                if (affected == 0) {
                    log.info("操作日志整批为重复消息(共 {} 条, message_id 唯一键冲突)，按幂等成功处理，不重投", records.size());
                }
            } catch (Exception e) {
                log.error("批量保存操作日志失败, 共 {} 条, 触发整批重试: {}", records.size(), e.getMessage(), e);
                throw new BusinessException("操作日志处理失败: " + e.getMessage(), e);
            }
        } else {
            log.warn("操作日志批无有效记录，跳过批量插入: messages={}", messages.size());
        }
    }

    private UserOperationLog buildRecord(String message, Set<String> seenMessageIds) {
        OperationLogMessage msg;
        try {
            msg = objectMapper.readValue(message, OperationLogMessage.class);
        } catch (JsonProcessingException e) {
            log.error("操作日志消息反序列化失败(poison message)，已跳过: message={}", message, e);
            deadLetterLogService.recordDeadLetter(LogTopics.USER_OPERATION_LOG_TOPIC, LogTopics.USER_OPERATION_LOG_GROUP,
                    message, "JSON反序列化失败: " + e.getOriginalMessage());
            return null;
        }

        String messageId = TruncateUtil.truncate(msg.getMessageId(), TruncateUtil.MESSAGE_ID_MAX);
        if (messageId != null && !seenMessageIds.add(messageId)) {
            log.info("操作日志消息批内重复(messageId={})，跳过: {}", messageId, message);
            return null;
        }

        UserOperationLog logRecord = new UserOperationLog();
        logRecord.setMessageId(messageId);
        logRecord.setModule(TruncateUtil.truncate(msg.getModule(), TruncateUtil.MODULE_MAX));
        logRecord.setOperation(TruncateUtil.truncate(msg.getOperation(), TruncateUtil.OPERATION_MAX));
        logRecord.setDescription(TruncateUtil.truncate(msg.getDescription(), TruncateUtil.DESCRIPTION_MAX));
        logRecord.setHttpMethod(TruncateUtil.truncate(msg.getHttpMethod(), TruncateUtil.HTTP_METHOD_MAX));
        logRecord.setRequestUri(TruncateUtil.truncate(msg.getRequestUri(), TruncateUtil.URI_MAX));
        logRecord.setRequestParams(TruncateUtil.truncate(msg.getRequestParams(), TruncateUtil.REQUEST_PARAMS_MAX));
        logRecord.setExecutionTime(msg.getExecutionTime());
        logRecord.setStatus(msg.getStatus());
        logRecord.setErrorMsg(TruncateUtil.truncate(msg.getErrorMsg(), TruncateUtil.ERROR_MSG_MAX));
        logRecord.setOperatorId(msg.getOperatorId());
        logRecord.setOperatorName(TruncateUtil.truncate(msg.getOperatorName(), TruncateUtil.USERNAME_MAX));
        logRecord.setIp(TruncateUtil.truncate(msg.getIp(), TruncateUtil.IP_MAX));
        logRecord.setRequestId(TruncateUtil.truncate(msg.getRequestId(), TruncateUtil.REQUEST_ID_MAX));

        Integer isAudit = msg.getIsAudit() != null
                ? (msg.getIsAudit() == 1 ? 1 : 0)
                : (shouldAuditLegacy(msg) ? 1 : 0);
        logRecord.setIsAudit(isAudit);
        String riskLevel = msg.getRiskLevel() != null && !msg.getRiskLevel().isBlank()
                ? TruncateUtil.truncate(msg.getRiskLevel().toUpperCase(), TruncateUtil.RISK_LEVEL_MAX)
                : (isAudit == 1 ? "MEDIUM" : "LOW");
        logRecord.setRiskLevel(riskLevel);
        logRecord.setResourceType(TruncateUtil.truncate(msg.getResourceType(), TruncateUtil.RESOURCE_TYPE_MAX));
        logRecord.setResourceId(TruncateUtil.truncate(msg.getResourceId(), TruncateUtil.RESOURCE_ID_MAX));
        logRecord.setBeforeValue(TruncateUtil.truncate(msg.getBeforeValue(), TruncateUtil.SNAPSHOT_MAX));
        logRecord.setAfterValue(TruncateUtil.truncate(msg.getAfterValue(), TruncateUtil.SNAPSHOT_MAX));
        String traceId = msg.getTraceId() != null && !msg.getTraceId().isBlank()
                ? msg.getTraceId() : msg.getRequestId();
        logRecord.setTraceId(TruncateUtil.truncate(traceId, TruncateUtil.TRACE_ID_MAX));
        return logRecord;
    }

    private static boolean shouldAuditLegacy(OperationLogMessage msg) {
        if (msg.getModule() == null || !LEGACY_SECURITY_MODULES.contains(msg.getModule())) {
            return false;
        }
        String op = msg.getOperation() == null ? "" : msg.getOperation().toLowerCase();
        if (op.equals("page") || op.equals("export") || op.equals("导出")) {
            return true;
        }
        return READ_ONLY_OPERATION_PREFIXES.stream().noneMatch(op::startsWith);
    }
}
