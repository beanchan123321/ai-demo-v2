//@AI-GEN:2026-11-29 [NEW] by [GLM] CHB ADV-152 Sonar：S1200 通知失败判定与根因描述下沉（NotificationService 拆分新增类）
package com.aidemo.api.monitor.support;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;

/**
 * 通知发送失败判定与根因描述（从 NotificationService 抽出的无状态支持工具）。
 * <p>拆分目的（ADV-152 Sonar 整改）：isExternalChannelFailure 判定与 describeFailure
 * 展开异常链均为无实例状态的工具方法，独立成类后 NotificationService 不再因承载
 * 邮件/系统消息两类投递逻辑而过载（S1200 依赖收敛的一部分），静态调用也避免
 * 实例间误用。</p>
 */
public final class NotificationFailures {

    /** 展开异常链的最大深度（S109 常量化，原字面量 6） */
    private static final int MAX_CAUSE_CHAIN_DEPTH = 6;

    /** 失败根因描述的最大长度（S109 常量化，原字面量 800） */
    private static final int MAX_ROOT_CAUSE_LENGTH = 800;

    /** 外部通道侧失败的关键词（S1067：布尔与表达式收敛为私有辅助判定） */
    private static final String[] EXTERNAL_FAILURE_KEYWORDS = {
        "邮件发送失败", "短信发送失败", "authentication failed", "535",
        "未配置启用", "配置不完整", "掩码占位符", "mail server connection failed"
    };

    private NotificationFailures() {
    }

    /**
     * 展开异常链，保留底层真实原因（例如 SMTP 的 535 响应），避免只留下一句 "Authentication failed"
     */
    //@AI-GEN:2026-10-22 [NEW] by CHB
    public static String describeFailure(Throwable e) {
        StringBuilder sb = new StringBuilder();
        Throwable current = e;
        int guard = 0;
        while (current != null && guard < MAX_CAUSE_CHAIN_DEPTH) {
            String msg = causeMessage(current);
            if (sb.indexOf(msg) < 0) {
                if (sb.length() > 0) {
                    sb.append(" <- ");
                }
                sb.append(msg);
            }
            current = current.getCause();
            guard++;
        }
        if (sb.length() > MAX_ROOT_CAUSE_LENGTH) {
            return sb.substring(0, MAX_ROOT_CAUSE_LENGTH);
        }
        return sb.toString();
    }

    /** 单层异常消息：空消息回退为异常类名（S881 自增运算符拆出独立语句） */
    private static String causeMessage(Throwable current) {
        String msg = current.getMessage();
        if (msg == null || msg.isBlank()) {
            return current.getClass().getSimpleName();
        }
        return msg;
    }

    /**
     * 判断是否为外部通道侧失败（认证被拒、连接超时、配置缺失等），这类失败是业务结果而非系统缺陷。
     */
    //@AI-GEN:2026-10-22 [NEW] by CHB
    public static boolean isExternalChannelFailure(Throwable e) {
        Throwable current = e;
        int guard = 0;
        while (current != null && guard < MAX_CAUSE_CHAIN_DEPTH) {
            if (isExternalFailureType(current)) {
                return true;
            }
            if (hasExternalFailureKeyword(current.getMessage())) {
                return true;
            }
            current = current.getCause();
            guard++;
        }
        return false;
    }

    /** 异常消息是否命中外部失败关键词（S1541 圈复杂度：关键词数组化消除链式条件） */
    private static boolean hasExternalFailureKeyword(String message) {
        if (message == null) {
            return false;
        }
        String lower = message.toLowerCase();
        for (String keyword : EXTERNAL_FAILURE_KEYWORDS) {
            if (lower.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    /** S1067：异常类型外部通道判定分段——邮件/消息层类，其余网络异常类兜底 */
    private static boolean isExternalFailureType(Throwable current) {
        return isExternalMailOrMessagingFailure(current) || isExternalNetworkFailure(current);
    }

    /** 邮件发送与消息层异常（SMTP/Jakarta Mail） */
    private static boolean isExternalMailOrMessagingFailure(Throwable current) {
        return current instanceof org.springframework.mail.MailException
                || current instanceof jakarta.mail.MessagingException;
    }

    /** 网络层异常（连接超时/连接拒绝/域名解析失败） */
    private static boolean isExternalNetworkFailure(Throwable current) {
        return current instanceof SocketTimeoutException
                || current instanceof ConnectException
                || current instanceof UnknownHostException;
    }
}
