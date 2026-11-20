//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S1192："%DLQ%" 提取常量
package com.aidemo.api.log.consumer;

/**
 * 日志模块 RocketMQ 主题/消费组常量
 * 统一维护主消费者 group 与死信 "%DLQ%{group}" topic 的映射，
 * 避免多处硬编码字符串漂移（改 group 名时只改这里）。
 * 注：@RocketMQMessageListener 注解属性要求编译期常量，此处的 static final String 拼接可满足。
 */
public final class LogTopics {
    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S1192：死信前缀提取常量
    /** RocketMQ 死信主题前缀（死信主题 = %DLQ% + 消费组名） */
    public static final String DLQ_TOPIC_PREFIX = "%DLQ%";


    /** 用户操作日志主题 */
    public static final String USER_OPERATION_LOG_TOPIC = "user-operation-log";
    /** 用户操作日志消费组 */
    public static final String USER_OPERATION_LOG_GROUP = "user-operation-log-group";
    /** 用户操作日志死信主题（RocketMQ 约定：%DLQ% + 消费组名） */
    public static final String USER_OPERATION_LOG_DLQ_TOPIC = DLQ_TOPIC_PREFIX + USER_OPERATION_LOG_GROUP;

    /** 操作异常日志主题 */
    public static final String OPERATION_EXCEPTION_LOG_TOPIC = "operation-exception-log";
    /** 操作异常日志消费组 */
    public static final String OPERATION_EXCEPTION_LOG_GROUP = "operation-exception-log-group";
    /** 操作异常日志死信主题 */
    public static final String OPERATION_EXCEPTION_LOG_DLQ_TOPIC = DLQ_TOPIC_PREFIX + OPERATION_EXCEPTION_LOG_GROUP;

    /** 越权/访问审计日志主题 */
    public static final String ACCESS_AUDIT_LOG_TOPIC = "access-audit-log";
    /** 越权/访问审计日志消费组 */
    public static final String ACCESS_AUDIT_LOG_GROUP = "access-audit-log-group";
    /** 越权/访问审计日志死信主题 */
    public static final String ACCESS_AUDIT_LOG_DLQ_TOPIC = DLQ_TOPIC_PREFIX + ACCESS_AUDIT_LOG_GROUP;

    private LogTopics() {
    }
}
