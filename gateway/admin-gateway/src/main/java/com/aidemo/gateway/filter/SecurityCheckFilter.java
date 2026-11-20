//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S135：isBiPath/checkSameOrigin 循环守卫提取（单 continue）；S3776：checkSameOrigin 拆出单头校验方法；S1192「XSS攻击」提常量；S8688 时间戳显式 Asia/Shanghai（决策与消息内容不变）
//@AI-GEN:2026-10-22 [MOD] by [GLM] CHB
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB Origin/Referer 为字面量 "null" 或解析不出主机时不再跳过同源校验（默认拒绝，可经 gateway.security-check.allow-null-origin 放行）（COD-AUTH-05 CSRF 域）；isBiPath 前缀匹配改段边界
package com.aidemo.gateway.filter;

import com.aidemo.common.util.TimeZones;
import com.aidemo.gateway.config.SecurityCheckProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpRequestDecorator;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 安全检查过滤器 - XSS防护
 * 负责检查请求内容（查询参数、请求头、POST/PUT body）是否包含XSS恶意代码。
 * SQL注入防护不在网关层做（body中SQL关键字误判率高），由后端BiSqlValidator+只读账号防护。
 */
@Slf4j
@Component
public class SecurityCheckFilter implements GlobalFilter, Ordered {

    // 请求体 XSS 检测只扫描前 64KB（完整 body 原样回放，不影响下游）
    private static final int MAX_BODY_CHECK_BYTES = 64 * 1024;

    // 请求体聚合上限：未认证请求的 body 全量进堆，必须设上限防超大 body 打爆网关内存
    private static final int MAX_BODY_AGGREGATE_BYTES = 10 * 1024 * 1024;

    private final SecurityCheckProperties securityCheckProperties;

    public SecurityCheckFilter(SecurityCheckProperties securityCheckProperties) {
        this.securityCheckProperties = securityCheckProperties;
    }

    // ISO 8601 时间格式
    private static final DateTimeFormatter TIMESTAMP_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    // XSS 攻击关键字正则表达式（<script 带空白/属性变体也命中）
    private static final Pattern XSS_PATTERN = Pattern.compile(
            "<script[\\s/>]|</script\\s*>|javascript:|on\\w+\\s*=|alert\\(|document\\.|eval\\(|expression\\(",
            Pattern.CASE_INSENSITIVE
    );

    /** 检出 XSS 时返回给前端/日志的威胁类型文案（S1192） */
    private static final String XSS_BLOCK_MESSAGE = "XSS攻击";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getPath().value();

        // 【等保2.0】CSRF 兜底：写方法校验 Origin/Referer 同源（头缺省放行——非浏览器客户端不带 Origin；
        // 带 "null" 字面量源默认拒绝，见 checkSameOrigin）//@AI-GEN:2026-10-27 [NEW] by [GLM] ZR
        org.springframework.http.HttpMethod httpMethod = request.getMethod();
        if (httpMethod == org.springframework.http.HttpMethod.POST || httpMethod == org.springframework.http.HttpMethod.PUT
                || httpMethod == org.springframework.http.HttpMethod.DELETE || httpMethod == org.springframework.http.HttpMethod.PATCH) {
            String csrfBlock = checkSameOrigin(request);
            if (csrfBlock != null) {
                log.warn("CSRF 拦截（跨站 Origin/Referer），IP: {}, URI: {}, detail: {}",
                        request.getRemoteAddress(), request.getURI(), csrfBlock);
                return blockResponse(exchange, "跨站请求被拒绝");
            }
        }

        // 查询参数始终检测 XSS
        String queryThreat = detectXss(request.getQueryParams());
        if (queryThreat != null) {
            log.warn("检测到XSS（查询参数），IP: {}, URI: {}", request.getRemoteAddress(), request.getURI());
            return blockResponse(exchange, queryThreat);
        }

        // 请求头始终检测 XSS
        String headerThreat = detectHeaderXss(request.getHeaders());
        if (headerThreat != null) {
            log.warn("检测到XSS（请求头），IP: {}, URI: {}", request.getRemoteAddress(), request.getURI());
            return blockResponse(exchange, headerThreat);
        }

        // POST/PUT/PATCH 请求体检测
        HttpMethod method = request.getMethod();
        if (HttpMethod.POST.equals(method) || HttpMethod.PUT.equals(method) || HttpMethod.PATCH.equals(method)) {
            // multipart/form-data 请求跳过 body 检测（读取/重包装会破坏 multipart 边界和文件内容）
            MediaType contentType = request.getHeaders().getContentType();
            if (contentType != null && MediaType.MULTIPART_FORM_DATA.includes(contentType)) {
                return chain.filter(exchange);
            }
            // BI 白名单路径：body 不做任何内容检测（SQL由后端BiSqlValidator+只读账号防护）
            if (isBiPath(path)) {
                return chain.filter(exchange);
            }
            // 非 BI 路径：body 检测 XSS
            return checkRequestBody(exchange, chain);
        }

        return chain.filter(exchange);
    }

    /**
     * 判断是否为 BI body 检测白名单路径
     * 白名单来自 Nacos 配置 gateway.security-check.bypass-paths（未配置时用代码默认值）。
     * 【2026-11-15 FIX】前缀匹配改段边界（条目 trim + 去尾斜杠归一化，之后必须整段相等
     * 或紧跟 "/"）：防止配置裸前缀 "/api/bi" 时 "/api/biEvil" 之类路径命中绕过 body 检测。
     */
    private boolean isBiPath(String path) {
        if (path == null) return false;
        List<String> prefixes = securityCheckProperties.getBypassPaths();
        if (prefixes == null || prefixes.isEmpty()) return false;
        for (String raw : prefixes) {
            String prefix = normalizeBypassPrefix(raw);
            if (prefix == null) continue;
            if (path.equals(prefix) || path.startsWith(prefix + "/")) return true;
        }
        return false;
    }

    /** 白名单条目归一化：trim + 去尾斜杠；空条目返回 null（跳过） */
    private static String normalizeBypassPrefix(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String prefix = raw.trim();
        if (prefix.length() > 1 && prefix.endsWith("/")) {
            prefix = prefix.substring(0, prefix.length() - 1);
        }
        return prefix.isEmpty() ? null : prefix;
    }

    /**
     * 检查 POST/PUT/PATCH 请求体 XSS。
     * 聚合完整 body（上限 10MB，防未认证超大 body 打爆堆）——XSS 正则只扫前 64KB，
     * 但回放必须用完整字节并保持 Content-Length 不变，否则下游按 Content-Length
     * 读取会因 body 被截断而解析失败/挂起。
     */
    private Mono<Void> checkRequestBody(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest originalRequest = exchange.getRequest();

        return DataBufferUtils.join(originalRequest.getBody(), MAX_BODY_AGGREGATE_BYTES)
                .defaultIfEmpty(exchange.getResponse().bufferFactory().wrap(new byte[0]))
                .flatMap(dataBuffer -> {
                    byte[] bytes = new byte[dataBuffer.readableByteCount()];
                    dataBuffer.read(bytes);
                    DataBufferUtils.release(dataBuffer);

                    int checkLen = Math.min(bytes.length, MAX_BODY_CHECK_BYTES);
                    String bodyContent = new String(bytes, 0, checkLen, StandardCharsets.UTF_8);
                    if (XSS_PATTERN.matcher(bodyContent).find()) {
                        log.warn("检测到XSS（请求体），IP: {}, URI: {}",
                                originalRequest.getRemoteAddress(), originalRequest.getURI());
                        return blockResponse(exchange, XSS_BLOCK_MESSAGE);
                    }

                    ServerHttpRequest mutatedRequest = new ServerHttpRequestDecorator(originalRequest) {
                        @Override
                        public Flux<DataBuffer> getBody() {
                            // 每次调用重新 wrap（buffer 读取后即耗尽，重订阅需新实例）
                            return Flux.just(exchange.getResponse().bufferFactory().wrap(bytes));
                        }
                    };
                    return chain.filter(exchange.mutate().request(mutatedRequest).build());
                })
                .onErrorResume(org.springframework.core.io.buffer.DataBufferLimitException.class, e -> {
                    log.warn("请求体超过聚合上限 {} 字节，拒绝: URI: {}",
                            MAX_BODY_AGGREGATE_BYTES, originalRequest.getURI());
                    ServerHttpResponse response = exchange.getResponse();
                    response.setStatusCode(HttpStatus.PAYLOAD_TOO_LARGE);
                    response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
                    byte[] bytes = "{\"code\":413,\"message\":\"请求体过大\"}".getBytes(StandardCharsets.UTF_8);
                    return response.writeWith(Mono.just(response.bufferFactory().wrap(bytes)));
                });
    }

    /**
     * 检测查询参数中的 XSS
     */
    private String detectXss(MultiValueMap<String, String> queryParams) {
        for (List<String> values : queryParams.values()) {
            for (String value : values) {
                String decoded = decodeIfNeeded(value);
                if (decoded != null && XSS_PATTERN.matcher(decoded).find()) {
                    return XSS_BLOCK_MESSAGE;
                }
            }
        }
        return null;
    }

    // 跳过 XSS 检测的请求头（这些头的值经常包含类似 XSS 模式的子串，导致误判）
    private static final Set<String> HEADER_XSS_SKIP = Set.of(
            "cookie", "authorization", "proxy-authorization", "www-authenticate",
            "sec-ch-ua", "sec-ch-ua-mobile", "sec-ch-ua-platform"
    );

    /**
     * 检测请求头中的 XSS
     */
    private String detectHeaderXss(HttpHeaders headers) {
        // Spring 7 HttpHeaders: use headerNames() + get() instead of Map methods
        for (String name : headers.headerNames()) {
            // 跳过易误判的标准头（Cookie 中的 session_expiry= 等会触发 on\w+= 误报）
            if (HEADER_XSS_SKIP.contains(name.toLowerCase())) {
                continue;
            }
            List<String> values = headers.get(name);
            if (values != null) {
                for (String value : values) {
                    String decoded = decodeIfNeeded(value);
                    if (decoded != null && XSS_PATTERN.matcher(decoded).find()) {
                        return XSS_BLOCK_MESSAGE;
                    }
                }
            }
        }
        return null;
    }

    private String decodeIfNeeded(String content) {
        if (content == null || content.isEmpty()) {
            return content;
        }
        // 最多解码两层，防御双重编码（%253Cscript%253E）绕过
        return safeDecode(safeDecode(content));
    }

    private String safeDecode(String content) {
        if (content == null || content.isEmpty()) {
            return content;
        }
        try {
            return URLDecoder.decode(content, StandardCharsets.UTF_8.name());
        } catch (Exception e) {
            return content;
        }
    }

    private Mono<Void> blockResponse(ServerWebExchange exchange, String threatType) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.FORBIDDEN);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        String timestamp = LocalDateTime.now(TimeZones.CN).format(TIMESTAMP_FORMAT);
        String body = String.format(
                "{\"code\":403,\"message\":\"检测到安全威胁: %s\",\"data\":null,\"timestamp\":\"%s\"}",
                threatType, timestamp);
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        return response.writeWith(Mono.just(response.bufferFactory().wrap(bytes)));
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 2;
    }

    /**
     * CSRF 兜底校验：写方法携带 Origin/Referer 时，其主机名必须与请求 Host 的主机名一致（同源，忽略端口——
     * 代理/端口映射下网关收到的 Host 无对外端口）。头缺省（服务间调用、curl、E2E 等非浏览器客户端）放行；
     * SM4 加密请求体本身已阻断跨站伪造，本校验仅为纵深防御。//@AI-GEN:2026-10-27 [NEW] by [GLM] ZR
     * 2026-10-28 [FIX]: 端口比对误伤登录（Referer:3443 vs Host 无端口）——改仅比主机名
     * 2026-11-15 [FIX] by [GLM] CHB（COD-AUTH-05）：字面量 {@code null} 源（沙箱 iframe /
     * 跨源重定向，浏览器会发 {@code Origin: null}）与解析不出主机的带值头，
     * 旧实现经 {@code uri.getHost() == null} 分支被<b>无条件跳过校验</b>（fail-open）。
     * 现改为按配置处理：默认视为跨站拒绝；仅当运维显式配置
     * {@code gateway.security-check.allow-null-origin=true} 时恢复放行（Origin 与 Referer 口径一致）。
     */
    private String checkSameOrigin(org.springframework.http.server.reactive.ServerHttpRequest request) {
        var hostHeader = request.getHeaders().getHost();
        String host = hostHeader == null ? null : hostHeader.getHostName().toLowerCase(java.util.Locale.ROOT);
        for (String h : new String[]{"Origin", "Referer"}) {
            String v = request.getHeaders().getFirst(h);
            if (v == null || v.isBlank()) {
                // 未携带该头：非浏览器客户端，不校验（保持服务间调用/E2E 兼容）
                continue;
            }
            String block = checkSourceHeader(host, h, v);
            if (block != null) {
                return block;
            }
        }
        return null;
    }

    /**
     * 单个 Origin/Referer 头值校验：返回 null 表示放行（含配置放行），否则返回拦截原因。
     * 字面量 "null" 源（沙箱 iframe、跨源重定向、file://）：显式拒绝，不再跳过（2026-11-15 FIX）。
     */
    private String checkSourceHeader(String host, String h, String v) {
        String value = v.trim();
        if ("null".equalsIgnoreCase(value)) {
            return securityCheckProperties.isAllowNullOrigin() ? null : h + " 空源(null): " + v;
        }
        try {
            java.net.URI uri = java.net.URI.create(value);
            String originHost = uri.getHost();
            if (originHost == null || originHost.isBlank()) {
                // 带值但解析不出主机（无 scheme 相对形式等）：与跨站同等对待，不再跳过
                return securityCheckProperties.isAllowNullOrigin() ? null : h + " 无法解析主机: " + v;
            }
            originHost = originHost.toLowerCase(java.util.Locale.ROOT);
            if (host == null || !host.equalsIgnoreCase(originHost)) {
                return h + " 跨站: " + v;
            }
            return null;
        } catch (Exception e) {
            return h + " 格式非法: " + v;
        }
    }
}
