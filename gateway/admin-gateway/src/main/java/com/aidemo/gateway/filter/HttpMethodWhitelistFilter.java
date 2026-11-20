//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - N7：网关 HTTP 方法白名单（aidemo.security.allowed-methods，默认 GET,POST,HEAD,OPTIONS），
// 早于 AuthFilter(+3) 执行；TRACE/TRACK/CONNECT/PUT/DELETE 等非白名单方法直接 405 短路。
// 依据：前端 0 PUT/DELETE 调用、业务全 POST/GET；OPTIONS 保留给 CORS 预检。白名单外的
// TRACE/TRACK 可被用于响应回显探测、CONNECT 可被滥用为代理隧道，入口一律拒绝。
package com.aidemo.gateway.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * HTTP 方法白名单过滤器（N7）。
 *
 * <p>白名单属性 {@code aidemo.security.allowed-methods}（逗号分隔，默认
 * {@code GET,POST,HEAD,OPTIONS}）。命中白名单才放行进入后续过滤器链
 * （SecurityCheckFilter +2 → AuthFilter +3），否则 405 + Allow 头短路，
 * JSON 错误体与 AuthFilter.writeResponse 同一风格 {@code {"code":405,"message":...}}。</p>
 *
 * <p>方法名比较大小写不敏感（HTTP/1.1 token 本应大写，防御非规范客户端）；
 * 配置为空/全空白时按默认白名单兜底，不会出现「配置漂移导致全站 405」。</p>
 */
@Slf4j
@Component
public class HttpMethodWhitelistFilter implements GlobalFilter, Ordered {

    /** 属性缺省白名单：前端与业务调用面 = GET/POST；HEAD/OPTIONS 供探测与 CORS 预检 */
    static final String DEFAULT_ALLOWED_METHODS = "GET,POST,HEAD,OPTIONS";

    private final ObjectMapper objectMapper;
    private final Set<String> allowedMethods;

    public HttpMethodWhitelistFilter(ObjectMapper objectMapper,
                                     @Value("${aidemo.security.allowed-methods:" + DEFAULT_ALLOWED_METHODS + "}")
                                     String allowedMethods) {
        this.objectMapper = objectMapper;
        this.allowedMethods = parseMethods(allowedMethods);
        log.info("[HttpMethodWhitelist] 放行方法白名单: {}", this.allowedMethods);
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String method = request.getMethod() != null ? request.getMethod().name() : "";
        if (allowedMethods.contains(method)) {
            return chain.filter(exchange);
        }
        log.warn("[HttpMethodWhitelist] 拒绝非白名单方法: method={}, path={}, remote={}",
                method, request.getURI().getPath(),
                request.getRemoteAddress() != null ? request.getRemoteAddress().getAddress().getHostAddress() : "unknown");
        return methodNotAllowed(exchange, method);
    }

    private Mono<Void> methodNotAllowed(ServerWebExchange exchange, String method) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.METHOD_NOT_ALLOWED);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        // RFC 7231：405 响应必须携带 Allow 头告知可用方法
        response.getHeaders().set(HttpHeaders.ALLOW, allowedMethods.stream().sorted()
                .collect(Collectors.joining(", ")));
        byte[] bytes;
        try {
            Map<String, Object> body = new HashMap<>();
            body.put("code", 405);
            body.put("message", "不支持的HTTP方法: " + method);
            bytes = objectMapper.writeValueAsBytes(body);
        } catch (Exception e) {
            bytes = "{\"code\":405,\"message\":\"Method Not Allowed\"}".getBytes(StandardCharsets.UTF_8);
        }
        return response.writeWith(Mono.just(response.bufferFactory().wrap(bytes)));
    }

    /**
     * 解析白名单配置：trim + 统一大写；空配置回退默认白名单（fail-open 于可用性、fail-closed 于新增方法）。
     */
    static Set<String> parseMethods(String config) {
        if (config == null || config.isBlank()) {
            config = DEFAULT_ALLOWED_METHODS;
        }
        Set<String> parsed = Arrays.stream(config.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> s.toUpperCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
        return parsed.isEmpty()
                ? Arrays.stream(DEFAULT_ALLOWED_METHODS.split(","))
                        .map(String::trim).collect(Collectors.toUnmodifiableSet())
                : parsed;
    }

    @Override
    public int getOrder() {
        // GatewayMarkerFilter/Sm4DecryptFilter(+0) 之后、SecurityCheckFilter(+2)/AuthFilter(+3) 之前：
        // 方法不合法的请求不值得消耗安全校验与鉴权调用的资源
        return Ordered.HIGHEST_PRECEDENCE + 1;
    }
}
