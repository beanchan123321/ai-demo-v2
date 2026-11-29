//@AI-GEN:2026-11-19 [MOD] by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
//@AI-GEN:2026-10-27 [NEW] by [GLM] CHB
//@AI-GEN:2026-11-17 [FIX] by [GLM] ZR（补 dedup_key + INSERT IGNORE：sys_message 唯一索引 (dedup_key,user_id)
// 下，原 INSERT 未写 dedup_key 会取默认空串，同一用户第二条消息必撞 uk_dedup_user）
//@AI-GEN:2026-11-17 [MOD] by [GLM] ZR（改为投递 sys-message-event，由 admin-api 消费落库，与 terminal-monitoring /
// video-detection-service 统一生产契约；本服务不再跨库写 sys_message）
//@AI-GEN:2026-11-29 [MOD] by [GLM] CHB ADV-152 Sonar 存量修复（CRITICAL S134 接收人解析嵌套抽取、
// MAJOR S109/S2211/S1176/S1774/S1166、MINOR S2221/S2325；行为保持重构）
package com.aidemo.api.monitor.service;

import com.aidemo.common.util.IdUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.UUID;

/**
 * 系统消息发送器（通知渠道 SYSTEM_MESSAGE 的实现）
 *
 * <p>按渠道配置的接收人用户 ID 列表（targetUserIds，不按角色写死，页面直接选人），
 * 投递一条 {@code sys-message-event} 事件，由 admin-api 的 {@code SysMessageEventConsumer}
 * 按收件人逐人写入 sys_user.sys_message（每人只能看到自己的）。
 * 与 terminal-monitoring、video-detection-service 共用同一 topic 与事件契约，幂等由消费端
 * dedup_key 唯一索引保证。</p>
 *
 * <p>收件人校验（剔除不存在/已删除用户）仍走跨库只读 JdbcTemplate（同一 MySQL 实例，ai_user 已授权）；
 * 本服务不再直接写 sys_message。</p>
 *
 * <p>渠道 config JSON 契约：{"targetUserIds":[362...]}，至少一个有效用户。</p>
 */
@Slf4j
@Service
public class SysMessageSender {

    /** 站内信事件 topic（与 terminal-monitoring / video-detection-service 共用） */
    private static final String TOPIC = "sys-message-event";

    /** 来源标识（前端 messageSource.js 按此展示中文名） */
    private static final String SOURCE = "monitor-service";

    /** 关联类型：监控告警事件通知 */
    private static final String REF_TYPE = "ALERT_EVENT";

    /** 标题字段入库长度上限（与 sys_message.title 列宽一致） */
    private static final int TITLE_MAX_LENGTH = 200;

    /** 内容字段入库长度上限（与 sys_message.content 列宽一致） */
    private static final int CONTENT_MAX_LENGTH = 5000;

    /** 事件级别缺省值（沿用告警等级 INFO/WARN/HIGH） */
    private static final String DEFAULT_LEVEL = "INFO";

    /**
     * 长整型 ID 白名单（Sonar S2077）：targetUserIds 元素必须为纯数字长整型，
     * 解析成功才进入 IN 占位符（值本身走 ? 参数化），拼接源不含外部输入。
     */
    private static final Pattern USER_ID_PATTERN = Pattern.compile("\\d{1,19}");

    private final JdbcTemplate jdbcTemplate;
    private final RocketMQTemplate rocketMQTemplate;
    private final ObjectMapper objectMapper = JsonMapperFactory.create();

    /**
     * 构造系统消息发送器（生产装配：数据源 + RocketMQ 模板）。
     *
     * @param dataSource        跨库只读数据源（ai_user 授权）
     * @param rocketMQTemplate 站内信事件投递模板
     */
    @Autowired
    public SysMessageSender(DataSource dataSource, RocketMQTemplate rocketMQTemplate) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
        this.rocketMQTemplate = rocketMQTemplate;
    }

    /** 单元测试注入口 */
    SysMessageSender(JdbcTemplate jdbcTemplate, RocketMQTemplate rocketMQTemplate) {
        this.jdbcTemplate = jdbcTemplate;
        this.rocketMQTemplate = rocketMQTemplate;
    }

    /** 解析出的目标用户（剔除不存在/已删除用户） */
    public record TargetUsers(List<Long> userIds, List<String> usernames) {
        public boolean isEmpty() {
            return userIds == null || userIds.isEmpty();
        }
    }

    /**
     * 给渠道接收人投递一条系统消息事件（admin-api 按每人一条落库）
     *
     * @param configJson 渠道配置 JSON（targetUserIds）
     * @param title      消息标题
     * @param content    消息内容
     * @param level      消息级别（INFO/WARN/HIGH，沿用告警等级）
     * @param refType    关联对象类型（如 ALERT_EVENT）
     * @param refId      关联对象 ID（空时生成雪花 ID，保证消费端幂等键唯一）
     * @return 投递的目标人数
     */
    public int send(String configJson, String title, String content, String level, String refType, Long refId) {
        TargetUsers targets = resolveTargets(configJson);
        if (targets.isEmpty()) {
            throw new IllegalArgumentException("系统消息渠道未配置有效接收人（targetUserIds）");
        }
        String safeTitle = truncate(title, TITLE_MAX_LENGTH);
        String safeContent = truncate(content, CONTENT_MAX_LENGTH);
        String safeRefType = defaultIfBlank(refType, REF_TYPE);
        String safeLevel = defaultIfBlank(level, DEFAULT_LEVEL);
        long eventRefId = refId != null ? refId : IdUtil.nextId();
        String payload;
        try {
            ObjectNode event = objectMapper.createObjectNode();
            event.put("messageId", UUID.randomUUID().toString());
            ArrayNode userIds = event.putArray("userIds");
            targets.userIds().forEach(userIds::add);
            event.put("title", safeTitle);
            event.put("content", safeContent);
            event.put("level", safeLevel);
            event.put("msgType", "ALARM");
            event.put("source", SOURCE);
            event.put("refType", safeRefType);
            event.put("refId", String.valueOf(eventRefId));
            payload = objectMapper.writeValueAsString(event);
        } catch (Exception e) {
            throw new IllegalStateException("系统消息事件序列化失败：" + e.getMessage(), e);
        }
        // 手工序列化为 JSON 字符串再投递，规避消息转换器的双重序列化（与 vds 生产端一致）
        rocketMQTemplate.send(TOPIC, MessageBuilder.withPayload(payload).build());
        log.info("[SysMessageSender] 系统消息事件已投递，users={}, title={}, refType={}, refId={}",
                targets.userIds().size(), safeTitle, safeRefType, eventRefId);
        return targets.userIds().size();
    }

    /**
     * 解析渠道配置的接收人用户（过滤已删除/不存在的用户）。
     *
     * @param configJson 渠道配置 JSON（targetUserIds 数组，非法元素剔除不中断）
     * @return 有效接收人 ID 与用户名列表（无有效接收人时为空列表）
     */
    public TargetUsers resolveTargets(String configJson) {
        List<Long> configuredIds = parseConfiguredUserIds(configJson);
        // ADV-152：白名单校验真实生效（原恒真断言已被负数 ID 反证：Long.parseLong("-5") 可解析
        // 但 String.valueOf 带 "-" 不匹配 \d{1,19}）。与 NumberFormatException 的既有策略
        // 保持一致：非法 ID（负数等）直接剔除该条，不中断整体发送流程
        configuredIds.removeIf(id -> !USER_ID_PATTERN.matcher(String.valueOf(id)).matches());
        if (configuredIds.isEmpty()) {
            return new TargetUsers(List.of(), List.of());
        }
        List<Long> validIds = new ArrayList<>();
        List<String> usernames = new ArrayList<>();
        String inClause = String.join(",", java.util.Collections.nCopies(configuredIds.size(), "?"));
        jdbcTemplate.query(
                "SELECT id, username FROM sys_user.sys_user WHERE deleted = 0 AND id IN (" + inClause + ")",
                (java.sql.ResultSet rs) -> {
                    validIds.add(rs.getLong(1));
                    usernames.add(rs.getString(2));
                }, configuredIds.toArray());
        return new TargetUsers(validIds, usernames);
    }

    /**
     * 解析渠道 config JSON 的 targetUserIds 数组为长整型列表（非法元素剔除不中断）。
     */
    private static List<Long> parseConfiguredUserIds(String configJson) {
        List<Long> configuredIds = new ArrayList<>();
        try {
            ObjectMapper mapper = JsonMapperFactory.create();
            JsonNode config = mapper.readTree(configJson == null ? "{}" : configJson);
            JsonNode users = config.get("targetUserIds");
            if (users != null && users.isArray()) {
                for (JsonNode item : users) {
                    collectConfiguredUserId(item, configuredIds);
                }
            }
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("系统消息渠道配置解析失败：" + e.getMessage());
        }
        return configuredIds;
    }

    /** 单条 targetUserIds 元素转长整型；空值/非法数字剔除并记录 debug（与既有跳过策略一致） */
    private static void collectConfiguredUserId(JsonNode item, List<Long> configuredIds) {
        try {
            if (item != null && !item.asText().isBlank()) {
                configuredIds.add(Long.parseLong(item.asText().trim()));
            }
        } catch (NumberFormatException e) {
            log.debug("[SysMessageSender] targetUserIds 非法元素剔除: value={}, error={}",
                    item == null ? null : item.asText(), e.getMessage());
        }
    }

    /** 空白字符串取缺省值（原三元逻辑抽取，行为一致） */
    private static String defaultIfBlank(String value, String defaultValue) {
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        return value;
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        if (value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}
