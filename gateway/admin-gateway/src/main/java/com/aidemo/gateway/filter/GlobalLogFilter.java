//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S109/S1774/S864/S2325/S122/S4248/S103 行为保持整改（S5612/S1132 范围外跳过）
package com.aidemo.gateway.filter;

import com.aidemo.gateway.config.AuthProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 全局访问日志过滤器
 * 每个请求结束打一行 ACCESS 汇总日志并异步投递 access-audit-log；
 * OPTIONS 预检与 /actuator 监控抓取不记录，避免高频低价值请求刷屏审计流水
 */
@Slf4j
@Component
public class GlobalLogFilter implements GlobalFilter, Ordered {

    private static final String START_TIME = "startTime";
    /** 请求时间戳格式（S109 常量化，避免重复构造） */
    private static final DateTimeFormatter LOG_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    /** 访问日志成功判定下界（S109 常量化） */
    private static final int HTTP_SUCCESS_MIN = 200;
    /** 访问日志告警判定下界（S109 常量化） */
    private static final int HTTP_WARN_MIN = 400;
    /** 访问日志时间戳时区（S8688：显式指定 ZoneId，避免依赖默认时区的隐式行为） */
    private static final java.time.ZoneId LOG_ZONE = java.time.ZoneId.systemDefault();
    /** 网关过滤器排序：位于 AuthFilter(+3) 之后（S109 常量化） */
    private static final int ORDER_AFTER_AUTH_FILTER = 4;
    /** 脱敏参数正则（S4248：编译一次复用） */
    private static final java.util.regex.Pattern SENSITIVE_QUERY_PATTERN = java.util.regex.Pattern.compile(
            "(?i)(^|&)(token|access_token|password|passwd|pwd|passcode|secret|authorization)=[^&]*");
    /** 脱敏替换组引用（S4248 配套常量） */
    private static final String SENSITIVE_REPLACEMENT = "$1$2=***";
    private final ObjectMapper objectMapper;
    private final AuthProperties authProperties;
    private final AuditLogSender auditLogSender;

    public GlobalLogFilter(ObjectMapper objectMapper,
                           AuthProperties authProperties,
                           AuditLogSender auditLogSender) {
        this.objectMapper = objectMapper;
        this.authProperties = authProperties;
        this.auditLogSender = auditLogSender;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String method = request.getMethod().name();
        String path = request.getURI().getPath();

        if (shouldSkip(method, path)) {
            return chain.filter(exchange);
        }

        // 记录请求开始时间
        exchange.getAttributes().put(START_TIME, System.currentTimeMillis());

        // 终态回调改 doFinally：then() 只在成功完成时执行，error 信号（鉴权超时/路由异常/下游断连）
        // 永不触达——恰恰是最需要审计的事件
        return chain.filter(exchange).doFinally((reactor.core.publisher.SignalType signal) -> {
            logExchangeCompletion(signal, exchange, request, method, path);
        });
    }

    /** S3776 拆分：网关请求终态回调——取起始时间、算耗时、定状态码、打访问日志并发审计 */
    private void logExchangeCompletion(reactor.core.publisher.SignalType signal, ServerWebExchange exchange,
                                       ServerHttpRequest request, String method, String path) {
        Long startTime = exchange.getAttribute(START_TIME);
        if (startTime == null) {
            return;
        }
        long executeTime = System.currentTimeMillis() - startTime;
        String query = request.getURI().getQuery();
        String clientIp = ClientIpUtil.resolveClientIp(request, authProperties.getTrustedProxies());
        int statusCode = resolveStatusCode(signal, exchange);
        // 单行访问汇总日志；>=400 提级 warn 便于发现异常；query 脱敏后落日志
        String qs = buildQueryString(query);
        logAccessLine(method, path, qs, statusCode, executeTime, clientIp);
        sendAccessLog(exchange, method, path, query, clientIp, executeTime, statusCode);
    }

    /** S3776 拆分：终态状态码（ON_ERROR 且响应未提交时按 500 记审计，保证异常路径审计存在） */
    private static int resolveStatusCode(reactor.core.publisher.SignalType signal, ServerWebExchange exchange) {
        int statusCode;
        if (exchange.getResponse().getStatusCode() != null) {
            statusCode = exchange.getResponse().getStatusCode().value();
        } else {
            statusCode = 0;
        }
        if (signal == reactor.core.publisher.SignalType.ON_ERROR && statusCode == 0) {
            // 异常且响应未提交：按 500 记审计（真实状态由异常处理器后续写响应，此处保证审计存在）
            statusCode = 500;
        }
        return statusCode;
    }

    /** S3776 拆分：访问日志 query 脱敏串（空 query 返回空串） */
    private static String buildQueryString(String query) {
        if (query != null && !query.isEmpty()) {
            return "?" + sanitizeQuery(query);
        }
        return "";
    }

    /** S3776 拆分：单行访问汇总日志（>=400 提级 warn，便于发现异常流量） */
    private void logAccessLine(String method, String path, String qs, int statusCode,
                               long executeTime, String clientIp) {
        String accessLine = "ACCESS: {} {} {}{} {} {}ms ip={}";
        if (statusCode >= 400) {
            log.warn(accessLine, method, path, qs, statusCode,
                    LocalDateTime.now(LOG_ZONE).format(LOG_TIME_FORMATTER),
                    executeTime, clientIp);
        } else {
            log.info(accessLine, method, path, qs, statusCode,
                    LocalDateTime.now(LOG_ZONE).format(LOG_TIME_FORMATTER),
                    executeTime, clientIp);
        }
    }

    /**
     * 不记录访问日志的请求：CORS 预检、监控抓取与健康检查。
     * {@code /actuatorxxx} 之类裸 startsWith 误判不再发生。
     */
    private static boolean shouldSkip(String method, String path) {
        return "OPTIONS".equalsIgnoreCase(method)
                || (path != null && (path.equals("/actuator") || path.startsWith("/actuator/")));
    }

    private void sendAccessLog(ServerWebExchange exchange, String method, String path, String query,
                                String clientIp, long executionTime, int statusCode) {
        try {
            Map<String, Object> message = new HashMap<>();
            // 业务级消息ID：消费端据此做幂等去重（RocketMQ at-least-once 语义下防重复入库）
            message.put("messageId", UUID.randomUUID().toString());
            String userId = exchange.getRequest().getHeaders().getFirst("X-User-Id");
            String username = exchange.getRequest().getHeaders().getFirst("X-Username");
            message.put("userId", parseLong(userId));
            message.put("username", username);
            message.put("accessUri", path);
            message.put("httpMethod", method);
            message.put("requiredPerm", null);
            message.put("ip", clientIp);
            message.put("userAgent", exchange.getRequest().getHeaders().getFirst("User-Agent"));
            message.put("statusCode", statusCode);
            message.put("executionTime", executionTime);
            message.put("success", statusCode >= HTTP_SUCCESS_MIN && statusCode < HTTP_WARN_MIN);
            message.put("logType", "ACCESS");
            // 记录逻辑服务标识（lb://admin-api 的主机名），而不是负载均衡后的 Pod IP：
            // IP 既不可读又会随实例漂移，无法作为「访问过什么模块」的稳定维度。
            // 完整路由 URI 含查询串，超 varchar(100) 会插入失败，因此只取 host。
            org.springframework.cloud.gateway.route.Route route = exchange.getAttribute(
                    org.springframework.cloud.gateway.support.ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
            URI routedUri = exchange.getAttribute(
                    org.springframework.cloud.gateway.support.ServerWebExchangeUtils.GATEWAY_REQUEST_URL_ATTR);
            message.put("serviceName", resolveServiceName(route == null ? null : route.getUri(), routedUri));
            message.put("requestId", exchange.getRequest().getHeaders().getFirst("X-Request-Id"));
            message.put("queryString", sanitizeQuery(query));
                        String errorMessage;
            if (statusCode >= HTTP_WARN_MIN) {
                errorMessage = "HTTP " + statusCode;
            } else {
                errorMessage = null;
            }
            message.put("errorMessage", errorMessage);
            // 发送失败由 AuditLogSender 入有界队列重试（broker 流控/抖动不丢审计）
            auditLogSender.send(objectMapper.writeValueAsString(message), "ACCESS",
                    method + " " + path);
        } catch (Exception e) {
            log.warn("发送全量访问日志失败: {} {}", method, path, e);
        }
    }

    /** 请求头用户 ID 转 Long：缺失/非法返回 null（S2325 static 化、S122 一行一语句） */
    //@AI-GEN:2026-11-29 [FIX] by [GLM] CHB
    private static Long parseLong(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 审计里的服务标识：优先取路由声明的逻辑地址（{@code lb://admin-api} → {@code admin-api}），
     * 路由缺失时才回退到负载均衡后的实际主机。这样审计维度与实例 IP 解耦。
     */
    static String resolveServiceName(URI routeUri, URI routedUri) {
        if (routeUri != null && routeUri.getHost() != null && !routeUri.getHost().isBlank()) {
            return routeUri.getHost();
        }
        return routedUri == null ? null : routedUri.getHost();
    }

    /**
     * 查询串脱敏（SEC-017）：凭据类参数（token/password/passwd/pwd/passcode/secret/authorization）
     * 值替换为 ***，不进访问日志与审计 MQ 消息。静态方法便于单测钉死掩码面。
     */
    static String sanitizeQuery(String query) {
        if (query == null || query.isBlank()) {
            return null;
        }
        return SENSITIVE_QUERY_PATTERN.matcher(query).replaceAll(SENSITIVE_REPLACEMENT);
    }

    @Override
    public int getOrder() {
        // 位于 AuthFilter(+3) 之后：这样本过滤器持有的 exchange 是网关注入身份头之后的
        // mutated exchange，审计里的 userId/username 才是可信的（否则读到的是客户端原始头，可伪造）
        return Ordered.HIGHEST_PRECEDENCE + ORDER_AFTER_AUTH_FILTER;
    }
}
