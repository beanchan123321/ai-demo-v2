//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 审计操作名规范化：@OperationLog.operation 去英文裸名，统一中文业务描述
//@AI-GEN:2026-10-25 [MOD] by [GLM] CHB（补齐等保操作审计注解）
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S1142/S2325/S1176 行为保持整改
package com.aidemo.api.monitor.controller;

import com.aidemo.common.result.Result;
import com.aidemo.api.monitor.entity.NotificationChannel;
import com.aidemo.api.monitor.mapper.NotificationChannelMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.aidemo.common.annotation.OperationLog;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import jakarta.mail.internet.MimeMessage;

import java.util.LinkedHashMap;
import java.util.Map;

/** 应用内通知 MCP 执行入口：真实调用本服务方法，但不连接第三方供应商。 */
@Slf4j
@RequiredArgsConstructor
@RestController
@RequestMapping("/api/monitor/mcp/notification")
public class McpNotificationController {
    /** 内部令牌校验失败返回的 HTTP 状态码 */
    private static final int INVALID_TOKEN_STATUS = 403;

    private final NotificationChannelMapper channelMapper;
    private final ObjectMapper objectMapper;
    //@AI-GEN:2026-10-22 [NEW] by CHB 渠道凭据加密存储，MCP 发信前解密
    private final com.aidemo.api.monitor.config.ChannelConfigCipher configCipher;

    //@AI-GEN:2026-10-27 [NEW] by [GLM] ZR 等保整改：MCP 通知入口共享密钥（原仅幂等键，内网可达即可发信=开放中继）
    @org.springframework.beans.factory.annotation.Value("${aidemo.mcp.internal-token:}")
    private String internalToken;

    @org.springframework.beans.factory.annotation.Value("${email.smtp-host:smtp.163.com}")
    private String smtpHost;
    @org.springframework.beans.factory.annotation.Value("${email.smtp-port:465}")
    private int smtpPort;
    @org.springframework.beans.factory.annotation.Value("${email.username:}")
    private String username;
    @org.springframework.beans.factory.annotation.Value("${email.password:}")
    private String password;

    /**
     * MCP 邮件通知入口：读取启用的邮箱渠道配置并真实提交 SMTP 发送。
     *
     * @param request 收件人、主题与正文参数
     * @param key 幂等键（X-Idempotency-Key）
     * @param token 内部共享令牌（X-Internal-Token）
     * @return 发送结果（含工具名、幂等键与状态描述）
     */
    @PostMapping("/email")
    @OperationLog(module = "智能监控告警", operation = "发送邮件通知")
    public Result<Map<String, Object>> email(@RequestBody Map<String, Object> request,
                                             @RequestHeader("X-Idempotency-Key") String key,
                                             @RequestHeader(value = "X-Internal-Token",
                                                             required = false) String token) {
        requireInternalToken(token);
        String paramError = validateEmailParams(request);
        if (paramError != null) {
            return Result.error(paramError);
        }
        try {
            return submitEmail(request, key);
        } catch (com.fasterxml.jackson.core.JsonProcessingException
                | jakarta.mail.MessagingException
                | org.springframework.mail.MailException
                | IllegalStateException e) {
            log.error("[MCP email] SMTP 提交失败: {}", e.getMessage(), e);
            return Result.error("邮件发送失败，请检查邮箱服务配置");
            }
        }


    /**
     * 提交 MCP 邮件发送（S1142 拆分：email 方法返回数收敛到 3）
     *
     * @param request 收件人、主题与正文参数
     * @param key     幂等键
     * @return 发送结果
     * @throws com.fasterxml.jackson.core.JsonProcessingException 渠道配置 JSON 解析失败
     * @throws jakarta.mail.MessagingException 邮件组装失败
     */
    //@AI-GEN:2026-11-29 [FIX] by [GLM] CHB
    private Result<Map<String, Object>> submitEmail(Map<String, Object> request, String key)
            throws com.fasterxml.jackson.core.JsonProcessingException, jakarta.mail.MessagingException {
        NotificationChannel channel = channelMapper.selectEnabledEmailSendChannel();
        Map<String, Object> channelConfig;
        if (channel == null || channel.getConfig() == null) {
            channelConfig = new LinkedHashMap<>();
        } else {
            channelConfig = objectMapper.readValue(configCipher.decryptConfig(channel.getConfig()), Map.class);
        }
        String hostFromChannel = text(channelConfig.get("host"), smtpHost);
        String configuredHost = text(channelConfig.get("smtpHost"), hostFromChannel);
        int portFromChannel = integer(channelConfig.get("port"), smtpPort);
        int configuredPort = integer(channelConfig.get("smtpPort"), portFromChannel);
        String configuredUsername = text(channelConfig.get("username"), username);
        String configuredPassword = text(channelConfig.get("password"), password);
        String configError = validateEmailChannelConfig(configuredUsername, configuredPassword);
        if (configError != null) {
            return Result.error(configError);
        }
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(configuredHost);
        sender.setPort(configuredPort);
        sender.setUsername(configuredUsername);
        sender.setPassword(configuredPassword);
        sender.getJavaMailProperties().put("mail.smtp.auth", "true");
        sender.getJavaMailProperties().put("mail.smtp.ssl.enable", "true");
        sender.getJavaMailProperties().put("mail.smtp.connectiontimeout", "10000");
        sender.getJavaMailProperties().put("mail.smtp.timeout", "10000");
        MimeMessage message = sender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, "UTF-8");
        helper.setFrom(text(channelConfig.get("from"), configuredUsername));
        Object recipients = request.get("to");
        if (recipients instanceof java.util.Collection<?> collection) {
            String[] addresses = collection.stream().map(String::valueOf).toArray(String[]::new);
            helper.setTo(addresses);
        } else {
            helper.setTo(String.valueOf(recipients));
        }
        helper.setSubject(String.valueOf(request.get("subject")));
        helper.setText(String.valueOf(request.get("content")), false);
        log.info("[MCP email] 开始提交 SMTP，host={}, port={}, from={}, to={}",
                configuredHost, configuredPort, maskAddress(text(channelConfig.get("from"), configuredUsername)),
                maskRecipients(recipients));
        sender.send(message);
        log.info("[MCP email] SMTP 提交成功，host={}, port={}, to={}",
                configuredHost, configuredPort, maskRecipients(recipients));
        return Result.success(result("send_email", key, "邮件已提交至 SMTP"));
    }

    /** 校验邮件请求参数完整性；返回错误描述或 null（通过） */
    private static String validateEmailParams(Map<String, Object> request) {
        if (!request.containsKey("to") || request.get("subject") == null || request.get("content") == null) {
            return "邮件参数不完整";
        }
        return null;
    }

    /** 校验邮箱渠道账号配置完整性；返回错误描述或 null（通过） */
    private static String validateEmailChannelConfig(String username, String password) {
        if (username.isBlank() || password.isBlank()) {
            return "未配置启用的邮箱渠道账号或授权码";
        }
        return null;
    }

    /**
     * MCP 短信通知入口：仅做参数与内部令牌校验，不连接真实短信供应商。
     *
     * @param request 手机号与模板参数
     * @param key 幂等键（X-Idempotency-Key）
     * @param token 内部共享令牌（X-Internal-Token）
     * @return 校验结果描述
     */
    //@AI-GEN:2026-11-29 [FIX] by [GLM] CHB（Javadoc 上移至注解前，修复方法文档归属）
    @PostMapping("/sms")
    @OperationLog(module = "智能监控告警", operation = "发送短信通知")
    public Result<Map<String, Object>> sms(@RequestBody Map<String, Object> request,
                                           @RequestHeader("X-Idempotency-Key") String key,
                                           @RequestHeader(value = "X-Internal-Token", required = false) String token) {
        requireInternalToken(token);
        if (!request.containsKey("phoneNumbers") || request.get("templateCode") == null) {
            return Result.error("短信参数不完整");
        }
        return Result.success(result("send_sms", key, "内部通知方法已校验；未连接短信供应商"));
    }

    /** 取字符串配置值：空值或空白时回退默认值 */
    private static String text(Object value, String fallback) {
        if (value == null || String.valueOf(value).isBlank()) {
            return fallback;
        }
        return String.valueOf(value).trim();
    }

    /** 邮箱地址脱敏：仅保留首字符与 @ 后域名 */
    private static String maskAddress(String value) {
        if (value == null || !value.contains("@")) {
            return "***";
        }
        int at = value.indexOf('@');
        String prefix;
        if (at <= 1) {
            prefix = "*";
        } else {
            prefix = value.substring(0, 1) + "***";
        }
        return prefix + value.substring(at);
    }

    private String maskRecipients(Object recipients) {
        if (recipients instanceof java.util.Collection<?> collection) {
            return collection.stream().map(String::valueOf).map(McpNotificationController::maskAddress).toList().toString();
        }
        return maskAddress(String.valueOf(recipients));
    }

    /** 配置值转整数：解析失败或空值时回退默认值 */
    private static int integer(Object value, int fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static Map<String, Object> result(String tool, String key, String message) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("simulated", false);
        result.put("deliveredToSmtp", true);
        result.put("tool", tool);
        result.put("idempotencyKey", key);
        result.put("message", message);
        return result;
    }

    /** 内部共享密钥校验：aidemo.mcp.internal-token 未配置时拒绝（fail-closed），防止开放邮件中继 */
    private void requireInternalToken(String token) {
        if (internalToken == null || internalToken.isBlank() || !internalToken.equals(token)) {
            log.warn("[MCP notification] 内部令牌缺失或不匹配，拒绝请求");
            throw new com.aidemo.common.exception.BusinessException(INVALID_TOKEN_STATUS, "invalid internal token");
        }
    }
}
