//@AI-GEN:2026-11-19 [MOD] by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S1192：邮件 SMTP 超时字面量 "10000" 常量化
//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
package com.aidemo.api.monitor.service;

import com.aidemo.api.monitor.entity.MonitorNotificationHistory;
import com.aidemo.api.monitor.entity.NotificationChannel;
import com.aidemo.api.monitor.mapper.NotificationChannelMapper;
import com.aidemo.api.monitor.mapper.NotificationHistoryMapper;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 失败通知重试服务
 * <p>RETRY 状态此前只在实体中定义、无任何重试逻辑。本服务周期性重试失败的邮件通知，
 * 重试次数上限默认 3 次，超过后保持 FAILED 不再重试。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationRetryService {

    /** SMTP 超时（毫秒），connect/read/write 三处共用（S1192 常量化） */
    private static final String MAIL_TIMEOUT_MS = "10000";

    private final NotificationHistoryMapper notificationHistoryMapper;
    private final NotificationChannelMapper notificationChannelMapper;
    //@AI-GEN:2026-10-22 [NEW] by CHB 渠道授权码为密文存储，重试前解密
    private final com.aidemo.api.monitor.config.ChannelConfigCipher configCipher;
    //@AI-GEN:2026-10-22 [NEW] by CHB（集群判重：多节点不会对同一批失败通知重复发信）
    private final com.aidemo.common.cluster.ClusterJobLock clusterJobLock;
    private final ObjectMapper objectMapper = JsonMapperFactory.create();

    @Value("${email.smtp-host:smtp.163.com}")
    private String defaultSmtpHost;

    @Value("${email.smtp-port:465}")
    private int defaultSmtpPort;

    @Value("${email.username:}")
    private String defaultUsername;

    @Value("${email.password:}")
    private String defaultPassword;

    @Value("${monitor.notification.retry-max:3}")
    private int retryMax;

    /**
     * 每两分钟重试一次失败通知
     */
    @Scheduled(cron = "${monitor.notification.retry-cron:0 */2 * * * ?}")
    public void retryFailedNotifications() {
        // 两分钟桶判重：多节点部署时只有一个节点重试，否则同一封失败邮件会被重复发送
        if (!clusterJobLock.tryAcquirePeriodSlot(
                "monitor:notification-retry", 120_000L, java.time.Duration.ofMinutes(6))) {
            log.debug("[retryFailedNotifications] 本时间桶已由其他节点执行，跳过");
            return;
        }
        List<MonitorNotificationHistory> candidates;
        try {
            candidates = notificationHistoryMapper.selectRetryCandidates(retryMax, 20);
        } catch (Exception e) {
            log.error("[retryFailedNotifications] 查询重试候选失败: {}", e.getMessage());
            return;
        }
        if (candidates.isEmpty()) {
            return;
        }
        log.info("[retryFailedNotifications] 待重试通知 {} 条", candidates.size());

        for (MonitorNotificationHistory history : candidates) {
            int nextRetry = (history.getRetryCount() == null ? 0 : history.getRetryCount()) + 1;
            try {
                retrySendEmail(history);
                notificationHistoryMapper.updateRetryResult(history.getId(), "SENT", null, nextRetry);
                log.info("[retryFailedNotifications] 重试成功，historyId={}, 第{}次", history.getId(), nextRetry);
            } catch (Exception e) {
                String status = nextRetry >= retryMax ? "FAILED" : "RETRY";
                notificationHistoryMapper.updateRetryResult(history.getId(), status,
                        "重试第" + nextRetry + "次失败：" + e.getMessage(), nextRetry);
                log.warn("[retryFailedNotifications] 重试失败，historyId={}, 状态={}, {}",
                        history.getId(), status, e.getMessage());
            }
        }
    }

    /**
     * 按历史记录中的收件人与内容重发邮件（发件账号取当前启用的 SEND 渠道）
     */
    private void retrySendEmail(MonitorNotificationHistory history) throws Exception {
        List<String> recipients = new ArrayList<>();
        for (String item : String.valueOf(history.getRecipient()).split("[,;\\n]+")) {
            if (!item.isBlank()) {
                recipients.add(item.trim());
            }
        }
        if (recipients.isEmpty()) {
            throw new IllegalArgumentException("历史记录无收件人");
        }

        Map<String, Object> sendConfig = new HashMap<>();
        NotificationChannel sendChannel = notificationChannelMapper.selectEnabledEmailSendChannel();
        if (sendChannel != null && sendChannel.getConfig() != null) {
            sendConfig = objectMapper.readValue(configCipher.decryptConfig(sendChannel.getConfig()), HashMap.class);
        }
        String host = str(sendConfig.getOrDefault("smtpHost", defaultSmtpHost));
        int port = Integer.parseInt(str(sendConfig.getOrDefault("smtpPort", defaultSmtpPort)));
        String username = str(sendConfig.getOrDefault("username", defaultUsername));
        String password = str(sendConfig.getOrDefault("password", defaultPassword));
        String from = str(sendConfig.getOrDefault("from", username));
        if (username.isBlank() || password.isBlank()) {
            throw new IllegalArgumentException("无启用的邮件发送渠道，且未配置默认发件账号");
        }
        //@AI-GEN:2026-10-22 [NEW] by CHB 掩码占位符会被当成真实授权码，直接 535，这里提前给出可操作提示
        if (com.aidemo.common.util.SecretMask.isMasked(password)) {
            throw new IllegalArgumentException("邮件重试失败：" + com.aidemo.common.util.SecretMask.MASKED_HINT);
        }

        JavaMailSenderImpl mailSender = new JavaMailSenderImpl();
        mailSender.setHost(host);
        mailSender.setPort(port);
        mailSender.setUsername(username);
        mailSender.setPassword(password);
        java.util.Properties props = mailSender.getJavaMailProperties();
        props.put("mail.smtp.auth", "true");
        //@AI-GEN:2026-10-22 [MOD] by CHB 与主发送链路保持一致：465 隐式 SSL，587/25 走 STARTTLS，显式 LOGIN
        if (port == 465) {
            props.put("mail.smtp.ssl.enable", "true");
        } else {
            props.put("mail.smtp.starttls.enable", "true");
        }
        props.put("mail.smtp.auth.mechanisms", "LOGIN");
        props.put("mail.smtp.connectiontimeout", MAIL_TIMEOUT_MS);
        props.put("mail.smtp.timeout", MAIL_TIMEOUT_MS);
        props.put("mail.smtp.writetimeout", MAIL_TIMEOUT_MS);

        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, "UTF-8");
        helper.setFrom(from);
        helper.setTo(recipients.toArray(new String[0]));
        helper.setSubject("AI Demo 监控告警（重试）");
        helper.setText(history.getNotificationContent() == null ? "" : history.getNotificationContent(), false);
        mailSender.send(message);
    }

    private String str(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}
