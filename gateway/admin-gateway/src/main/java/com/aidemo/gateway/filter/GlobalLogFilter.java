//@AI-GEN:2026-10-23 [MOD] by [GLM] CHB
//@AI-GEN:2026-11-06 [MOD] by [GLM] CHB 审计IP改经 trusted-proxies 解析真实客户端；MQ失败改走 AuditLogSender 有界重试补偿
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB /actuator 跳过判定改段边界（path.equals || path.startsWith("/actuator/")），防 /actuatorxxx 裸前缀误判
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
        // 永不触达——恰恰是最需要审计的事件 //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB（P1修审计在 error 信号丢失，COD-AUD-01）
        return chain.filter(exchange).doFinally(signal -> {
            Long startTime = exchange.getAttribute(START_TIME);
            if (startTime == null) {
                return;
            }
            long executeTime = System.currentTimeMillis() - startTime;
            String query = request.getURI().getQuery();
            String clientIp = ClientIpUtil.resolveClientIp(request, authProperties.getTrustedProxies());
            int statusCode = exchange.getResponse().getStatusCode() != null ?
                    exchange.getResponse().getStatusCode().value() : 0;
            if (signal == reactor.core.publisher.SignalType.ON_ERROR && statusCode == 0) {
                // 异常且响应未提交：按 500 记审计（真实状态由异常处理器后续写响应，此处保证审计存在）
                statusCode = 500;
            }

            // 单行访问汇总日志；>=400 提级 warn 便于发现异常；query 脱敏后落日志
            String accessLine = "ACCESS: {} {} {}{} {} {}ms ip={}";
            String qs = (query != null && !query.isEmpty()) ? "?" + sanitizeQuery(query) : "";
            if (statusCode >= 400) {
                log.warn(accessLine, method, path, qs, statusCode,
                        LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")),
                        executeTime, clientIp);
            } else {
                log.info(accessLine, method, path, qs, statusCode,
                        LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")),
                        executeTime, clientIp);
            }
            sendAccessLog(exchange, method, path, query, clientIp, executeTime, statusCode);
        });
    }

    /**
     * 不记录访问日志的请求：CORS 预检、监控抓取与健康检查。
     * 【2026-11-15 FIX】前缀匹配改段边界：精确 {@code /actuator} 或其子路径，
     * {@code /actuatorxxx} 之类裸 startsWith 误判不再发生。
     */
    private boolean shouldSkip(String method, String path) {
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
            message.put("success", statusCode >= 200 && statusCode < 400);
            message.put("logType", "ACCESS");
            // 只取目标服务主机名（完整路由 URI 含查询串，超 varchar(100) 会插入失败）
            URI routedUri = exchange.getAttribute(org.springframework.cloud.gateway.support.ServerWebExchangeUtils.GATEWAY_REQUEST_URL_ATTR);
            message.put("serviceName", routedUri != null ? routedUri.getHost() : null);
            message.put("requestId", exchange.getRequest().getHeaders().getFirst("X-Request-Id"));
            message.put("queryString", sanitizeQuery(query));
            message.put("errorMessage", statusCode >= 400 ? "HTTP " + statusCode : null);
            // 发送失败由 AuditLogSender 入有界队列重试（broker 流控/抖动不丢审计）
            auditLogSender.send(objectMapper.writeValueAsString(message), "ACCESS",
                    method + " " + path);
        } catch (Exception e) {
            log.warn("发送全量访问日志失败: {} {}", method, path, e);
        }
    }

    private Long parseLong(String value) {
        if (value == null || value.isBlank()) return null;
        try { return Long.valueOf(value); } catch (NumberFormatException e) { return null; }
    }

    /**
     * 查询串脱敏（SEC-017）：凭据类参数（token/password/passwd/pwd/passcode/secret/authorization）
     * 值替换为 ***，不进访问日志与审计 MQ 消息。静态方法便于单测钉死掩码面。
     */
    static String sanitizeQuery(String query) {
        if (query == null || query.isBlank()) return null;
        // 2026-11-11 [FIX] by [GLM] CHB 补 pwd/passcode（SEC-017 收尾：?pwd= 与 ?passcode= 不得进访问日志）
        return query.replaceAll("(?i)(^|&)(token|access_token|password|passwd|pwd|passcode|secret|authorization)=[^&]*", "$1$2=***");
    }

    @Override
    public int getOrder() {
        // 位于 AuthFilter(+3) 之后：这样本过滤器持有的 exchange 是网关注入身份头之后的
        // mutated exchange，审计里的 userId/username 才是可信的（否则读到的是客户端原始头，可伪造）
        return Ordered.HIGHEST_PRECEDENCE + 4;
    }
}
