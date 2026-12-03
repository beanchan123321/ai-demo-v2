package com.aidemo.common.aspect;

import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.util.ServletRequestUtil;
import com.aidemo.common.util.ThrowableTextUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 操作日志 AOP 切面（源头单写收口）
 * 拦截 @OperationLog 注解的方法，补齐等保审计最小字段超集并统一脱敏后，通过 RocketMQ 发送至 user-operation-log 主题。
 * 仅在 Servlet 环境下加载（WebFlux 网关等无 Servlet API 的环境自动跳过）。
 */
@Slf4j
@Aspect
@Component
@ConditionalOnClass(name = "jakarta.servlet.http.HttpServletRequest")
public class OperationLogAspect {

    /** 异常日志已记录标记的 request attribute key */
    public static final String EXCEPTION_LOGGED_ATTR = "EXCEPTION_LOGGED";

    private static final String KEY_OPERATOR_ID = "operatorId";
    private static final String KEY_OPERATOR_NAME = "operatorName";
    private static final String KEY_HTTP_METHOD = "httpMethod";
    private static final String KEY_REQUEST_URI = "requestUri";
    private static final String VALUE_UNKNOWN = "UNKNOWN";

    private static final String RISK_LOW = "LOW";
    private static final String RISK_MEDIUM = "MEDIUM";
    private static final String RISK_HIGH = "HIGH";

    /** 完全脱敏的字段名关键词（值替换为 ******） */
    private static final Set<String> FULL_MASK_KEYWORDS = Set.of(
            "password", "secret", "token", "credential", "apikey", "api_key",
            "totp", "otp", "privatekey", "private_key", "accesskey", "access_key"
    );

    /** 部分脱敏的字段名关键词（保留首尾，中间用 * 替代） */
    private static final Set<String> PARTIAL_MASK_KEYWORDS = Set.of(
            "phone", "mobile", "email", "idcard", "id_card", "bankcard", "bank_card"
    );

    /** 安全关键模块：非只读操作默认标记 is_audit=1 */
    private static final Set<String> SECURITY_MODULES = Set.of(
            "用户管理", "角色管理", "角色组管理", "权限管理", "菜单管理", "部门管理", "组织管理", "系统配置", "认证"
    );

    /** 模块到标准 resourceType 映射 */
    private static final Map<String, String> MODULE_RESOURCE_TYPE = Map.ofEntries(
            Map.entry("用户管理", "SYS_USER"),
            Map.entry("角色管理", "SYS_ROLE"),
            Map.entry("角色组管理", "SYS_ROLE_GROUP"),
            Map.entry("权限管理", "SYS_PERMISSION"),
            Map.entry("菜单管理", "SYS_MENU"),
            Map.entry("部门管理", "SYS_DEPT"),
            Map.entry("组织管理", "SYS_DEPT"),
            Map.entry("系统配置", "SYS_CONFIG"),
            Map.entry("认证", "SYS_AUTH"),
            Map.entry("微应用管理", "SYS_MICRO_APP"),
            Map.entry("日志管理", "SYS_LOG")
    );

    /** 提取 resourceId 时按优先级尝试的参数键 */
    private static final List<String> RESOURCE_ID_KEYS = List.of(
            "id", "userId", "roleId", "roleGroupId", "deptId", "menuId", "permissionId", "configKey", "ids"
    );

    private static final int EXCEPTION_MSG_MAX_CHARS = 1000;
    private static final int PAYLOAD_LOG_MAX_CHARS = 2000;
    private static final int SNAPSHOT_MAX_CHARS = 4000;
    private static final int RESOURCE_ID_MAX_CHARS = 64;
    private static final int TRACE_ID_MAX_CHARS = 64;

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

    @Around("@annotation(operationLog) || @within(operationLog)")
    public Object around(ProceedingJoinPoint joinPoint, OperationLog operationLog) throws Throwable {
        OperationLog effectiveLog = resolveEffectiveLog(joinPoint, operationLog);
        if (effectiveLog == null) {
            return joinPoint.proceed();
        }
        long startTime = System.currentTimeMillis();
        HttpServletRequest request = getHttpServletRequest();
        Map<String, Object> desensitizedParams = extractDesensitizedParams(joinPoint);
        Map<String, Object> logMessage = buildLogMessage(effectiveLog, request, desensitizedParams);
        try {
            Object result = joinPoint.proceed();
            enrichContextAndAudit(logMessage, effectiveLog, desensitizedParams);
            completeSuccessLog(logMessage, request, startTime);
            sendLogMessage(logMessage);
            return result;
        } catch (Throwable e) {
            enrichContextAndAudit(logMessage, effectiveLog, desensitizedParams);
            recordFailureLog(joinPoint, effectiveLog, request, logMessage, startTime, e);
            throw e;
        } finally {
            OperationLogContext.clear();
        }
    }

    private OperationLog resolveEffectiveLog(ProceedingJoinPoint joinPoint, OperationLog operationLog) {
        if (joinPoint.getSignature() instanceof MethodSignature sig) {
            OperationLog methodLog = sig.getMethod().getAnnotation(OperationLog.class);
            if (methodLog != null) {
                return methodLog;
            }
        }
        if (operationLog != null) {
            return operationLog;
        }
        return joinPoint.getTarget() != null
                ? joinPoint.getTarget().getClass().getAnnotation(OperationLog.class)
                : null;
    }

    private Map<String, Object> buildLogMessage(OperationLog effectiveLog,
                                                HttpServletRequest request,
                                                Map<String, Object> desensitizedParams) {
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
        logMessage.put("requestParams", toSafeJson(desensitizedParams));

        Long opId = ServletRequestUtil.getOperatorId(request);
        String opName = ServletRequestUtil.getOperatorName(request);
        if (opName == null || opName.isBlank()) {
            opName = "系统";
        }
        logMessage.put(KEY_OPERATOR_ID, opId);
        logMessage.put(KEY_OPERATOR_NAME, opName);
        logMessage.put("ip", ServletRequestUtil.getClientIp(request));
        String requestId = ServletRequestUtil.getRequestId(request);
        logMessage.put("requestId", requestId);
        logMessage.put("traceId", resolveTraceId(request, requestId));
        return logMessage;
    }

    private void enrichContextAndAudit(Map<String, Object> logMessage,
                                       OperationLog effectiveLog,
                                       Map<String, Object> desensitizedParams) {
        boolean isAudit = resolveIsAudit(effectiveLog);
        String riskLevel = resolveRiskLevel(effectiveLog, isAudit);
        String resourceType = resolveResourceType(effectiveLog);
        String resourceId = resolveResourceId(desensitizedParams);
        String beforeValue = serializeSnapshot(OperationLogContext.getBeforeValue());
        String afterValue = serializeSnapshot(OperationLogContext.getAfterValue());
        if (afterValue == null && isAudit && !isReadOnlyOperation(effectiveLog.operation())) {
            String paramsJson = (String) logMessage.get("requestParams");
            if (paramsJson != null && !paramsJson.isBlank() && !"{}".equals(paramsJson)) {
                afterValue = truncate(paramsJson, SNAPSHOT_MAX_CHARS);
            }
        }
        logMessage.put("isAudit", isAudit ? 1 : 0);
        logMessage.put("riskLevel", riskLevel);
        logMessage.put("resourceType", resourceType);
        logMessage.put("resourceId", resourceId);
        logMessage.put("beforeValue", beforeValue);
        logMessage.put("afterValue", afterValue);
    }

    static boolean resolveIsAudit(OperationLog effectiveLog) {
        if (effectiveLog.isAudit()) {
            return true;
        }
        String module = effectiveLog.module() == null ? "" : effectiveLog.module().trim();
        String op = effectiveLog.operation() == null ? "" : effectiveLog.operation().trim();
        String opLower = op.toLowerCase(Locale.ROOT);

        // 登录/认证操作必审计
        if (containsAny(opLower, "登录", "登出", "退出", "login", "logout")) {
            return true;
        }
        // 密码/状态/双因素认证必审计
        if (containsAny(opLower, "密码", "状态", "双因素", "reset", "password", "totp")) {
            return true;
        }
        // 批量导入/导出/删除/清空必审计
        if (containsAny(opLower, "导入", "导出", "删除", "清空", "import", "export", "delete", "remove", "clear")) {
            return true;
        }
        // 安全关键模块的非只读操作必审计
        return SECURITY_MODULES.contains(module) && !isReadOnlyOperation(op);
    }

    static String resolveRiskLevel(OperationLog effectiveLog, boolean isAudit) {
        String declared = effectiveLog.riskLevel() == null
                ? RISK_LOW
                : effectiveLog.riskLevel().trim().toUpperCase(Locale.ROOT);
        if (RISK_HIGH.equals(declared) || RISK_MEDIUM.equals(declared)) {
            return declared;
        }
        if (!isAudit) {
            return RISK_LOW;
        }
        String opLower = effectiveLog.operation() == null
                ? "" : effectiveLog.operation().toLowerCase(Locale.ROOT);
        if (containsAny(opLower, "删除", "清空", "重置密码", "修改密码", "分配", "权限", "双因素",
                "系统配置", "编辑", "导入", "delete", "remove", "clear", "reset", "password", "import")) {
            return RISK_HIGH;
        }
        return RISK_MEDIUM;
    }

    static String resolveResourceType(OperationLog effectiveLog) {
        String declared = effectiveLog.resourceType();
        if (declared != null && !declared.isBlank()) {
            return declared.trim();
        }
        String module = effectiveLog.module() == null ? "" : effectiveLog.module().trim();
        return MODULE_RESOURCE_TYPE.getOrDefault(module, module.isEmpty() ? null : module);
    }

    private String resolveResourceId(Map<String, Object> desensitizedParams) {
        String ctxId = OperationLogContext.getResourceId();
        if (ctxId != null && !ctxId.isBlank()) {
            return truncate(ctxId, RESOURCE_ID_MAX_CHARS);
        }
        if (desensitizedParams == null || desensitizedParams.isEmpty()) {
            return null;
        }
        Object direct = findKeyRecursive(desensitizedParams, 0);
        return direct == null ? null : truncate(String.valueOf(direct), RESOURCE_ID_MAX_CHARS);
    }

    private Object findKeyRecursive(Map<String, Object> map, int depth) {
        if (depth > 2 || map == null) {
            return null;
        }
        for (String key : RESOURCE_ID_KEYS) {
            Object val = map.get(key);
            if (isSimpleScalar(val)) {
                return val;
            }
        }
        for (Object val : map.values()) {
            if (val instanceof Map<?, ?> nested) {
                Map<String, Object> strMap = new HashMap<>();
                nested.forEach((k, v) -> strMap.put(String.valueOf(k), v));
                Object found = findKeyRecursive(strMap, depth + 1);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static boolean isSimpleScalar(Object val) {
        if (val == null) {
            return false;
        }
        if (val instanceof String s) {
            return !s.isBlank();
        }
        return val instanceof Number || val instanceof Collection<?>;
    }

    private String serializeSnapshot(Object rawValue) {
        if (rawValue == null) {
            return null;
        }
        if (rawValue instanceof String s) {
            return truncate(sanitizeCrlf(s), SNAPSHOT_MAX_CHARS);
        }
        try {
            Object desensitized = desensitizeValue("snapshot", rawValue);
            return truncate(sanitizeCrlf(objectMapper.writeValueAsString(desensitized)), SNAPSHOT_MAX_CHARS);
        } catch (Exception e) {
            log.warn("变更快照序列化脱敏失败: {}", e.getMessage());
            return null;
        }
    }

    private static String resolveTraceId(HttpServletRequest request, String requestId) {
        if (request != null) {
            String headerTrace = request.getHeader("X-Trace-Id");
            if (headerTrace != null && !headerTrace.isBlank()) {
                return truncate(headerTrace.trim(), TRACE_ID_MAX_CHARS);
            }
        }
        String mdcTrace = MDC.get("traceId");
        if (mdcTrace != null && !mdcTrace.isBlank()) {
            return truncate(mdcTrace.trim(), TRACE_ID_MAX_CHARS);
        }
        return requestId == null || requestId.isBlank() ? null : truncate(requestId, TRACE_ID_MAX_CHARS);
    }

    private static boolean isReadOnlyOperation(String operation) {
        if (operation == null) {
            return false;
        }
        String op = operation.trim().toLowerCase(Locale.ROOT);
        return op.equals("page")
                || op.startsWith("get")
                || op.startsWith("list")
                || op.startsWith("query")
                || op.startsWith("分页查询")
                || op.startsWith("查询")
                || op.startsWith("获取")
                || op.equals("校验登录密码");
    }

    private static boolean containsAny(String text, String... keywords) {
        for (String kw : keywords) {
            if (text.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    private void completeSuccessLog(Map<String, Object> logMessage, HttpServletRequest request, long startTime) {
        long executionTime = System.currentTimeMillis() - startTime;
        logMessage.put("executionTime", executionTime);
        logMessage.put("status", 1);
        logMessage.put("errorMsg", "");
        applyAttributeOperatorOverrides(request, logMessage);
    }

    private void applyAttributeOperatorOverrides(HttpServletRequest request, Map<String, Object> logMessage) {
        if (request == null) {
            return;
        }
        Object attrName = request.getAttribute("X-Operator-Name");
        Object attrId = request.getAttribute("X-Operator-Id");
        if (attrName instanceof String s && !s.isEmpty()) {
            logMessage.put(KEY_OPERATOR_NAME, s);
        }
        if (attrId != null) {
            putParsedOperatorId(logMessage, attrId);
        }
    }

    private static void putParsedOperatorId(Map<String, Object> logMessage, Object attrId) {
        try {
            logMessage.put(KEY_OPERATOR_ID, Long.parseLong(attrId.toString()));
        } catch (NumberFormatException ignored) { /* 非数字标量保持原值 */ }
    }

    private void recordFailureLog(ProceedingJoinPoint joinPoint, OperationLog operationLog,
                                  HttpServletRequest request, Map<String, Object> logMessage,
                                  long startTime, Throwable e) {
        long executionTime = System.currentTimeMillis() - startTime;
        logMessage.put("executionTime", executionTime);
        logMessage.put("status", 0);
        logMessage.put("errorMsg", ThrowableTextUtil.truncate(e.getMessage(), EXCEPTION_MSG_MAX_CHARS));
        applyAttributeOperatorOverrides(request, logMessage);

        sendLogMessage(logMessage);

        boolean exceptionLogSent = false;
        if (!(e instanceof com.aidemo.common.exception.BusinessException)) {
            exceptionLogSent = sendExceptionLogMessage(operationLog, e, request, joinPoint);
        }
        if (exceptionLogSent && request != null) {
            request.setAttribute(EXCEPTION_LOGGED_ATTR, true);
        }
    }

    private boolean sendExceptionLogMessage(OperationLog operationLog, Throwable e,
                                          HttpServletRequest request, ProceedingJoinPoint joinPoint) {
        if (rocketMQTemplate == null) {
            log.warn("RocketMQTemplate not available, exception log cannot be sent");
            return false;
        }
        try {
            Map<String, Object> msg = new HashMap<>();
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
            msg.put("requestParams", toSafeJson(extractDesensitizedParams(joinPoint)));
            msg.put("exceptionType", e.getClass().getName());
            msg.put("exceptionMessage", ThrowableTextUtil.truncate(e.getMessage(), EXCEPTION_MSG_MAX_CHARS));
            msg.put("stackTrace", ThrowableTextUtil.toStackTrace(e));
            msg.put(KEY_OPERATOR_ID, ServletRequestUtil.getOperatorId(request));
            msg.put(KEY_OPERATOR_NAME, ServletRequestUtil.getOperatorName(request));
            msg.put("ip", ServletRequestUtil.getClientIp(request));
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

    private void sendLogMessage(Map<String, Object> logMessage) {
        if (rocketMQTemplate == null) {
            log.debug("RocketMQTemplate not available, skip sending operation log");
            return;
        }
        try {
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
        return attributes != null ? attributes.getRequest() : null;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> extractDesensitizedParams(ProceedingJoinPoint joinPoint) {
        try {
            MethodSignature signature = (MethodSignature) joinPoint.getSignature();
            String[] paramNames = signature.getParameterNames();
            Object[] paramValues = joinPoint.getArgs();
            if (paramNames == null || paramValues == null) {
                return Map.of();
            }
            Map<String, Object> params = new HashMap<>();
            for (int i = 0; i < paramNames.length; i++) {
                if (paramValues[i] != null && !(paramValues[i] instanceof jakarta.servlet.ServletRequest
                        || paramValues[i] instanceof jakarta.servlet.ServletResponse)) {
                    params.put(paramNames[i], paramValues[i]);
                }
            }
            Map<String, Object> genericMap = objectMapper.convertValue(params, Map.class);
            return desensitizeMap(genericMap);
        } catch (Exception e) {
            log.warn("请求参数序列化脱敏失败，审计参数记空", e);
            return Map.of();
        }
    }

    private String toSafeJson(Map<String, Object> map) {
        if (map == null || map.isEmpty()) {
            return "{}";
        }
        try {
            return sanitizeCrlf(objectMapper.writeValueAsString(map));
        } catch (Exception e) {
            return "{}";
        }
    }

    private static String sanitizeCrlf(String s) {
        if (s == null) {
            return null;
        }
        return s.replace("\r", "\\r").replace("\n", "\\n");
    }

    private static String truncate(String s, int maxChars) {
        if (s == null || s.length() <= maxChars) {
            return s;
        }
        return s.substring(0, maxChars);
    }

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
            List<Object> items = new java.util.ArrayList<>(length);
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

    @SuppressWarnings("unchecked")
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

    private Object maskField(String fieldName, String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        String lowerField = fieldName == null ? "" : fieldName.toLowerCase(Locale.ROOT);
        for (String keyword : FULL_MASK_KEYWORDS) {
            if (lowerField.contains(keyword)) {
                return "******";
            }
        }
        for (String keyword : PARTIAL_MASK_KEYWORDS) {
            if (lowerField.contains(keyword)) {
                return partialMask(value);
            }
        }
        return value;
    }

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
