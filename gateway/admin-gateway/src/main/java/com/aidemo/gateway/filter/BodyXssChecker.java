//@AI-GEN:2026-11-29 [NEW] by [GLM] CHB ADV-152 Sonar 存量修复：从 SecurityCheckFilter 抽出响应式 body XSS
// 检测组件（S1200 类耦合收敛；ADV-152 新增 6 类之一）
package com.aidemo.gateway.filter;

import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpRequestDecorator;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * 请求体 XSS 检查器：从 SecurityCheckFilter 拆出的响应式 body 检测职责
 * （ADV-152 Sonar S1200：网关过滤器类依赖收敛，检测管线独立成组件）。
 * <p>聚合完整 body（上限 10MB，防未认证超大 body 打爆堆）——XSS 正则只扫前 64KB，
 * 但回放必须用完整字节并保持 Content-Length 不变，否则下游按 Content-Length
 * 读取会因 body 被截断而解析失败/挂起。</p>
 */
@Slf4j
@Component
public class BodyXssChecker {

    // 请求体 XSS 检测只扫描前 64KB（完整 body 原样回放，不影响下游）
    private static final int MAX_BODY_CHECK_BYTES = 64 * 1024;

    // 请求体聚合上限：未认证请求的 body 全量进堆，必须设上限防超大 body 打爆网关内存
    private static final int MAX_BODY_AGGREGATE_BYTES = 10 * 1024 * 1024;

    // XSS 攻击关键字正则表达式（<script 带空白/属性变体也命中；UNICODE_CHARACTER_CLASS 使 \w 覆盖 Unicode 字母）
    private static final Pattern XSS_PATTERN = Pattern.compile(
            "<script[\\s/>]|</script\\s*>|javascript:|on\\w+\\s*=|alert\\(|document\\.|eval\\(|expression\\(",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS
    );

    /** 检出 XSS 时返回给前端/日志的威胁类型文案 */
    private static final String XSS_BLOCK_MESSAGE = "XSS攻击";

    /**
     * 检查 POST/PUT/PATCH 请求体 XSS 并放行下游（命中返回 403 拦截响应）
     */
    public Mono<Void> check(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest originalRequest = exchange.getRequest();

        return DataBufferUtils.join(originalRequest.getBody(), MAX_BODY_AGGREGATE_BYTES)
                .defaultIfEmpty(exchange.getResponse().bufferFactory().wrap(new byte[0]))
                .flatMap((DataBuffer dataBuffer) -> {
                    byte[] bytes = new byte[dataBuffer.readableByteCount()];
                    dataBuffer.read(bytes);
                    DataBufferUtils.release(dataBuffer);

                    int checkLen = Math.min(bytes.length, MAX_BODY_CHECK_BYTES);
                    String bodyContent = new String(bytes, 0, checkLen, StandardCharsets.UTF_8);
                    if (XSS_PATTERN.matcher(bodyContent).find()) {
                        log.warn("检测到XSS（请求体），IP: {}, URI: {}",
                                originalRequest.getRemoteAddress(), originalRequest.getURI());
                        return blockResponse(exchange);
                    }

                    ServerHttpRequest mutatedRequest = replayBody(exchange, originalRequest, bytes);
                    return chain.filter(exchange.mutate().request(mutatedRequest).build());
                })
                .onErrorResume(DataBufferLimitException.class, (DataBufferLimitException e) -> {
                    log.warn("请求体超过聚合上限 {} 字节，拒绝: URI: {}",
                            MAX_BODY_AGGREGATE_BYTES, originalRequest.getURI());
                    return payloadTooLargeResponse(exchange);
                });
    }

    /**
     * 对 Agent 对话接口放宽通用正则 XSS 误杀，改为严格 JSON 对象结构与体积上限校验。
     */
    public Mono<Void> checkJsonStructure(ServerWebExchange exchange, GatewayFilterChain chain, int maxBytes) {
        ServerHttpRequest originalRequest = exchange.getRequest();
        int limit = maxBytes > 0 ? maxBytes : 256 * 1024;
        return DataBufferUtils.join(originalRequest.getBody(), limit)
                .defaultIfEmpty(exchange.getResponse().bufferFactory().wrap(new byte[0]))
                .flatMap((DataBuffer dataBuffer) -> {
                    byte[] bytes = new byte[dataBuffer.readableByteCount()];
                    dataBuffer.read(bytes);
                    DataBufferUtils.release(dataBuffer);
                    String trimmed = new String(bytes, StandardCharsets.UTF_8).trim();
                    if (!trimmed.isEmpty() && !(trimmed.startsWith("{") && trimmed.endsWith("}"))) {
                        ServerHttpResponse response = exchange.getResponse();
                        response.setStatusCode(HttpStatus.BAD_REQUEST);
                        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
                        byte[] err = "{\"code\":400,\"message\":\"请求体必须为合法JSON对象\",\"data\":null}"
                                .getBytes(StandardCharsets.UTF_8);
                        return response.writeWith(Mono.just(response.bufferFactory().wrap(err)));
                    }
                    ServerHttpRequest mutatedRequest = replayBody(exchange, originalRequest, bytes);
                    return chain.filter(exchange.mutate().request(mutatedRequest).build());
                })
                .onErrorResume(DataBufferLimitException.class, (DataBufferLimitException e) -> {
                    log.warn("Agent 请求体超过上限 {} 字节: URI: {}", limit, originalRequest.getURI());
                    return payloadTooLargeResponse(exchange);
                });
    }

    /** 构造可重放 body 的装饰请求（每次调用重新 wrap：buffer 读取后即耗尽，重订阅需新实例） */
    private static ServerHttpRequest replayBody(ServerWebExchange exchange, ServerHttpRequest originalRequest,
                                                byte[] bytes) {
        return new ServerHttpRequestDecorator(originalRequest) {
            @Override
            public Flux<DataBuffer> getBody() {
                return Flux.just(exchange.getResponse().bufferFactory().wrap(bytes));
            }
        };
    }

    /** 403 拦截响应（与 SecurityCheckFilter.blockResponse 同一响应格式） */
    private static Mono<Void> blockResponse(ServerWebExchange exchange) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.FORBIDDEN);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        String body = "{\"code\":403,\"message\":\"检测到安全威胁: " + XSS_BLOCK_MESSAGE + "\",\"data\":null}";
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        return response.writeWith(Mono.just(response.bufferFactory().wrap(bytes)));
    }

    /** 413 响应：请求体超过聚合上限 */
    private static Mono<Void> payloadTooLargeResponse(ServerWebExchange exchange) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.PAYLOAD_TOO_LARGE);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        byte[] bytes = "{\"code\":413,\"message\":\"请求体过大\"}".getBytes(StandardCharsets.UTF_8);
        return response.writeWith(Mono.just(response.bufferFactory().wrap(bytes)));
    }
}
