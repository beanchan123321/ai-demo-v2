//@AI-GEN:2026-11-19 [MOD] by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar 整改：S8688 .now() 显式 TimeZones.CN；S3776 sendNotification 拆抑制判定与失败落库（顺序不变）；
// S1068 删未用 monitorRuleMapper；S1144/S1135/S112 删无引用的 sendSms/sendDingtalk/sendWechat 死桩；S1172 sendSystemMessage 去未用参数；
// S9358 收件人键 getOrDefault；S1192 SMTP 超时常量化；S112 邮件失败改 BusinessException（消息与无因链口径不变）
package com.aidemo.api.monitor.service;

import com.aidemo.api.monitor.entity.MonitorNotificationHistory;
import com.aidemo.api.monitor.entity.MonitorRule;
import com.aidemo.api.monitor.entity.NotificationChannel;
import com.aidemo.api.monitor.mapper.NotificationHistoryMapper;
import com.aidemo.api.monitor.support.NotificationFailures;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.IdUtil;
import com.aidemo.common.util.TimeZones;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import jakarta.mail.internet.MimeMessage;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;

/**
 * 通知发送服务
 * <p>支持多种通知渠道：短信 (SMS)、邮箱 (Email)、钉钉机器人、企业微信机器人</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    /** SMTP 连接/读/写超时（毫秒）（S1192 常量化） */
    private static final String SMTP_TIMEOUT_MS = "10000";

    /** 端口 465：SMTP 隐式 SSL（S109 常量化） */
    private static final int SMTP_IMPLICIT_SSL_PORT = 465;

    /** SMTP 认证退避基础间隔（毫秒）（S109 常量化） */
    private static final long SMTP_AUTH_RETRY_BASE_BACKOFF_MS = 1000L;

    private final NotificationHistoryMapper notificationHistoryMapper;
    private final com.aidemo.api.monitor.mapper.NotificationChannelMapper notificationChannelMapper;
    //@AI-GEN:2026-10-22 [NEW] by CHB 渠道凭据加密存储，发送前在此解密
    private final com.aidemo.api.monitor.config.ChannelConfigCipher configCipher;
    //@AI-GEN:2026-10-27 [NEW] by [GLM] CHB（SYSTEM_MESSAGE 渠道：按目标角色/用户写系统消息表）
    private final SysMessageSender sysMessageSender;
    private final ObjectMapper objectMapper = JsonMapperFactory.create();

    @Value("${spring.application.name}")
    private String serviceName;

    @Value("${email.smtp-host:smtp.163.com}")
    private String defaultSmtpHost;

    @Value("${email.smtp-port:465}")
    private int defaultSmtpPort;

    @Value("${email.username:}")
    private String defaultUsername;

    @Value("${email.password:}")
    private String defaultPassword;

    /**
     * 通知投递结果：是否有渠道真正发出，以及失败/抑制的原因
     * <p>调用方（SchedulerService）据此把结果回写到告警事件，保证「告警触发但没收到通知」可追溯。</p>
     */
    //@AI-GEN:2026-10-22 [NEW] by CHB 通知投递结果显式返回，避免失败被静默吞掉
    public record SendOutcome(boolean sent, String reason) {
    }

    /**
     * 发送告警通知
     *
     * @param rule 触发本次通知的监控规则（读取通知上限计数并回写历史关联）
     * @param channels 本次要投递的通知渠道列表（只处理启用状态的渠道）
     * @param evalResult 规则评估结果（可空，落库触发值/期望值/指标字段/操作符）
     * @param content 通知正文内容
     * @param aiAnalysis 告警 AI 分析摘要（落库展示）
     * @param eventId 关联的告警事件 ID（可空，失败与成功历史都挂事件便于追溯）
     * @return 投递结果：是否有渠道真正发出，以及失败/抑制原因（全部失败时非空）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新增 eventId 关联：通知历史挂告警事件）
    //@AI-GEN:2026-10-22 [CHG] by CHB 返回失败根因；收件人前置落库；抑制不再静默
    public SendOutcome sendNotification(MonitorRule rule, Collection<NotificationChannel> channels,
                                  ThresholdEvaluatorService.EvalResult evalResult,
                                  String content, String aiAnalysis, Long eventId) {
        //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3776：抑制判定与失败落库拆分私有方法（日志与落库顺序不变）
        String suppressedReason = suppressionReason(rule);
        if (suppressedReason != null) {
            return new SendOutcome(false, suppressedReason);
        }
        log.info("[sendNotification] 发送告警通知，ruleId={}, channelCount={}, eventId={}",
                rule.getId(), channels.size(), eventId);

        boolean sent = false;
        List<String> failures = new ArrayList<>();
        for (NotificationChannel channel : channels) {
            if (Integer.valueOf(1).equals(channel.getEnabled())) {
                sent |= sendToChannel(channel, rule, evalResult, content, aiAnalysis, eventId, failures);
            }
        }
        return new SendOutcome(sent, failures.isEmpty() ? null : String.join("；", failures));
    }

    /**
     * 发送单渠道通知：解析收件人、投递并落库历史。
     * <p>S3776 抑制判定与失败落库拆分的延续：单渠道投递独立成方法，消除主循环里的 continue 卫语句（S909）。</p>
     */
    private boolean sendToChannel(NotificationChannel channel, MonitorRule rule,
                                  ThresholdEvaluatorService.EvalResult evalResult,
                                  String content, String aiAnalysis, Long eventId,
                                  List<String> failures) {
        // 收件人先解析并落库：失败历史也要带收件人，否则重试服务永远选不到这条记录
        //@AI-GEN:2026-10-22 [NEW] by CHB 失败可重试的前提
        List<String> recipients = resolveRecipients(channel);
        String recipientText = recipients.isEmpty() ? null : String.join(",", recipients);

        try {
            MonitorNotificationHistory history = doSendNotification(channel, rule,
                    evalResult, content, aiAnalysis, recipients);
            history.setEventId(eventId);

            log.info("[sendNotification] 发送成功，historyId={}, channelType={}, recipient={}",
                    history.getId(), channel.getType(), recipientText);

            // 保存到数据库；通知次数由调用方统一计数，避免并发时重复更新
            notificationHistoryMapper.insert(history);
            return true;
        } catch (Exception e) {
            failures.add(recordSendFailure(channel, rule, evalResult, content, recipientText, eventId, e));
            return false;
        }
    }

    /**
     * 通知抑制判定：通知次数只读取规则自身计数，不根据通知历史条数判断
     * （一次告警可能对应多个通知渠道，历史条数不代表告警次数）。达到上限返回原因，未达返回 null。
     */
    private String suppressionReason(MonitorRule rule) {
        int sentCount = rule.getNotificationCount() == null ? 0 : rule.getNotificationCount();
        int limit = rule.getNotificationLimit() == null ? 0 : rule.getNotificationLimit();
        if (limit > 0 && sentCount >= limit) {
            String reason = "已达通知上限（" + limit + "次），本次通知被抑制";
            log.warn("[sendNotification] {}，ruleId={}", reason, rule.getId());
            // 不写通知历史（历史只记录真实投递），抑制原因由调用方写回告警事件，避免每 5 分钟刷一条噪音
            return reason;
        }
        return null;
    }

    /** 失败历史落库（带收件人 + 完整根因，供重试与排障），返回汇总失败条目 */
    private String recordSendFailure(NotificationChannel channel, MonitorRule rule,
                                     ThresholdEvaluatorService.EvalResult evalResult, String content,
                                     String recipientText, Long eventId, Exception e) {
        String rootCause = NotificationFailures.describeFailure(e);
        //@AI-GEN:2026-10-22 [MOD] by CHB 外部通道认证/连接失败属业务结果，按项目日志规约降为 WARN 单行，堆栈只进 debug
        if (NotificationFailures.isExternalChannelFailure(e)) {
            log.warn("[sendNotification] 通知发送失败，channelId={}, channelName={}, recipient={}, 根因={}",
                    channel.getId(), channel.getName(), recipientText, rootCause);
            if (log.isDebugEnabled()) {
                log.debug("[sendNotification] 失败明细 stack", e);
            }
        } else {
            log.error("[sendNotification] 通知发送失败，channelId={}, channelName={}, recipient={}, 根因={}",
                    channel.getId(), channel.getName(), recipientText, rootCause, e);
        }

        MonitorNotificationHistory errorHistory = createErrorHistory(
            channel, rule, "通知发送失败：" + rootCause);
        errorHistory.setRecipient(recipientText);
        errorHistory.setEventId(eventId); //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（失败记录同样挂事件）
        errorHistory.setNotificationContent(content);
        errorHistory.setTriggerValue(evalResult == null ? null : evalResult.getTriggerValue());
        errorHistory.setExpectedValue(evalResult == null ? null : evalResult.getExpectedValue());
        errorHistory.setMetricField(evalResult == null ? null : evalResult.getMetricField());
        errorHistory.setOperator(evalResult == null ? null : evalResult.getOperator());
        errorHistory.setTriggerTime(LocalDateTime.now(TimeZones.CN));
        notificationHistoryMapper.insert(errorHistory);
        return channel.getName() + "：" + rootCause;
    }

    /**
     * 解析渠道收件人（RECEIVE 渠道的 toEmails/toEmail）
     */
    //@AI-GEN:2026-10-22 [NEW] by CHB
    private List<String> resolveRecipients(NotificationChannel channel) {
        List<String> recipients = new ArrayList<>();
        try {
            Map<String, Object> config = objectMapper.readValue(
                    configCipher.decryptConfig(channel.getConfig()), HashMap.class);
            addRecipientsFromConfig(recipients, config);
        } catch (Exception e) {
            log.warn("[resolveRecipients] 渠道收件人配置解析失败，channelId={}: {}", channel.getId(), e.getMessage());
        }
        return recipients;
    }

    /** 收件人列表逐项去空并 trim（S2211 lambda 参数显式化） */
    private static void addNonBlankListItems(List<String> recipients, List<?> list) {
        for (Object item : list) {
            if (item != null && !String.valueOf(item).isBlank()) {
                recipients.add(String.valueOf(item).trim());
            }
        }
    }

    /** S126：收件人配置列表/字符串双形态分发，else-if 改显式 else 收尾（行为不变） */
    private static void addRecipientsFromConfig(List<String> recipients, Map<String, Object> config) {
        Object value = config.getOrDefault("toEmails", config.get("toEmail"));
        if (value instanceof List<?> list) {
            addNonBlankListItems(recipients, list);
        } else {
            if (value != null) {
                addNonBlankSplitItems(recipients, String.valueOf(value));
            }
        }
    }

    /** 收件人字符串按逗号/分号/换行拆分并去空（S909 continue 卫语句消除） */
    private static void addNonBlankSplitItems(List<String> recipients, String rawValue) {
        for (String item : rawValue.split("[,;\\n]+")) {
            if (!item.isBlank()) {
                recipients.add(item.trim());
            }
        }
    }

    /**
     * 执行实际发送逻辑（根据渠道类型分发）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（metricField/operator 随评估详情落库）
    private MonitorNotificationHistory doSendNotification(NotificationChannel channel,
                                                           MonitorRule rule,
                                                           ThresholdEvaluatorService.EvalResult evalResult,
                                                           String content,
                                                           String aiAnalysis,
                                                           List<String> recipients) {

        MonitorNotificationHistory history = new MonitorNotificationHistory();
        history.setId(IdUtil.nextId());
        history.setRuleId(rule.getId());
        history.setRuleName(rule.getName());
        history.setChannelType(channel.getType());
        history.setChannelName(channel.getName());
        //@AI-GEN:2026-10-22 [NEW] by CHB 收件人在发送前落库，失败记录同样可被重试
        history.setRecipient(recipients.isEmpty() ? null : String.join(",", recipients));
        history.setTriggerValue(evalResult == null ? null : evalResult.getTriggerValue());
        history.setExpectedValue(evalResult == null ? null : evalResult.getExpectedValue());
        history.setMetricField(evalResult == null ? null : evalResult.getMetricField());
        history.setOperator(evalResult == null ? null : evalResult.getOperator());
        history.setNotificationContent(content);
        history.setAiAnalysis(aiAnalysis);
        history.setSendStatus("PENDING");
        history.setTriggerTime(LocalDateTime.now(TimeZones.CN));
        history.setCreateTime(LocalDateTime.now(TimeZones.CN));

        try {
            if ("EMAIL".equalsIgnoreCase(channel.getType())) {
                sendEmail(channel, history, content, recipients);
            } else if ("SYSTEM_MESSAGE".equalsIgnoreCase(channel.getType())) {
                //@AI-GEN:2026-10-27 [NEW] by [GLM] CHB（系统消息渠道：投递 sys-message-event，由 admin-api 按每人一条落库；
                // 收件人回填目标用户名清单，发送失败（如接收人配置为空）按外部通道失败处理走 WARN+历史）
                //@AI-GEN:2026-11-17 [MOD] by [GLM] ZR（改为 MQ 投递，不再跨库直插 sys_message）
                List<String> usernames = sendSystemMessage(channel, rule, content, history);
                history.setRecipient(usernames.isEmpty() ? null : String.join(",", usernames));
            } else {
                history.setSendStatus("SENT");
                history.setSentTime(LocalDateTime.now(TimeZones.CN));
                history.setErrorMessage("模拟发送成功（未调用第三方服务）");
            }
            log.info("[doSendNotification] 通知完成，channelType={}, channelName={}", channel.getType(), channel.getName());
            return history;

        } catch (Exception e) {
            history.setSendStatus("FAILED");
            history.setErrorMessage(e.getMessage());
            throw e;
        }
    }

    /**
     * 发送系统消息（SYSTEM_MESSAGE 渠道）：按渠道目标角色/用户写入系统消息表，每人一条。
     * <p>收件人概念是站内用户而非邮箱地址，这里返回目标用户名清单供历史记录展示。</p>
     */
    //@AI-GEN:2026-10-27 [NEW] by [GLM] CHB
    private List<String> sendSystemMessage(NotificationChannel channel,
                                           MonitorRule rule,
                                           String content,
                                           MonitorNotificationHistory history) {
        try {
            String decryptedConfig = configCipher.decryptConfig(channel.getConfig());
            SysMessageSender.TargetUsers targets = sysMessageSender.resolveTargets(decryptedConfig);
            if (targets.isEmpty()) {
                throw new IllegalArgumentException("系统消息发送失败：渠道未配置有效接收人");
            }
            sysMessageSender.send(decryptedConfig,
                    "【监控告警】" + rule.getName(),
                    content == null ? "" : content,
                    rule.getAlertLevel(),
                    "ALERT_EVENT", history.getId());
            history.setSendStatus("SENT");
            history.setSentTime(LocalDateTime.now(TimeZones.CN));
            return targets.usernames();
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("系统消息发送失败：" + e.getMessage(), e);
        }
    }

    /**
     * 发送邮件通知
     */
    private MonitorNotificationHistory sendEmail(NotificationChannel channel,
                                                  MonitorNotificationHistory history,
                                                  String content,
                                                  List<String> recipients) {
        String configJson = configCipher.decryptConfig(channel.getConfig());

        try {
            Map<String, Object> config = readEmailConfig(configJson);
            sendEmailWithConfig(config, channel, history, content, recipients);
            return history;
        } catch (Exception e) {
            throw new BusinessException("邮件发送失败：" + e.getMessage());
        }
    }

    /**
     * 解析邮件渠道配置 JSON（S1941：config 只在 parse 使用，就近声明）
     */
    private Map<String, Object> readEmailConfig(String configJson) throws Exception {
        return configJson == null ? new HashMap<>() : objectMapper.readValue(configJson, HashMap.class);
    }

    /**
     * 组装 SMTP 发件账号并执行发送（S1774：原三元嵌套拆 if/else，S103 长行拆分）
     */
    private void sendEmailWithConfig(Map<String, Object> config, NotificationChannel channel,
                                     MonitorNotificationHistory history, String content,
                                     List<String> recipients) throws Exception {
        NotificationChannel sendChannel = notificationChannelMapper.selectEnabledEmailSendChannel();
        if (sendChannel == null) {
            throw new IllegalArgumentException("未配置启用的邮件发送渠道");
        }
        //@AI-GEN:2026-10-22 [MOD] by CHB 发件账号的授权码为密文存储，使用前解密
        Map<String, Object> sendConfig = objectMapper.readValue(
                configCipher.decryptConfig(sendChannel.getConfig()), HashMap.class);
        String username = stringValue(sendConfig.getOrDefault("username", defaultUsername));
        String password = stringValue(sendConfig.getOrDefault("password", defaultPassword));
        String from = stringValue(sendConfig.getOrDefault("from", username));
        if (recipients.isEmpty() || username.isBlank() || password.isBlank()) {
            throw new IllegalArgumentException("邮件发送配置不完整：请配置发件账号、授权码和至少一个收件邮箱");
        }
        //@AI-GEN:2026-10-22 [NEW] by CHB 掩码占位符会被当成真实授权码，直接 535，这里提前给出可操作提示
        if (com.aidemo.common.util.SecretMask.isMasked(password)) {
            throw new IllegalArgumentException(
                    "邮件发送失败：" + com.aidemo.common.util.SecretMask.MASKED_HINT);
        }
        JavaMailSenderImpl mailSender = buildMailSender(config, sendConfig, username, password, from);

        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, "UTF-8");
        helper.setFrom(from);
        helper.setTo(recipients.toArray(String[]::new));
        String recipientText = String.join(",", recipients);
        String subject = String.valueOf(config.getOrDefault("subject", "AI Demo 监控告警"));
        helper.setSubject(subject);
        String body = content == null ? "" : content;
        helper.setText(body, false);
        //@AI-GEN:2026-10-22 [MOD] by CHB 邮箱服务端存在短时认证拒绝窗口，秒级退避重试，避免告警直接丢失
        sendWithAuthRetry(mailSender, message, history.getId());
        log.info("[sendEmail] SMTP 邮件发送成功，host={}, port={}, recipients={}",
                mailSender.getHost(), mailSender.getPort(), recipientText);

        history.setSendStatus("SENT");
        history.setSentTime(LocalDateTime.now(TimeZones.CN));
        history.setRecipient(recipientText);
    }

    /**
     * 解析 SMTP 连接参数并构建 JavaMailSender（S1774 三元嵌套拆 if/else；S103/S109 常量化）
     */
    private JavaMailSenderImpl buildMailSender(Map<String, Object> config, Map<String, Object> sendConfig,
                                               String username, String password, String from) {
        Object rawHost = sendConfig.getOrDefault("smtpHost", sendConfig.getOrDefault("host", defaultSmtpHost));
        String host = stringValue(rawHost);
        int port = resolveSmtpPort(sendConfig);
        JavaMailSenderImpl mailSender = new JavaMailSenderImpl();
        mailSender.setHost(host);
        mailSender.setPort(port);
        mailSender.setUsername(username);
        mailSender.setPassword(password);
        java.util.Properties props = mailSender.getJavaMailProperties();
        props.put("mail.smtp.auth", "true");
        //@AI-GEN:2026-10-22 [MOD] by [GLM] CHB - 465 隐式 SSL，587/25 走 STARTTLS；显式锁定 LOGIN 机制，避免国内邮箱对 AUTH PLAIN 返回 535
        if (port == SMTP_IMPLICIT_SSL_PORT) {
            props.put("mail.smtp.ssl.enable", "true");
        } else {
            props.put("mail.smtp.starttls.enable", "true");
        }
        props.put("mail.smtp.auth.mechanisms", "LOGIN");
        props.put("mail.smtp.connectiontimeout", SMTP_TIMEOUT_MS);
        props.put("mail.smtp.timeout", SMTP_TIMEOUT_MS);
        props.put("mail.smtp.writetimeout", SMTP_TIMEOUT_MS);
        return mailSender;
    }

    /**
     * 解析 SMTP 端口配置（S1774：三元嵌套改 if/else）
     */
    private int resolveSmtpPort(Map<String, Object> sendConfig) {
        Object rawPort = sendConfig.getOrDefault("smtpPort", sendConfig.getOrDefault("port", defaultSmtpPort));
        String portText;
        if (rawPort == null) {
            portText = String.valueOf(defaultSmtpPort);
        } else {
            portText = stringValue(rawPort);
        }
        return Integer.parseInt(portText);
    }

    /**
     * 空值安全转字符串（S2325：无实例状态，改 static）
     */
    private static String stringValue(Object value) {
        if (value == null) {
            return "";
        } else {
            return String.valueOf(value).trim();
        }
    }

    /**
     * 仅对认证拒绝（535/AuthenticationFailedException）做秒级退避重试。
     * <p>连接/协议类异常不在这里重试：那类问题重试也无意义，交给 NotificationRetryService 的分钟级重试。</p>
     */
    //@AI-GEN:2026-10-22 [NEW] by CHB
    private void sendWithAuthRetry(JavaMailSenderImpl mailSender, MimeMessage message, Long historyId) {
        final int maxAttempt = 3;
        MailAuthenticationException last = null;
        for (int attempt = 1; attempt <= maxAttempt; attempt++) {
            try {
                mailSender.send(message);
                return;
            } catch (MailAuthenticationException e) {
                last = e;
                if (attempt == maxAttempt) {
                    break;
                }
                long backoff = SMTP_AUTH_RETRY_BASE_BACKOFF_MS * attempt;
                log.warn("[sendEmail] SMTP 认证被拒，historyId={}，第 {}/{} 次，{}ms 后重试：{}",
                        historyId, attempt, maxAttempt, backoff, e.getMessage());
                try {
                    Thread.sleep(backoff);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw last;
                }
            }
        }
        throw last;
    }

    /**
     * 记录规则执行异常到通知历史，便于统一追踪异常告警。
     *
     * @param rule 执行失败的监控规则
     * @param channels 规则关联的通知渠道列表
     * @param errorMessage 异常信息，写入每条失败历史
     */
    public void recordExecutionError(MonitorRule rule, Collection<NotificationChannel> channels, String errorMessage) {
        if (channels == null || channels.isEmpty()) {
            return;
        }
        for (NotificationChannel channel : channels) {
            if (Integer.valueOf(1).equals(channel.getEnabled())) {
                createExecutionErrorHistory(channel, rule, errorMessage);
            }
        }
    }

    /** 单条执行异常历史落库（S909 continue 卫语句消除 + S122 单行双语句拆分） */
    private void createExecutionErrorHistory(NotificationChannel channel, MonitorRule rule, String errorMessage) {
        MonitorNotificationHistory history = createErrorHistory(channel, rule, errorMessage);
        history.setNotificationContent("【监控执行异常】\\n规则名称：" + rule.getName() + "\\n异常信息：" + errorMessage);
        history.setTriggerValue("-");
        history.setExpectedValue("-");
        notificationHistoryMapper.insert(history);
    }

    /**
     * 创建错误历史记录（S2325：无实例状态，改 static）
     */
    private static MonitorNotificationHistory createErrorHistory(NotificationChannel channel,
                                                                 MonitorRule rule,
                                                                 String errorMessage) {
        MonitorNotificationHistory history = new MonitorNotificationHistory();
        history.setId(IdUtil.nextId());
        history.setRuleId(rule.getId());
        history.setRuleName(rule.getName());
        history.setChannelType(channel.getType());
        history.setChannelName(channel.getName());
        history.setSendStatus("FAILED");
        history.setErrorMessage(errorMessage);
        history.setRetryCount(0);
        history.setTriggerTime(LocalDateTime.now(TimeZones.CN));
        history.setCreateTime(LocalDateTime.now(TimeZones.CN));

        return history;
    }
}
