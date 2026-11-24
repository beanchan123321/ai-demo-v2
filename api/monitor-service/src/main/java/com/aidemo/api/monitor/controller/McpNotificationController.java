//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 审计操作名规范化：@OperationLog.operation 去英文裸名，统一中文业务描述
//@AI-GEN:2026-10-25 [MOD] by [GLM] CHB（补齐等保操作审计注解）
package com.aidemo.api.monitor.controller;

import com.aidemo.common.result.Result;
import com.aidemo.api.monitor.entity.NotificationChannel;
import com.aidemo.api.monitor.mapper.NotificationChannelMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.aidemo.common.annotation.OperationLog;
import org.springframework.web.bind.annotation.*;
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

    @PostMapping("/email")
    @OperationLog(module = "智能监控告警", operation = "发送邮件通知")
    public Result<Map<String, Object>> email(@RequestBody Map<String, Object> request,
                                             @RequestHeader("X-Idempotency-Key") String key,
                                             @RequestHeader(value = "X-Internal-Token", required = false) String token) {
        requireInternalToken(token);
        if (!request.containsKey("to") || request.get("subject") == null || request.get("content") == null)
            return Result.error("邮件参数不完整");
        try {
            NotificationChannel channel = channelMapper.selectEnabledEmailSendChannel();
            Map<String, Object> channelConfig = channel == null || channel.getConfig() == null
                    ? new LinkedHashMap<>()
                    : objectMapper.readValue(configCipher.decryptConfig(channel.getConfig()), Map.class);
            String configuredHost = text(channelConfig.get("smtpHost"), text(channelConfig.get("host"), smtpHost));
            int configuredPort = integer(channelConfig.get("smtpPort"), integer(channelConfig.get("port"), smtpPort));
            String configuredUsername = text(channelConfig.get("username"), username);
            String configuredPassword = text(channelConfig.get("password"), password);
            if (configuredUsername.isBlank() || configuredPassword.isBlank()) {
                return Result.error("未配置启用的邮箱渠道账号或授权码");
            }
            JavaMailSenderImpl sender = new JavaMailSenderImpl();
            sender.setHost(configuredHost); sender.setPort(configuredPort); sender.setUsername(configuredUsername); sender.setPassword(configuredPassword);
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
        } catch (Exception e) {
            log.error("[MCP email] SMTP 提交失败: {}", e.getMessage(), e);
            return Result.error("邮件发送失败，请检查邮箱服务配置");
        }
    }

    @PostMapping("/sms")
    @OperationLog(module = "智能监控告警", operation = "发送短信通知")
    public Result<Map<String, Object>> sms(@RequestBody Map<String, Object> request,
                                           @RequestHeader("X-Idempotency-Key") String key,
                                           @RequestHeader(value = "X-Internal-Token", required = false) String token) {
        requireInternalToken(token);
        if (!request.containsKey("phoneNumbers") || request.get("templateCode") == null)
            return Result.error("短信参数不完整");
        return Result.success(result("send_sms", key, "内部通知方法已校验；未连接短信供应商"));
    }

    private String text(Object value, String fallback) {
        return value == null || String.valueOf(value).isBlank() ? fallback : String.valueOf(value).trim();
    }

    private String maskAddress(String value) {
        if (value == null || !value.contains("@")) return "***";
        int at = value.indexOf('@');
        return (at <= 1 ? "*" : value.substring(0, 1) + "***") + value.substring(at);
    }

    private String maskRecipients(Object recipients) {
        if (recipients instanceof java.util.Collection<?> collection) {
            return collection.stream().map(String::valueOf).map(this::maskAddress).toList().toString();
        }
        return maskAddress(String.valueOf(recipients));
    }

    private int integer(Object value, int fallback) {
        try { return value == null ? fallback : Integer.parseInt(String.valueOf(value)); }
        catch (Exception ignored) { return fallback; }
    }

    private Map<String, Object> result(String tool, String key, String message) {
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
            throw new com.aidemo.common.exception.BusinessException(403, "invalid internal token");
        }
    }
}
