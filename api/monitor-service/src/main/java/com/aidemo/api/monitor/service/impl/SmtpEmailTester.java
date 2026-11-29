//@AI-GEN:2026-11-29 [NEW] by [GLM] CHB ADV-152 Sonar 存量修复：从 NotificationChannelServiceImpl 抽出
// SMTP 邮箱测试逻辑（Session/Transport/掩码校验/退避重试），降低 S1200 类耦合
package com.aidemo.api.monitor.service.impl;

import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.SecretMask;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Pattern;

/**
 * SMTP 邮箱渠道测试器（SEND 真连接 / RECEIVE 地址校验）。
 * 判定顺序与提示文案保持 NotificationChannelServiceImpl 原实现不变。
 */
@Slf4j
final class SmtpEmailTester {

    /** SMTP 连接/读/写超时（毫秒） */
    private static final String SMTP_TIMEOUT_MS = "10000";
    /** SMTP 隐式 SSL 端口（465），其余端口走 STARTTLS */
    private static final int SMTP_IMPLICIT_SSL_PORT = 465;
    /** SMTP 默认端口（配置缺省时） */
    private static final String DEFAULT_SMTP_PORT = "465";
    /** SMTP 认证被拒最大尝试次数（1s/2s 退避） */
    private static final int SMTP_AUTH_MAX_ATTEMPTS = 3;
    /** SMTP 认证退避基数（毫秒）：第 n 次失败后等待 n × 基数 */
    private static final long SMTP_RETRY_BACKOFF_BASE_MS = 1000L;
    /** RECEIVE 角色收件地址分隔（逗号/分号/换行） */
    private static final Pattern RECIPIENT_SPLIT = Pattern.compile("[,;\\n]+");

    private SmtpEmailTester() {
    }

    /** 判定 SEND/RECEIVE 角色：显式 channelRole=SEND，或未配置角色但带 smtpHost */
    static boolean isSendRole(Map<String, Object> cfg) {
        return "SEND".equalsIgnoreCase(String.valueOf(cfg.get("channelRole")))
                || (cfg.get("channelRole") == null && cfg.containsKey("smtpHost"));
    }

    /**
     * 发送角色（SEND）邮箱测试：SMTP 真连接，认证被拒按 1s/2s 退避重试最多 3 次；
     * 协议类 MessagingException 抛回调用方统一提示。
     */
    static String testEmailSend(Map<String, Object> cfg) throws MessagingException {
        String host = String.valueOf(cfg.getOrDefault("smtpHost", ""));
        int port = Integer.parseInt(String.valueOf(cfg.getOrDefault("smtpPort", DEFAULT_SMTP_PORT)));
        String username = String.valueOf(cfg.getOrDefault("username", ""));
        String password = String.valueOf(cfg.getOrDefault("password", ""));
        if (host.isBlank() || username.isBlank() || password.isBlank()) {
            throw new BusinessException("SMTP 配置不完整（smtpHost/username/password）");
        }
        // 掩码占位符会被当成真实授权码，直接 535，这里提前给出可操作提示
        if (SecretMask.isMasked(password)) {
            throw new BusinessException("SMTP 认证无法进行：" + SecretMask.MASKED_HINT);
        }
        Session session = buildSmtpSession(port);
        // 163 等服务端对 SMTP 认证存在随机降权（实测同凭据同 IP 成功率约 60%，且与客户端无关），
        // 认证被拒时按 1s/2s 退避重试，最多 3 次；根治需改用商用发信通道，个人邮箱不适合承担告警投递
        AuthenticationFailedException authError = null;
        int attempt = 1;
        while (attempt <= SMTP_AUTH_MAX_ATTEMPTS) {
            try {
                connect(session, host, port, username, password);
                return "SMTP 连接成功：" + host + ":" + port;
            } catch (AuthenticationFailedException e) {
                authError = e;
                log.warn("[testEmail] SMTP 认证被拒，第 {}/{} 次，host={}, port={}, cause={}",
                        attempt, SMTP_AUTH_MAX_ATTEMPTS, host, port, e.getMessage());
                if (attempt < SMTP_AUTH_MAX_ATTEMPTS) {
                    sleepQuietly(SMTP_RETRY_BACKOFF_BASE_MS * attempt);
                }
            }
            attempt++;
        }
        // 535 只抛原始报文无法定位，补充可操作的排查路径
        throw new BusinessException(smtpAuthHint(host, port, username, authError));
    }

    /**
     * 接收角色（RECEIVE）邮箱测试：校验收件地址格式；
     * AddressException（MessagingException 子类）抛回调用方统一提示（与原实现一致）。
     */
    static String testEmailReceive(Map<String, Object> cfg) throws MessagingException {
        Object recipientsValue = cfg.getOrDefault("toEmails", cfg.get("toEmail"));
        List<String> recipients = new ArrayList<>();
        if (recipientsValue instanceof List<?> list) {
            list.forEach(item -> recipients.add(String.valueOf(item)));
        } else {
            if (recipientsValue != null) {
                collectRecipientTokens(String.valueOf(recipientsValue), recipients);
            }
        }
        if (recipients.isEmpty()) {
            throw new BusinessException("未配置收件邮箱");
        }
        for (String addr : recipients) {
            InternetAddress emailAddr = new InternetAddress(addr);
            emailAddr.validate();
        }
        return "收件地址格式校验通过：" + String.join(", ", recipients);
    }

    /** 按分隔符（逗号/分号/换行）拆分收件地址并去空白（与原 split 正则语义一致） */
    private static void collectRecipientTokens(String raw, List<String> recipients) {
        for (String item : RECIPIENT_SPLIT.split(raw)) {
            if (!item.isBlank()) {
                recipients.add(item.trim());
            }
        }
    }

    /** SMTP 会话与超时参数（465 走隐式 SSL，587/25 走 STARTTLS，显式 LOGIN + 连接/读/写超时） */
    static Session buildSmtpSession(int port) {
        Properties props = new Properties();
        props.put("mail.smtp.auth", "true");
        if (port == SMTP_IMPLICIT_SSL_PORT) {
            props.put("mail.smtp.ssl.enable", "true");
        } else {
            props.put("mail.smtp.starttls.enable", "true");
        }
        props.put("mail.smtp.auth.mechanisms", "LOGIN");
        props.put("mail.smtp.connectiontimeout", SMTP_TIMEOUT_MS);
        props.put("mail.smtp.timeout", SMTP_TIMEOUT_MS);
        props.put("mail.smtp.writetimeout", SMTP_TIMEOUT_MS);
        return Session.getInstance(props);
    }

    /** 打开 SMTP Transport 并连接（try-with-resources 关闭放在本方法内，认证失败由调用方捕获重试） */
    static void connect(Session session, String host, int port, String username, String password)
            throws MessagingException {
        try (Transport transport = session.getTransport("smtp")) {
            transport.connect(host, port, username, password);
        }
    }

    /** SMTP 认证失败（535）的可操作提示 */
    static String smtpAuthHint(String host, int port, String username, Exception e) {
        String causeText = "未知原因";
        if (e != null) {
            causeText = e.getMessage();
        }
        return "SMTP 认证失败：" + causeText
                + "。请依次确认："
                + "① 用户名必须是完整邮箱地址（当前=" + username + "）；"
                + "② 密码必须是邮箱客户端授权码，不是网页登录密码；"
                + "③ " + host + ":" + port + " 已在邮箱设置中开启 SMTP 服务，且授权码未被重置；"
                + "④ 163/QQ 等服务端对短时间内的高频认证有风控，会连续返回 535，间隔数十秒后重试通常自动恢复。";
    }

    /** 退避等待，被中断时恢复中断标记并立即返回 */
    static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }
}
