//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S135：迁移循环跳过守卫合并（语义不变）
package com.aidemo.api.monitor.config;

import com.aidemo.api.monitor.entity.NotificationChannel;
import com.aidemo.api.monitor.mapper.NotificationChannelMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 历史数据加密迁移：把 monitor_alert_channel.config 里仍是明文的凭据字段就地加密。
 *
 * <p>启动时执行一次，幂等：已加密字段不会二次加密，加密后的值再跑也不会变。
 * 使用「旧值未变才更新」的条件更新，多实例同时启动不会互相覆盖。</p>
 */
//@AI-GEN:2026-10-22 [NEW] by CHB
@Slf4j
@Component
@Order(20)
@RequiredArgsConstructor
public class ChannelSecretMigration implements ApplicationRunner {

    private static final int PAGE_SIZE = 500;

    private final NotificationChannelMapper notificationChannelMapper;
    private final ChannelConfigCipher configCipher;

    @Override
    public void run(ApplicationArguments args) {
        try {
            migrate();
        } catch (RuntimeException e) {
            // 迁移失败不阻断服务启动：读取侧对明文有兼容，但必须在日志里明确暴露
            log.error("[ChannelSecretMigration] 渠道凭据加密迁移失败：{}", e.getMessage(), e);
        }
    }

    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S135：循环守卫合并（跳过口径：无明文凭据或加密后无变化，均计 skipped）
    private void migrate() {
        List<NotificationChannel> channels = notificationChannelMapper.selectPage(null, null, null, 0, PAGE_SIZE);
        if (channels.isEmpty()) {
            return;
        }
        int encrypted = 0;
        int skipped = 0;
        for (NotificationChannel channel : channels) {
            String original = channel.getConfig();
            List<String> plaintextKeys = configCipher.plaintextSecretKeys(original);
            String encryptedConfig;
            if (plaintextKeys.isEmpty()) {
                encryptedConfig = original;
            } else {
                encryptedConfig = configCipher.encryptConfig(original);
            }
            // 无明文凭据，或加密后无变化（全为密文）→ 跳过
            if (plaintextKeys.isEmpty() || encryptedConfig.equals(original)) {
                skipped++;
            } else {
                int rows = notificationChannelMapper.updateConfigIfUnchanged(channel.getId(), encryptedConfig, original);
                if (rows > 0) {
                    encrypted++;
                    log.info("[ChannelSecretMigration] 渠道凭据已加密：id={}, name={}, 字段={}",
                            channel.getId(), channel.getName(), plaintextKeys);
                } else {
                    log.info("[ChannelSecretMigration] 渠道配置已被其他实例更新，本次跳过：id={}", channel.getId());
                }
            }
        }
        if (encrypted > 0) {
            log.info("[ChannelSecretMigration] 迁移完成：加密 {} 个渠道，跳过 {} 个", encrypted, skipped);
        } else {
            log.info("[ChannelSecretMigration] 检查完成：{} 个渠道均为密文或无凭据字段", skipped);
        }
    }
}
