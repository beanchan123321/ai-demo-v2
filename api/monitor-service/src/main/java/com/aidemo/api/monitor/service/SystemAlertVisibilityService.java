//@AI-GEN:2026-11-19 [MOD] by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
//@AI-GEN:2026-10-27 [NEW] by [GLM] CHB
//@AI-GEN:2026-11-29 [MOD] by [GLM] CHB ADV-152 Sonar 存量修复（CRITICAL S134 接收人判定拆步、MAJOR S1142/S109/S1176/S1166；行为保持重构）
package com.aidemo.api.monitor.service;

import com.aidemo.api.monitor.entity.MonitorRule;
import com.aidemo.api.monitor.entity.NotificationChannel;
import com.aidemo.api.monitor.mapper.MonitorRuleMapper;
import com.aidemo.api.monitor.mapper.NotificationChannelMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * SYSTEM 类告警事件可见性判定
 *
 * <p>可见范围 = 管理员（超级/系统管理员）∪ 系统预置规则绑定的 SYSTEM_MESSAGE 渠道中
 * 配置的接收人（规则配了谁，谁就能在告警事件页看到这类事件）。
 * 结果按用户缓存 60 秒，规则/渠道/接收人变更一分钟内生效。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SystemAlertVisibilityService {

    private static final long CACHE_MS = 60_000L;
    /** SYSTEM 预置规则单次查询上限（与原实现一致） */
    private static final int SYSTEM_RULE_QUERY_LIMIT = 100;
    /** 通知渠道单次查询上限（与原实现一致） */
    private static final int CHANNEL_QUERY_LIMIT = 1000;

    private final MonitorUserContextService userContextService;
    private final MonitorRuleMapper monitorRuleMapper;
    private final NotificationChannelMapper notificationChannelMapper;
    private final ObjectMapper objectMapper = JsonMapperFactory.create();

    private final Map<Long, CacheEntry> cache = new ConcurrentHashMap<>();

    private record CacheEntry(boolean visible, long at) {
    }

    /**
     * 当前用户能否查看 SYSTEM 类告警事件。
     *
     * @param userId 当前用户 ID（空视为不可见）
     * @return true=管理员或被 SYSTEM_MESSAGE 渠道配置为接收人；false=不可见（60 秒缓存）
     */
    public boolean canView(Long userId) {
        if (userId == null) {
            return false;
        }
        CacheEntry cached = cache.get(userId);
        if (cached != null && System.currentTimeMillis() - cached.at() < CACHE_MS) {
            return cached.visible();
        }
        boolean visible = userContextService.isAdminUser(userId) || isConfiguredRecipient(userId);
        cache.put(userId, new CacheEntry(visible, System.currentTimeMillis()));
        return visible;
    }

    /**
     * 用户是否被任一系统预置规则的系统消息渠道配置为接收人。
     * 拆分规则查询、渠道查找与接收人判定三步；任一步失败按不可见处理（仅管理员可见），不中断上层流程。
     */
    private boolean isConfiguredRecipient(Long userId) {
        boolean matched = false;
        try {
            List<MonitorRule> systemRules = monitorRuleMapper.selectPage(
                    null, null, "SYSTEM", null, 0, SYSTEM_RULE_QUERY_LIMIT);
            if (systemRules != null && !systemRules.isEmpty()) {
                List<NotificationChannel> channels = notificationChannelMapper.selectPage(
                        null, null, null, 0, CHANNEL_QUERY_LIMIT);
                if (channels != null) {
                    matched = matchesConfiguredRecipient(systemRules, channels, userId);
                }
            }
        } catch (Exception e) {
            log.warn("[SystemAlertVisibility] 接收人判定失败，仅按管理员处理：userId={}, error={}", userId, e.getMessage());
        }
        return matched;
    }

    /** 遍历系统预置规则的渠道配置，命中任一 SYSTEM_MESSAGE 接收人即返回 true */
    private boolean matchesConfiguredRecipient(List<MonitorRule> systemRules,
                                               List<NotificationChannel> channels, Long userId) {
        String userIdText = String.valueOf(userId);
        for (MonitorRule rule : systemRules) {
            for (NotificationChannel channel : findChannelsByIds(channels, parseChannelIds(rule.getChannelIds()))) {
                if (isSystemMessageRecipient(channel, userIdText)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 按渠道 ID 顺序解析出存在的渠道实例（保持原 stream findFirst 语义） */
    private static List<NotificationChannel> findChannelsByIds(List<NotificationChannel> channels,
                                                               List<String> channelIds) {
        List<NotificationChannel> found = new ArrayList<>();
        for (String channelId : channelIds) {
            channels.stream()
                    .filter(ch -> channelId.equals(String.valueOf(ch.getId())))
                    .findFirst()
                    .ifPresent(found::add);
        }
        return found;
    }

    /** 命中 SYSTEM_MESSAGE 渠道且接收人列表包含该用户 */
    private boolean isSystemMessageRecipient(NotificationChannel channel, String userIdText) {
        return "SYSTEM_MESSAGE".equalsIgnoreCase(channel.getType())
                && parseTargetUserIds(channel.getConfig()).contains(userIdText);
    }

    private List<String> parseChannelIds(String channelIdsJson) {
        List<String> ids = new ArrayList<>();
        if (channelIdsJson == null || channelIdsJson.isBlank()) {
            return ids;
        }
        try {
            JsonNode node = objectMapper.readTree(channelIdsJson);
            if (node.isArray()) {
                node.forEach(item -> ids.add(item.asText()));
            }
        } catch (JsonProcessingException e) {
            // 配置格式异常按无渠道处理（保留原跳过策略，补日志满足 S1166）
            log.debug("[SystemAlertVisibility] channelIds 解析失败按无渠道处理: {}", e.getMessage());
        }
        return ids;
    }

    private List<String> parseTargetUserIds(String configJson) {
        List<String> ids = new ArrayList<>();
        if (configJson == null || configJson.isBlank()) {
            return ids;
        }
        try {
            JsonNode node = objectMapper.readTree(configJson).get("targetUserIds");
            if (node != null && node.isArray()) {
                node.forEach(item -> ids.add(item.asText()));
            }
        } catch (JsonProcessingException e) {
            // 配置格式异常按无接收人处理（保留原跳过策略，补日志满足 S1166）
            log.debug("[SystemAlertVisibility] targetUserIds 解析失败按无接收人处理: {}", e.getMessage());
        }
        return ids;
    }
}
