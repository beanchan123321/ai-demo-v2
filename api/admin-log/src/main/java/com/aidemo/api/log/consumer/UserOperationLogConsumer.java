//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S6213：受限标识符 record 改名 logEntity（语义不变）
//@AI-GEN:2026-10-24 [MOD] by [GLM] CHB
//@AI-GEN:2026-11-06 [MOD] by [GLM] CHB - 审计链批量写入：整批一次抢锁建链（配合 AuditLogService.saveBatch），替代逐条抢锁；压测中逐条模式曾断链 405 条
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB - SEC-018/N5：落库补充 requestId 映射（user_operation_log.request_id）
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB - 审计链写失败不再静默丢：该批原始消息体逐条落死信表（按 messageId 去重，可经重放接口重投回原主题，消费端幂等），原实现仅记 error 日志=审计静默丢失；另 saveBatch 返回 0 行按"整批重复消息"幂等成功处理
package com.aidemo.api.log.consumer;

import com.aidemo.common.exception.BusinessException;
import com.aidemo.api.log.entity.AdminAuditLog;
import com.aidemo.api.log.entity.OperationLogMessage;
import com.aidemo.api.log.entity.UserOperationLog;
import com.aidemo.api.log.service.AuditLogService;
import com.aidemo.api.log.service.DeadLetterLogService;
import com.aidemo.api.log.service.UserOperationLogService;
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
 * 用户操作日志 RocketMQ 消费者
 * 监听 user-operation-log 主题，批量消费并单事务多行插入；
 * 安全关键操作（用户/角色/权限等变更与登录登出）同步写入等保审计哈希链
 *
 * 兼容两种消息格式：common OperationLogAspect 发送单个 JSON 对象（带 messageId），
 * 批量发送方发送 JSON 数组。监听 String 由本类自行分流——若沿用 List&lt;String&gt;
 * 泛型，单对象会在框架层反序列化失败（绕过 poison 处理直接重试进死信，
 * 2026-10-24 部署后曾引发死信风暴与告警刷屏）
 */
@Slf4j
@Component
@RequiredArgsConstructor
@RocketMQMessageListener(
        topic = LogTopics.USER_OPERATION_LOG_TOPIC,
        consumerGroup = LogTopics.USER_OPERATION_LOG_GROUP,
        // starter 2.3.2 无 rocketmq.consumer.max-reconsume-times 配置项，必须在注解显式声明，否则走默认 16 次
        maxReconsumeTimes = 3
)
public class UserOperationLogConsumer implements RocketMQListener<String>, RocketMQPushConsumerLifecycleListener {

    /** 每批拉取的消息数：与单事务多行插入配合，降低逐条 insert 的开销 */
    private static final int CONSUME_BATCH_SIZE = 50;

    @Override
    public void prepareStart(DefaultMQPushConsumer consumer) {
        consumer.setConsumeMessageBatchMaxSize(CONSUME_BATCH_SIZE);
    }

    private final UserOperationLogService userOperationLogService;
    private final AuditLogService auditLogService;
    private final DeadLetterLogService deadLetterLogService;
    private final ObjectMapper objectMapper;

    /** 等保关注的安全关键模块：账户与授权相关变更需进防篡改哈希链 */
    private static final Set<String> SECURITY_MODULES = Set.of(
            "用户管理", "角色管理", "角色组管理", "权限管理", "菜单管理", "部门管理"
    );

    /** 单对象 / 数组双格式分流：数组逐元素，单对象包装为单元素批 */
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
        List<OperationLogMessage> auditMsgs = new ArrayList<>();
        // 与 auditMsgs 一一对应的原始消息体：审计链写入失败时逐条落死信，供重放接口重投回原主题
        List<String> auditRawMsgs = new ArrayList<>();
        // 批内 messageId 去重：同批重复消息直接跳过（跨批重复由 message_id 唯一键 + ON DUPLICATE KEY UPDATE 兜底）
        Set<String> seenMessageIds = new HashSet<>();
        //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S135：单条解析/去重/映射提取为 buildRecord（消除循环内多 continue）
        for (String message : messages) {
            ParsedLog parsed = buildRecord(message, seenMessageIds);
            if (parsed == null) {
                continue;
            }
            records.add(parsed.logEntity());
            if (shouldAudit(parsed.msg())) {
                auditMsgs.add(parsed.msg());
                auditRawMsgs.add(message);
            }
        }

        // 【等保2.0 B3-16】空批（整批 poison message 全部被跳过）不得再走一次批量插入：
        // 无 VALUES 的 INSERT 会直接抛 SQL 语法错误，把已经落死信的确定性失败变成整批重投。
        if (!records.isEmpty()) {
            try {
                int affected = userOperationLogService.saveBatch(records);
                if (affected == 0) {
                    // ON DUPLICATE KEY UPDATE id=id 把唯一键冲突吞成 0 行受影响：整批都是重复消息
                    // （MQ 重投/重试场景），按幂等成功处理，绝不当失败重投（重投会永远重复）
                    log.info("操作日志整批为重复消息(共 {} 条, message_id 唯一键冲突)，按幂等成功处理，不重投", records.size());
                }
            } catch (Exception e) {
                log.error("批量保存操作日志失败, 共 {} 条, 触发整批重试: {}", records.size(), e.getMessage(), e);
                // 抛出异常触发 RocketMQ 重试机制（注解声明最多 3 次），重试耗尽后自动进入死信队列 %DLQ%user-operation-log-group
                throw new BusinessException("操作日志处理失败: " + e.getMessage(), e);
            }
        } else {
            log.warn("操作日志批无有效记录，跳过批量插入: messages={}", messages.size());
        }

        saveAuditChainBatch(auditMsgs, auditRawMsgs);
    }

    /** 解析结果：消息 + 实体 //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S135 buildRecord 配套 */
    private record ParsedLog(OperationLogMessage msg, UserOperationLog logEntity) {}

    /**
     * 单条消息解析 + 批内去重 + 实体映射；poison/重复返回 null（内部记日志/死信，不中断整批）。
     * //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S135：自 onMessage 循环体提取，语义不变。
     */
    private ParsedLog buildRecord(String message, Set<String> seenMessageIds) {
        OperationLogMessage msg;
        try {
            msg = objectMapper.readValue(message, OperationLogMessage.class);
        } catch (JsonProcessingException e) {
            // poison message：JSON 非法/字段类型不匹配是确定性错误，重试永远失败，
            // 跳过该条避免阻塞整批，消息体落死信表供人工排查
            log.error("操作日志消息反序列化失败(poison message)，已跳过: message={}", message, e);
            deadLetterLogService.recordDeadLetter(LogTopics.USER_OPERATION_LOG_TOPIC, LogTopics.USER_OPERATION_LOG_GROUP,
                    message, "JSON反序列化失败: " + e.getOriginalMessage());
            return null;
        }

        UserOperationLog logRecord = new UserOperationLog();
        // messageId 唯一键 + INSERT ON DUPLICATE KEY UPDATE 实现消费幂等（消息重投/重试时不重复落库）
        String messageId = TruncateUtil.truncate(msg.getMessageId(), TruncateUtil.MESSAGE_ID_MAX);
        if (messageId != null && !seenMessageIds.add(messageId)) {
            log.info("操作日志消息批内重复(messageId={})，跳过: {}", messageId, message);
            return null;
        }
        logRecord.setMessageId(messageId);
        logRecord.setModule(TruncateUtil.truncate(msg.getModule(), TruncateUtil.MODULE_MAX));
        logRecord.setOperation(TruncateUtil.truncate(msg.getOperation(), TruncateUtil.OPERATION_MAX));
        logRecord.setDescription(TruncateUtil.truncate(msg.getDescription(), TruncateUtil.DESCRIPTION_MAX));
        logRecord.setHttpMethod(TruncateUtil.truncate(msg.getHttpMethod(), TruncateUtil.HTTP_METHOD_MAX));
        logRecord.setRequestUri(TruncateUtil.truncate(msg.getRequestUri(), TruncateUtil.URI_MAX));
        logRecord.setRequestParams(TruncateUtil.truncate(msg.getRequestParams(), TruncateUtil.REQUEST_PARAMS_MAX)); //@AI-GEN:2026-11-07 [FIX] by [GLM] CHB 原先无界入库
        logRecord.setExecutionTime(msg.getExecutionTime());
        logRecord.setStatus(msg.getStatus());
        logRecord.setErrorMsg(TruncateUtil.truncate(msg.getErrorMsg(), TruncateUtil.ERROR_MSG_MAX)); //@AI-GEN:2026-11-07 [FIX] by [GLM] CHB 原先无界入库
        logRecord.setOperatorId(msg.getOperatorId());
        logRecord.setOperatorName(TruncateUtil.truncate(msg.getOperatorName(), TruncateUtil.USERNAME_MAX));
        logRecord.setIp(TruncateUtil.truncate(msg.getIp(), TruncateUtil.IP_MAX));
        logRecord.setRequestId(TruncateUtil.truncate(msg.getRequestId(), TruncateUtil.REQUEST_ID_MAX)); //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB SEC-018/N5
        return new ParsedLog(msg, logRecord);
    }

    /**
     * 安全关键模块的非查询操作进哈希链；login/logout 同属"用户管理"模块自动覆盖
     */
    private boolean shouldAudit(OperationLogMessage msg) {
        if (msg.getModule() == null || !SECURITY_MODULES.contains(msg.getModule())) {
            return false;
        }
        String op = msg.getOperation() == null ? "" : msg.getOperation().toLowerCase();
        return !(op.equals("page") || op.startsWith("get") || op.startsWith("list") || op.equals("export") || op.equals("导出"));
    }

    private void saveAuditChainBatch(List<OperationLogMessage> msgs, List<String> rawMsgs) {
        if (msgs.isEmpty()) {
            return;
        }
        List<AdminAuditLog> auditLogs = new ArrayList<>(msgs.size());
        for (OperationLogMessage msg : msgs) {
            AdminAuditLog auditLog = new AdminAuditLog();
            auditLog.setUserId(msg.getOperatorId());
            auditLog.setUsername(TruncateUtil.truncate(msg.getOperatorName(), TruncateUtil.USERNAME_MAX));
            auditLog.setAction(TruncateUtil.truncate(msg.getOperation(), TruncateUtil.OPERATION_MAX));
            auditLog.setResource(TruncateUtil.truncate(msg.getModule(), TruncateUtil.MODULE_MAX));
            auditLog.setIpAddress(TruncateUtil.truncate(msg.getIp(), TruncateUtil.IP_MAX));
            auditLog.setRequestBody(TruncateUtil.truncate(msg.getRequestParams(), 500));
            auditLog.setResponseCode(msg.getStatus());
            auditLogs.add(auditLog);
        }
        try {
            auditLogService.saveBatch(auditLogs);
        } catch (Exception e) {
            // 审计链写入失败不阻断操作日志主流程（操作日志已落库），
            // 但绝不能只记 error 静默丢失（等保审计链出现缺口且无法追溯）：
            // 把本批审计相关的原始消息体逐条落死信表（按 messageId 去重），
            // 经死信重放接口重投回 user-operation-log 主题后，消费端幂等重放、审计链补写
            log.error("安全审计哈希链批量写入失败: 共 {} 条, 原始消息已落死信表可重放, error={}",
                    auditLogs.size(), e.getMessage(), e);
            for (int i = 0; i < msgs.size(); i++) {
                OperationLogMessage msg = msgs.get(i);
                deadLetterLogService.recordDeadLetter(LogTopics.USER_OPERATION_LOG_TOPIC, LogTopics.USER_OPERATION_LOG_GROUP,
                        rawMsgs.get(i), "安全审计哈希链写入失败(可重放): " + e.getMessage(),
                        TruncateUtil.truncate(msg.getMessageId(), TruncateUtil.MESSAGE_ID_MAX));
            }
        }
    }
}
