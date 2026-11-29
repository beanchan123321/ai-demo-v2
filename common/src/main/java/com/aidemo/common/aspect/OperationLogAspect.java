package com.aidemo.common.aspect;

import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.util.ServletRequestUtil;
import com.aidemo.common.util.ThrowableTextUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Collection;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 操作日志 AOP 切面
 * 拦截 @OperationLog 注解的方法，通过 RocketMQ 发送操作日志和异常日志
 * 仅在 Servlet 环境下加载（WebFlux 网关等无 Servlet API 的环境自动跳过）
 */
@Slf4j
@Aspect
@Component
@ConditionalOnClass(name = "jakarta.servlet.http.HttpServletRequest")
public class OperationLogAspect {

    /** 异常日志已记录标记的 request attribute key */
    public static final String EXCEPTION_LOGGED_ATTR = "EXCEPTION_LOGGED";

    /** 日志事件字段名常量（构建 Map 处多处复用） */
    private static final String KEY_OPERATOR_ID = "operatorId";
    private static final String KEY_OPERATOR_NAME = "operatorName";
    /** 日志字段名：HTTP 方法（4 处复用，S1192 收口） */
    private static final String KEY_HTTP_METHOD = "httpMethod";
    /** 日志字段名：请求 URI（4 处复用，S1192 收口） */
    private static final String KEY_REQUEST_URI = "requestUri";
    /** 请求上下文缺失时 httpMethod/requestUri 的占位值 */
    private static final String VALUE_UNKNOWN = "UNKNOWN";

    /** 完全脱敏的字段名关键词（值替换为 ******） */
    private static final Set<String> FULL_MASK_KEYWORDS = Set.of(
            "password", "secret", "token", "credential", "apikey", "api_key"
    );

    /** 部分脱敏的字段名关键词（保留首尾，中间用 * 替代） */
    private static final Set<String> PARTIAL_MASK_KEYWORDS = Set.of(
            "phone", "mobile", "email", "idcard", "id_card", "bankcard", "bank_card"
    );

    /** 异常消息/日志 payload 截断上限（防日志撑爆） */
    private static final int EXCEPTION_MSG_MAX_CHARS = 1000;
    private static final int PAYLOAD_LOG_MAX_CHARS = 2000;

    /** partialMask 的最短脱敏阈值、占位文本与首尾保留长度 */
    private static final int MASK_THRESHOLD = 4;
    private static final String MASK_ALL = "****";
    private static final String MASK_CHAR = "*";
    private static final int MASK_QUARTER = 4;
    private static final int PREFIX_KEEP_MAX = 3;
    private static final int SUFFIX_KEEP_MAX = 4;

    private final ObjectMapper objectMapper;
    private final RocketMQTemplate rocketMQTemplate;

    public OperationLogAspect(ObjectMapper objectMapper,
                              @Autowired(required = false) RocketMQTemplate rocketMQTemplate) {
        this.objectMapper = objectMapper;
        this.rocketMQTemplate = rocketMQTemplate;
    }

    /**
     * 【等保2.0】审计全覆盖：切点扩展为 方法级 @OperationLog 或 类级 @OperationLog（二选一即可触发）。
     */
    @Around("@annotation(operationLog) || @within(operationLog)")
    public Object around(ProceedingJoinPoint joinPoint, OperationLog operationLog) throws Throwable {
        OperationLog effectiveLog = resolveEffectiveLog(joinPoint, operationLog);
        if (effectiveLog == null) {
            return joinPoint.proceed(); // 无任何注解：不审计，直接放行
        }
        long startTime = System.currentTimeMillis();
        HttpServletRequest request = getHttpServletRequest();
        Map<String, Object> logMessage = buildLogMessage(joinPoint, effectiveLog, request);
        Object result;
        try {
            result = joinPoint.proceed();
            completeSuccessLog(logMessage, request, startTime);
            sendLogMessage(logMessage);
        } catch (Throwable e) {
            recordFailureLog(joinPoint, operationLog, request, logMessage, startTime, e);
            throw e;
        }
        return result;
    }

    /**
     * 类级注解回退：|| 双分支切点可能绑定 null，统一反射解析（方法优先、类兜底）
     * 解析先于首个解引用执行：登录等未标注方法若先解引用会触发 NPE。
     */
    private OperationLog resolveEffectiveLog(ProceedingJoinPoint joinPoint, OperationLog operationLog) {
        OperationLog effectiveLog = operationLog;
        if (effectiveLog != null || joinPoint.getTarget() == null) {
            return effectiveLog;
        }
        org.aspectj.lang.reflect.MethodSignature sig =
                (org.aspectj.lang.reflect.MethodSignature) joinPoint.getSignature();
        effectiveLog = sig.getMethod().getAnnotation(OperationLog.class);
        if (effectiveLog == null) {
            effectiveLog = joinPoint.getTarget().getClass().getAnnotation(OperationLog.class);
        }
        return effectiveLog;
    }

    /** 构建基础日志事件（模块/操作/HTTP 上下文/操作人/请求参数/IP/requestId） */
    private Map<String, Object> buildLogMessage(ProceedingJoinPoint joinPoint, OperationLog effectiveLog,
                                                HttpServletRequest request) {
        Map<String, Object> logMessage = new HashMap<>();
        logMessage.put("module", effectiveLog.module());
        logMessage.put("operation", effectiveLog.operation());
        logMessage.put("description", effectiveLog.description());
        if (request != null) {
            logMessage.put(KEY_HTTP_METHOD, request.getMethod());
            logMessage.put(KEY_REQUEST_URI, request.getRequestURI());
        } else {
            logMessage.put(KEY_HTTP_METHOD, VALUE_UNKNOWN);
            logMessage.put(KEY_REQUEST_URI, VALUE_UNKNOWN);
        }
        logMessage.put("requestParams", getParamsJson(joinPoint));
        // 先尝试从请求头获取操作人信息（网关设置）；登录等白名单接口后续会从 request attribute 覆盖
        Long opId = ServletRequestUtil.getOperatorId(request);
        String opName = ServletRequestUtil.getOperatorName(request);
        // 服务间内部调用（无网关注入身份）操作人回退为"系统"，避免审计记录操作人为空
        if (opName == null || opName.isBlank()) {
            opName = "系统";
        }
        logMessage.put(KEY_OPERATOR_ID, opId);
        logMessage.put(KEY_OPERATOR_NAME, opName);
        logMessage.put("ip", ServletRequestUtil.getClientIp(request));
        // SEC-018/N5：透传网关请求 ID，服务侧审计与网关访问审计可按同一 requestId 串链
        logMessage.put("requestId", ServletRequestUtil.getRequestId(request));
        return logMessage;
    }

    /** 成功路径收尾：耗时/状态/空错误信息，再叠加 request attribute 操作人覆盖 */
    private void completeSuccessLog(Map<String, Object> logMessage, HttpServletRequest request, long startTime) {
        long executionTime = System.currentTimeMillis() - startTime;
        logMessage.put("executionTime", executionTime);
        logMessage.put("status", 1);
        logMessage.put("errorMsg", "");
        applyAttributeOperatorOverrides(request, logMessage);
    }

    /**
     * 方法执行后，尝试从 request attribute 获取操作人信息（覆盖网关未设置的场景，如登录接口）
     */
    private void applyAttributeOperatorOverrides(HttpServletRequest request, Map<String, Object> logMessage) {
        if (request == null) {
            return;
        }
        Object attrName = request.getAttribute("X-Operator-Name");
        Object attrId = request.getAttribute("X-Operator-Id");
        if (attrName instanceof String && !((String) attrName).isEmpty()) {
            logMessage.put(KEY_OPERATOR_NAME, attrName);
        }
        if (attrId != null) {
            putParsedOperatorId(logMessage, attrId);
        }
    }

    /** attribute 里的操作人 ID 解析为 Long 后覆盖；参数非数字标量时保持原值 */
    private static void putParsedOperatorId(Map<String, Object> logMessage, Object attrId) {
        try {
            logMessage.put(KEY_OPERATOR_ID, Long.parseLong(attrId.toString()));
        } catch (NumberFormatException ignored) { /* 参数非数字标量，按普通值脱敏，无需上报 */ }
    }

    /**
     * 失败路径：记录 status=0 操作日志；非业务异常再上报异常日志并标记 EXCEPTION_LOGGED
     * （异常本身由调用方原样重抛）
     */
    private void recordFailureLog(ProceedingJoinPoint joinPoint, OperationLog operationLog,
                                  HttpServletRequest request, Map<String, Object> logMessage,
                                  long startTime, Throwable e) {
        long executionTime = System.currentTimeMillis() - startTime;
        logMessage.put("executionTime", executionTime);
        logMessage.put("status", 0);
        logMessage.put("errorMsg", ThrowableTextUtil.truncate(e.getMessage(), EXCEPTION_MSG_MAX_CHARS));

        // 异常也记录操作日志
        sendLogMessage(logMessage);

        // 发送操作异常日志到 operation-exception-log 主题。
        // BusinessException 是业务规则主动拒绝（如"审批已处理"），属于预期结果，
        // 只保留上面的操作日志（status=0）用于审计，不再当成「未捕获异常」上报，
        // 否则异常日志管道会被业务拒绝刷满。
        boolean exceptionLogSent = false;
        if (!(e instanceof com.aidemo.common.exception.BusinessException)) {
            exceptionLogSent = sendExceptionLogMessage(operationLog, e, request, joinPoint);
        }

        // 仅在异常日志已提交发送时标记，发送端不可用时允许全局处理器补发
        if (exceptionLogSent && request != null) {
            request.setAttribute(EXCEPTION_LOGGED_ATTR, true);
        }
    }

    /**
     * 发送操作异常日志消息到 RocketMQ
     */
    private boolean sendExceptionLogMessage(OperationLog operationLog, Throwable e,
                                          HttpServletRequest request, ProceedingJoinPoint joinPoint) {
        if (rocketMQTemplate == null) {
            log.warn("RocketMQTemplate not available, exception log cannot be sent");
            return false;
        }
        try {
            Map<String, Object> msg = new HashMap<>();
            // 业务级消息ID：消费端据此做幂等去重（RocketMQ at-least-once 语义下防重复入库）
            msg.put("messageId", UUID.randomUUID().toString());
            msg.put("module", operationLog.module());
            msg.put("operation", operationLog.operation());
            msg.put("description", operationLog.description());
            if (request != null) {
                msg.put(KEY_HTTP_METHOD, request.getMethod());
                msg.put(KEY_REQUEST_URI, request.getRequestURI());
            } else {
                msg.put(KEY_HTTP_METHOD, VALUE_UNKNOWN);
                msg.put(KEY_REQUEST_URI, VALUE_UNKNOWN);
            }
            msg.put("requestParams", getParamsJson(joinPoint));
            msg.put("exceptionType", e.getClass().getName());
            msg.put("exceptionMessage", ThrowableTextUtil.truncate(e.getMessage(), EXCEPTION_MSG_MAX_CHARS));
            msg.put("stackTrace", ThrowableTextUtil.toStackTrace(e));
            msg.put(KEY_OPERATOR_ID, ServletRequestUtil.getOperatorId(request));
            msg.put(KEY_OPERATOR_NAME, ServletRequestUtil.getOperatorName(request));
            msg.put("ip", ServletRequestUtil.getClientIp(request));
            // SEC-018/N5：异常日志同样携带 requestId，与操作日志/网关访问审计串链
            msg.put("requestId", ServletRequestUtil.getRequestId(request));

            String messageJson = objectMapper.writeValueAsString(msg);
            rocketMQTemplate.asyncSend("operation-exception-log",
                    MessageBuilder.withPayload(messageJson).build(),
                    new org.apache.rocketmq.client.producer.SendCallback() {
                        @Override
                        public void onSuccess(org.apache.rocketmq.client.producer.SendResult sendResult) {
                            log.info("操作异常日志发送成功: msgId={}", sendResult.getMsgId());
                        }

                        @Override
                        public void onException(Throwable ex) {
                            // 异常日志价值高，失败时保留完整 payload 便于人工恢复
                            log.error("操作异常日志发送失败, 消息可能丢失, 可凭 payload 恢复: {}, error={}",
                                    ThrowableTextUtil.truncate(messageJson, PAYLOAD_LOG_MAX_CHARS), ex.getMessage());
                        }
                    });
            return true;
        } catch (Exception ex) {
            log.warn("记录操作异常日志失败: {}", ex.getMessage(), ex);
            return false;
        }
    }

    /**
     * 发送日志消息到 RocketMQ
     */
    private void sendLogMessage(Map<String, Object> logMessage) {
        if (rocketMQTemplate == null) {
            log.debug("RocketMQTemplate not available, skip sending operation log");
            return;
        }
        try {
            // 业务级消息ID：消费端据此做幂等去重（RocketMQ at-least-once 语义下防重复入库）
            logMessage.put("messageId", UUID.randomUUID().toString());
            String messageJson = objectMapper.writeValueAsString(logMessage);
            rocketMQTemplate.asyncSend("user-operation-log",
                    MessageBuilder.withPayload(messageJson).build(),
                    new org.apache.rocketmq.client.producer.SendCallback() {
                        @Override
                        public void onSuccess(org.apache.rocketmq.client.producer.SendResult sendResult) {
                            log.debug("操作日志发送成功: msgId={}", sendResult.getMsgId());
                        }

                        @Override
                        public void onException(Throwable e) {
                            // 携带原始 payload 便于 broker 故障期间人工恢复，不静默丢失
                            log.error("操作日志发送失败, 消息可能丢失, 可凭 payload 恢复: {}, error={}",
                                    ThrowableTextUtil.truncate(messageJson, PAYLOAD_LOG_MAX_CHARS), e.getMessage());
                        }
                    });
        } catch (Exception e) {
            log.warn("记录操作日志失败: {}", e.getMessage(), e);
        }
    }

    private HttpServletRequest getHttpServletRequest() {
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attributes != null) {
            return attributes.getRequest();
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private String getParamsJson(ProceedingJoinPoint joinPoint) {
        try {
            MethodSignature signature = (MethodSignature) joinPoint.getSignature();
            String[] paramNames = signature.getParameterNames();
            Object[] paramValues = joinPoint.getArgs();
            if (paramNames == null || paramValues == null) {
                return "";
            }
            Map<String, Object> params = new HashMap<>();
            for (int i = 0; i < paramNames.length; i++) {
                // 排除 HttpServletRequest/Response 等 Servlet 对象
                if (paramValues[i] != null && !(paramValues[i] instanceof jakarta.servlet.ServletRequest
                        || paramValues[i] instanceof jakarta.servlet.ServletResponse)) {
                    params.put(paramNames[i], paramValues[i]);
                }
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> genericMap = objectMapper.convertValue(params, Map.class);
            Map<String, Object> desensitized = desensitizeMap(genericMap);
            // 清洗用户输入中的换行符，防伪造日志行
            return sanitizeCrlf(objectMapper.writeValueAsString(desensitized));
        } catch (Exception e) {
            log.warn("请求参数序列化脱敏失败，审计参数记空", e);
            return "{}";
        }
    }

    /** 清洗日志文本中的 CR/LF（防用户输入伪造日志行） */
    private static String sanitizeCrlf(String s) {
        if (s == null) {
            return null;
        }
        return s.replace("\r", "\\r").replace("\n", "\\n");
    }

    /**
     * 递归脱敏 Map 中的敏感字段
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> desensitizeMap(Map<String, Object> map) {
        Map<String, Object> result = new HashMap<>();
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            result.put(entry.getKey(), desensitizeValue(entry.getKey(), entry.getValue()));
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private Object desensitizeValue(String fieldName, Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Map<?, ?> nestedMap) {
            Map<String, Object> normalized = new HashMap<>();
            nestedMap.forEach((key, nestedValue) -> normalized.put(String.valueOf(key), nestedValue));
            return desensitizeMap(normalized);
        }
        if (value instanceof Collection<?> collection) {
            return collection.stream().map(item -> desensitizeValue(fieldName, item)).toList();
        }
        if (value.getClass().isArray()) {
            int length = java.lang.reflect.Array.getLength(value);
            java.util.List<Object> items = new java.util.ArrayList<>(length);
            for (int i = 0; i < length; i++) {
                items.add(desensitizeValue(fieldName, java.lang.reflect.Array.get(value, i)));
            }
            return items;
        }
        if (value instanceof String stringValue) {
            return maskField(fieldName, stringValue);
        }
        return desensitizeComplexValue(fieldName, value);
    }

    /**
     * 复杂值（非 String/原始类型/Number/Boolean/Enum）转 Map 后递归脱敏。
     * 抽取自 desensitizeValue 以收口 Sonar S1541（圈复杂度 11→主方法 6 + 辅助 2）。
     */
    private Object desensitizeComplexValue(String fieldName, Object value) {
        if (value.getClass().isPrimitive() || value instanceof Number
                || value instanceof Boolean || value instanceof Enum<?>) {
            return value;
        }
        try {
            Map<String, Object> bean = objectMapper.convertValue(value, Map.class);
            return desensitizeMap(bean);
        } catch (IllegalArgumentException e) {
            log.warn("非 Bean 类型反序列化失败，按原始值脱敏（字段: {}）", fieldName, e);
            return value;
        }
    }

    /**
     * 根据字段名决定脱敏策略
     */
    private Object maskField(String fieldName, String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        String lowerField = fieldName.toLowerCase(Locale.ROOT);

        // 完全脱敏：密码、密钥等
        for (String keyword : FULL_MASK_KEYWORDS) {
            if (lowerField.contains(keyword)) {
                return "******";
            }
        }

        // 部分脱敏：手机号、邮箱等
        for (String keyword : PARTIAL_MASK_KEYWORDS) {
            if (lowerField.contains(keyword)) {
                return partialMask(value);
            }
        }

        return value;
    }

    /**
     * 部分脱敏：保留首尾字符，中间用 * 替代
     */
    private static String partialMask(String value) {
        if (value == null || value.length() <= MASK_THRESHOLD) {
            return MASK_ALL;
        }
        int len = value.length();
        int prefixLen = Math.min(PREFIX_KEEP_MAX, len / MASK_QUARTER);
        int suffixLen = Math.min(SUFFIX_KEEP_MAX, len / MASK_QUARTER);
        int maskLen = len - prefixLen - suffixLen;
        return value.substring(0, prefixLen)
                + MASK_CHAR.repeat(Math.max(maskLen, 1))
                + value.substring(len - suffixLen);
    }

}
