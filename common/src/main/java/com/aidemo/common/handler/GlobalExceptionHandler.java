//@AI-GEN:2026-10-23 [MOD] by [GLM] CHB
//@AI-GEN:2026-11-10 [FIX] by [GLM] CHB 上传超限文案去掉硬编码 50MB（各服务 multipart 上限不同，改通用文案）
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB - SEC-039：异常响应填充 traceId（MDC traceId → X-Request-Id 头 → null），前端可凭其反馈问题定位
package com.aidemo.common.handler;

import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.aspect.OperationLogAspect;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.Result;
import com.aidemo.common.util.ServletRequestUtil;
import com.aidemo.common.util.ThrowableTextUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 全局异常处理器
 * 所有异常都返回HTTP 200状态码，通过响应体中的code字段判断业务状态
 * 未捕获异常自动发送到 RocketMQ operation-exception-log 主题
 * 仅在 Servlet 环境下加载（WebFlux 网关等无 Servlet API 的环境自动跳过）
 */
@Slf4j
@RestControllerAdvice
@ConditionalOnClass(name = "jakarta.servlet.http.HttpServletRequest")
public class GlobalExceptionHandler {

    private final RocketMQTemplate rocketMQTemplate;
    private final ObjectMapper objectMapper;

    public GlobalExceptionHandler(
            @org.springframework.lang.Nullable RocketMQTemplate rocketMQTemplate,
            @org.springframework.lang.Nullable ObjectMapper objectMapper) {
        this.rocketMQTemplate = rocketMQTemplate;
        this.objectMapper = objectMapper;
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<Result<Void>> handleBusinessException(BusinessException e) {
        // 业务异常是「被业务规则主动拒绝」的正常结果（如"审批已处理""文档已删除"），
        // 不是系统故障：不能按 ERROR 打全栈，更不能推入 operation-exception-log 异常管道，
        // 否则告警流会被大量预期内的拒绝淹没，真正的系统异常被淹没在噪声里。
        log.warn("业务异常: code={}, message={}", e.getCode(), e.getMessage());
        Result<Void> result = Result.error(e.getCode(), e.getMessage());
        return ResponseEntity.status(HttpStatus.OK).body(withTraceId(result));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Result<Void>> handleValidationException(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .collect(Collectors.joining(", "));
        // 请求参数非法属客户端错误，同样不按系统故障处理。
        log.warn("参数校验异常: {}", message);
        Result<Void> result = Result.error(400, message);
        return ResponseEntity.status(HttpStatus.OK).body(withTraceId(result));
    }

    @ExceptionHandler(BindException.class)
    public ResponseEntity<Result<Void>> handleBindException(BindException e) {
        String message = e.getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .collect(Collectors.joining(", "));
        log.warn("参数绑定异常: {}", message);
        Result<Void> result = Result.error(400, message);
        return ResponseEntity.status(HttpStatus.OK).body(withTraceId(result));
    }

    /**
     * 路由不存在 / HTTP 方法不支持。
     *
     * <p>典型场景：客户端把请求发到了没有该路径的服务（例如 POST {@code /api/auth/login}
     * 打到只有 {@code /api/auth/check} 的 admin-auth）。这是调用方路由错误，不是系统故障，
     * 却会被下面的兜底 handler 当成「系统异常」打全栈并推入 operation-exception-log，
     * 让告警流被 404 噪声淹没。这里单独拦下，按客户端错误记 WARN。
     */
    @ExceptionHandler({
            NoResourceFoundException.class,
            NoHandlerFoundException.class,
            HttpRequestMethodNotSupportedException.class
    })
    public ResponseEntity<Result<Void>> handleNotFound(Exception e) {
        log.warn("路由/方法不存在: {}", e.getMessage());
        Result<Void> result = Result.error(404, "请求的接口不存在或方法不支持");
        return ResponseEntity.status(HttpStatus.OK).body(withTraceId(result));
    }

    /**
     * 数据库唯一键冲突（如用户名/角色编码/关联表重复分配）。
     * 属客户端数据问题而非系统故障：返回可读提示而非兜底 500"系统繁忙"，
     * 也不推入异常日志管道。
     */
    @ExceptionHandler(org.springframework.dao.DuplicateKeyException.class)
    public ResponseEntity<Result<Void>> handleDuplicateKey(org.springframework.dao.DuplicateKeyException e) {
        log.warn("唯一键冲突: {}", e.getMessage());
        Result<Void> result = Result.error(400, "保存失败：名称/编码等唯一性字段与已有记录重复，请调整后重试");
        return ResponseEntity.status(HttpStatus.OK).body(withTraceId(result));
    }

    /**
     * 文件大小超限（应用层 MAX_UPLOAD_BYTES=50MB 与 multipart 层）。
     * //@AI-GEN:2026-11-03 [FIX] by [GLM] ZR FC-074：超限此前落兜底 500「系统繁忙」，
     * 不满足「超限有明确提示」预期；改为 400 可读提示，且不进异常日志管道（属客户端输入问题）。
     */
    @ExceptionHandler({
            org.springframework.web.multipart.MaxUploadSizeExceededException.class,
            org.apache.tomcat.util.http.fileupload.impl.FileSizeLimitExceededException.class,
            org.apache.tomcat.util.http.fileupload.impl.SizeLimitExceededException.class
    })
    public ResponseEntity<Result<Void>> handleUploadSizeExceeded(Exception e) {
        log.warn("文件大小超限: {}", e.getMessage());
        Result<Void> result = Result.error(400, "上传文件大小超出限制，请压缩或拆分后上传");
        return ResponseEntity.status(HttpStatus.OK).body(withTraceId(result));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Void>> handleException(Exception e) {
        // 完整异常细节（类型/消息/堆栈）只进服务日志与 RocketMQ 异常日志，供排障使用
        log.error("系统异常: {}", e.getMessage(), e);
        sendExceptionLogToMQ(e);

        // 【渗透测试-错误信息泄露整改】未预期异常的 e.getMessage() 可能携带 SQL 片段、
        // 内部类名、下游服务名等敏感信息，一律转换为友好提示返回前端；
        // 需要暴露给用户的文案请抛 BusinessException（其 message 为业务语义，可直出）。
        Result<Void> result = Result.error(500, "系统繁忙，请稍后重试");
        return ResponseEntity.status(HttpStatus.OK).body(withTraceId(result));
    }

    /**
     * 从请求解析真实操作类型：优先取命中端点的 {@code @OperationLog.operation()}；
     * 无该注解时回退取 springdoc {@code @Operation.summary()} 业务描述；
     * 两者都缺失才回退为「Bean#方法名」；过滤器阶段异常（Handler 未就绪）保持 unhandled。
     * //@AI-GEN:2026-10-30 [FIX] by [GLM] ZR 修复异常日志 operation 恒为 unhandled、看不出出错的业务操作
     * //@AI-GEN:2026-11-13 [FIX] by [GLM] CHB 异常日志不再出现 MetricAlarmConfigController#detail 这类裸方法名：
     * 未标注 @OperationLog 的端点按 @Operation.summary 记录业务描述（如「告警配置详情」）
     */
    private String resolveOperation(HttpServletRequest request) {
        try {
            Object attr = request.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE);
            if (attr instanceof HandlerMethod hm) {
                OperationLog op = hm.getMethodAnnotation(OperationLog.class);
                if (op != null && !op.operation().isBlank()) {
                    return op.operation();
                }
                io.swagger.v3.oas.annotations.Operation apiOperation =
                        hm.getMethodAnnotation(io.swagger.v3.oas.annotations.Operation.class);
                if (apiOperation != null && !apiOperation.summary().isBlank()) {
                    return apiOperation.summary();
                }
                return hm.getBeanType().getSimpleName() + "#" + hm.getMethod().getName();
            }
        } catch (Exception ignore) {
            // 解析失败不影响异常主流程
        }
        return "unhandled";
    }

    /**
     * 发送异常日志到 RocketMQ operation-exception-log 主题
     * 检查 EXCEPTION_LOGGED 标记防止与 OperationLogAspect 重复记录
     */
    private void sendExceptionLogToMQ(Exception e) {        if (rocketMQTemplate == null || objectMapper == null) {
            log.debug("RocketMQTemplate or ObjectMapper not available, skip exception log");
            return;
        }

        HttpServletRequest request = getHttpServletRequest();

        // 检查是否已被 OperationLogAspect 记录
        if (request != null && Boolean.TRUE.equals(request.getAttribute(OperationLogAspect.EXCEPTION_LOGGED_ATTR))) {
            log.debug("异常日志已由 OperationLogAspect 记录，跳过 GlobalExceptionHandler 重复发送");
            return;
        }

        try {
            Map<String, Object> msg = new HashMap<>();
            // 业务级消息ID：消费端据此做幂等去重（RocketMQ at-least-once 语义下防重复入库）
            msg.put("messageId", java.util.UUID.randomUUID().toString());
            msg.put("module", "系统");
            //@AI-GEN:2026-10-30 [FIX] by [GLM] ZR 操作类型解析为命中端点的真实操作（不再恒为 unhandled）
            msg.put("operation", resolveOperation(request));
            msg.put("description", "未捕获异常");
            msg.put("httpMethod", request != null ? request.getMethod() : "UNKNOWN");
            msg.put("requestUri", request != null ? request.getRequestURI() : "UNKNOWN");
            msg.put("requestParams", "");
            msg.put("exceptionType", e.getClass().getName());
            msg.put("exceptionMessage", ThrowableTextUtil.truncate(e.getMessage(), 1000));
            msg.put("stackTrace", ThrowableTextUtil.toStackTrace(e));
            msg.put("operatorId", ServletRequestUtil.getOperatorId(request));
            msg.put("operatorName", ServletRequestUtil.getOperatorName(request));
            msg.put("ip", ServletRequestUtil.getClientIp(request));
            // SEC-018/N5：与 OperationLogAspect 口径一致，异常日志携带 requestId 供落库串链
            msg.put("requestId", ServletRequestUtil.getRequestId(request));

            String messageJson = objectMapper.writeValueAsString(msg);
            rocketMQTemplate.asyncSend("operation-exception-log",
                    MessageBuilder.withPayload(messageJson).build(),
                    new org.apache.rocketmq.client.producer.SendCallback() {
                        @Override
                        public void onSuccess(org.apache.rocketmq.client.producer.SendResult sendResult) {
                            log.debug("系统异常日志发送成功: msgId={}", sendResult.getMsgId());
                        }

                        @Override
                        public void onException(Throwable ex) {
                            // 异常日志价值高，失败时保留完整 payload 便于人工恢复
                            log.error("系统异常日志发送失败, 消息可能丢失, 可凭 payload 恢复: {}, error={}",
                                    ThrowableTextUtil.truncate(messageJson, 2000), ex.getMessage());
                        }
                    });
        } catch (Exception ex) {
            log.warn("记录系统异常日志失败: {}", ex.getMessage());
        }
    }

    private HttpServletRequest getHttpServletRequest() {
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        return attributes != null ? attributes.getRequest() : null;
    }

    /**
     * SEC-039：异常响应统一填充 traceId。
     * 来源优先级：MDC "traceId"（micrometer-tracing/Brave 桥接自动写入）
     * → 请求头 X-Request-Id（网关透传）→ null（不输出占位值）。
     */
    private Result<Void> withTraceId(Result<Void> result) {
        return result.withTraceId(resolveTraceId());
    }

    private String resolveTraceId() {
        try {
            String mdc = org.slf4j.MDC.get("traceId");
            if (mdc != null && !mdc.isBlank()) {
                return mdc;
            }
        } catch (Exception ignore) {
            // 无 tracing 装配的环境 MDC 读取失败不影响异常主流程
        }
        HttpServletRequest request = getHttpServletRequest();
        String requestId = request != null ? request.getHeader("X-Request-Id") : null;
        if (requestId != null && !requestId.isBlank()) {
            // 防御性截断：与审计 requestId 同一 64 上限，防异常头撑爆响应
            return requestId.trim().length() > 64 ? requestId.trim().substring(0, 64) : requestId.trim();
        }
        return null;
    }
}

