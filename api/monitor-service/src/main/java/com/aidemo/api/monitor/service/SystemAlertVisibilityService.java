//@AI-GEN:2026-11-19 [MOD] by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
//@AI-GEN:2026-10-27 [NEW] by [GLM] CHB
package com.aidemo.api.monitor.service;

import com.aidemo.api.monitor.entity.MonitorRule;
import com.aidemo.api.monitor.entity.NotificationChannel;
import com.aidemo.api.monitor.mapper.MonitorRuleMapper;
import com.aidemo.api.monitor.mapper.NotificationChannelMapper;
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

    private final MonitorUserContextService userContextService;
    private final MonitorRuleMapper monitorRuleMapper;
    private final NotificationChannelMapper notificationChannelMapper;
    private final ObjectMapper objectMapper = JsonMapperFactory.create();

    private final Map<Long, CacheEntry> cache = new ConcurrentHashMap<>();

    private record CacheEntry(boolean visible, long at) {
    }

    /**
     * 当前用户能否查看 SYSTEM 类告警事件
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
     * 用户是否被任一系统预置规则的系统消息渠道配置为接收人
     */
    private boolean isConfiguredRecipient(Long userId) {
        try {
            List<MonitorRule> systemRules = monitorRuleMapper.selectPage(null, null, "SYSTEM", null, 0, 100);
            if (systemRules == null || systemRules.isEmpty()) {
                return false;
            }
            List<NotificationChannel> channels = notificationChannelMapper.selectPage(null, null, null, 0, 1000);
            if (channels == null) {
                return false;
            }
            String userIdText = String.valueOf(userId);
            for (MonitorRule rule : systemRules) {
                for (String channelId : parseChannelIds(rule.getChannelIds())) {
                    NotificationChannel channel = channels.stream()
                            .filter(ch -> channelId.equals(String.valueOf(ch.getId())))
                            .findFirst().orElse(null);
                    if (channel != null && "SYSTEM_MESSAGE".equalsIgnoreCase(channel.getType())
                            && parseTargetUserIds(channel.getConfig()).contains(userIdText)) {
                        return true;
                    }
                }
            }
        } catch (Exception e) {
            log.warn("[SystemAlertVisibility] 接收人判定失败，仅按管理员处理：userId={}, error={}", userId, e.getMessage());
        }
        return false;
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
        } catch (Exception ignored) {
            // 配置格式异常按无渠道处理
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
        } catch (Exception ignored) {
            // 配置格式异常按无接收人处理
        }
        return ids;
    }
}
