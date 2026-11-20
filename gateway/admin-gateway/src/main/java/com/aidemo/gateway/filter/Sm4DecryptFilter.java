//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3776：filter 拆出强制加密策略/内容类型判定/解密转发私有方法（判定顺序、日志与响应语义不变）
//@AI-GEN:2026-10-23 [MOD] by [GLM] CHB
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB chunked DELETE/PATCH 不再绕过（Transfer-Encoding 判定补齐）；强制加密白名单改用解码+段校验后的归一化路径（COD-INPUT-01）
package com.aidemo.gateway.filter;

import com.aidemo.common.config.SecurityProperties;
import com.aidemo.common.util.Sm4Util;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.core.io.buffer.DefaultDataBufferFactory;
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
import java.util.Base64;
import java.util.List;

/**
 * SM4 解密过滤器（统一处理 SM4 和 SM4+BASE64）
 * 负责将加密的请求体解密为原始内容
 *
 * 当 aidemo.security.require-sm4-encryption=true 时，
 * 所有适用的写请求必须携带 X-Encrypt-Type: SM4 请求头，否则拒绝。
 * 此应用层加密不替代 HTTPS/TLS；TLS 必须覆盖请求与响应、URL 参数及静态资源。
 *
 * 【带请求体的 DELETE / PATCH】HTTP 语义上 DELETE、PATCH 同样可以携带
 * application/json 请求体（历史上如 {@code DELETE /api/knowledge/documents/batch} 的 id 列表；
 * 该类写接口现已统一为 {@code POST .../batch-delete}，DELETE/PATCH 分支仅作旧客户端兜底）。
 * 这类请求与 POST/PUT 一样属于写操作、一样需要解密，早期实现只按方法名放行 POST/PUT，
 * 导致「加密的 DELETE 请求体」被原样透传（服务端 @RequestBody 解析失败，报
 * "Required request body is missing"）。因此这里改为：POST/PUT 总是处理；
 * DELETE/PATCH 在携带请求体（Content-Length > 0）时一并处理。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class Sm4DecryptFilter implements GlobalFilter, Ordered {

    private final SecurityProperties securityProperties;

    // 请求体聚合上限：SM4 解密需在堆内缓冲全量密文，必须设上限防超大 body 打爆网关内存
    private static final int MAX_BODY_AGGREGATE_BYTES = 10 * 1024 * 1024;

    /**
     * 获取 SM4 密钥
     * sm-crypto 要求密钥是 32 个字符的16进制字符串（代表16字节）
     */
    private String getSm4Key() {
        return securityProperties.getSm4();
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();

        // 只处理带请求体的写请求（POST/PUT 总是处理；DELETE/PATCH 需要确实带体）
        if (!needsBodyHandling(request)) {
            return chain.filter(exchange);
        }

        // 检查是否包含 SM4 加密标识
        String encryptType = request.getHeaders().getFirst("X-Encrypt-Type");
        boolean hasSm4Header = "SM4".equalsIgnoreCase(encryptType) || "SM4+BASE64".equalsIgnoreCase(encryptType);

        // 显式配置的应用层请求体加密策略；devMode 不再隐式控制安全策略。
        if (Boolean.TRUE.equals(securityProperties.getRequireSm4Encryption()) && !hasSm4Header) {
            return enforceMandatoryEncryption(exchange, request, chain);
        }

        if (!hasSm4Header) {
            return chain.filter(exchange);
        }

        if (!isSupportedContentEncoding(request)) {
            return chain.filter(exchange);
        }

        return decryptAndForward(exchange, request, chain, "SM4+BASE64".equalsIgnoreCase(encryptType));
    }

    /**
     * 【2026-11-15 FIX】强制加密模式：白名单匹配前先归一化路径（与 AuthFilter 同口径：多重解码还原 +
     * 点段/双斜杠/反斜杠段校验），再用解码后路径匹配白名单——
     * 旧实现直接用 URI 原始路径（保留 %2e%2e 等编码），编码变体可造成
     * 白名单命中语义与 AuthFilter 不一致。
     */
    private Mono<Void> enforceMandatoryEncryption(ServerWebExchange exchange, ServerHttpRequest request,
                                                  GatewayFilterChain chain) {
        String method = request.getMethod().name();
        String rawPath = request.getURI().getPath();
        String path;
        try {
            path = AuthFilter.decodePath(rawPath);
        } catch (IllegalArgumentException e) {
            log.warn("【SM4强制加密】非法编码路径，拒绝: {}", rawPath);
            return writeFriendlyError(exchange, HttpStatus.BAD_REQUEST, "非法请求路径");
        }
        if (AuthFilter.isSuspiciousPath(path)) {
            log.warn("【SM4强制加密】可疑路径（点段/双斜杠/反斜杠），拒绝: {} {}", method, rawPath);
            return writeFriendlyError(exchange, HttpStatus.BAD_REQUEST, "非法请求路径");
        }
        // 白名单路径由 Nacos aidemo.security.sm4-whitelist-paths 配置（登出、注册、健康检查等）；
        // 登录不在白名单，凭据必须加密
        if (isWhitelistPath(path)) {
            return chain.filter(exchange);
        }
        log.warn("【SM4强制加密】请求未携带SM4加密标识，拒绝访问: {} {}", method, path);
        return rejectWithoutEncryption(exchange);
    }

    /** 仅处理 JSON / 纯文本请求体（其余 Content-Type 原样放行） */
    private static boolean isSupportedContentEncoding(ServerHttpRequest request) {
        MediaType contentType = request.getHeaders().getContentType();
        return contentType != null
                && (contentType.includes(MediaType.APPLICATION_JSON)
                    || contentType.includes(MediaType.TEXT_PLAIN));
    }

    /**
     * 聚合完整密文 → 解密 → 以解密后的 body 重建请求转发。
     */
    private Mono<Void> decryptAndForward(ServerWebExchange exchange, ServerHttpRequest request,
                                         GatewayFilterChain chain, boolean isBase64Encoded) {
        // 读取并解密请求体
        //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（空请求体修复：join 对空体返回空 Mono，
        // flatMap 不执行导致 chain.filter 永不调用，网关直接回 200 空响应且不转发下游，
        // 所有无 body 的 POST/PUT（启停/立即执行/重置计数等）被静默吞掉。
        // 补 defaultIfEmpty 占位空 buffer，空体时直接放行不解密。）
        return DataBufferUtils.join(request.getBody(), MAX_BODY_AGGREGATE_BYTES)
                .defaultIfEmpty(new DefaultDataBufferFactory().wrap(new byte[0]))
                .flatMap(dataBuffer -> decryptPayload(exchange, request, chain, dataBuffer, isBase64Encoded))
                .onErrorResume(org.springframework.core.io.buffer.DataBufferLimitException.class, e -> {
                    log.warn("加密请求体超过聚合上限 {} 字节，拒绝: {}", MAX_BODY_AGGREGATE_BYTES,
                            request.getURI().getPath());
                    return writeFriendlyError(exchange, HttpStatus.PAYLOAD_TOO_LARGE, "请求体过大");
                });
    }

    /** 单个聚合 buffer 的解密与转发（S3776：从 flatMap lambda 提取为独立方法） */
    private Mono<Void> decryptPayload(ServerWebExchange exchange, ServerHttpRequest request,
                                      GatewayFilterChain chain, DataBuffer dataBuffer, boolean isBase64Encoded) {
        byte[] bytes = new byte[dataBuffer.readableByteCount()];
        dataBuffer.read(bytes);
        DataBufferUtils.release(dataBuffer);

        if (bytes.length == 0) {
            // 空请求体无需解密，携带了加密标识即满足等保校验，直接转发
            return chain.filter(exchange);
        }

        String body = new String(bytes, StandardCharsets.UTF_8);
        log.debug("接收到的原始数据长度: {}", body.length());

        try {
            // SM4 解密（sm-crypto 格式：IV + ciphertext [+ HMAC-SM3 MAC]，EtM 先验 MAC 再解密）
            String decryptedBody = decryptBody(body, bytes, isBase64Encoded);

            // 创建新的请求（每次 getBody 重新 wrap：DataBuffer 读取后即耗尽，重订阅需新实例）
            ServerHttpRequestDecorator decorator =
                    buildDecryptedRequest(request, decryptedBody.getBytes(StandardCharsets.UTF_8));
            return chain.filter(exchange.mutate().request(decorator).build());
        } catch (Exception e) {
            // 【渗透测试-错误信息泄露整改】crypto 细节（密钥/格式/堆栈）只进网关日志，
            // 对客户端统一返回友好 400，避免默认错误报文泄露内部信息
            log.error("解密失败: {}", e.getMessage(), e);
            return writeFriendlyError(exchange, HttpStatus.BAD_REQUEST,
                    "数据校验失败，请刷新页面后重试");
        }
    }

    /** SM4+BASE64 形态先 Base64 解码再走 sm-crypto EtM 解密；debug 日志口径与重构前一致 */
    private String decryptBody(String body, byte[] rawBytes, boolean isBase64Encoded) {
        String payload = body;
        if (isBase64Encoded) {
            byte[] decodedBytes = Base64.getDecoder().decode(payload);
            payload = new String(decodedBytes, StandardCharsets.UTF_8);
            log.debug("Base64解码成功，解码前长度: {}, 解码后长度: {}",
                    rawBytes.length, decodedBytes.length);
        }
        String decryptedBody = Sm4Util.decryptWithIvPrefix(payload, getSm4Key(),
                Boolean.TRUE.equals(securityProperties.getRequireSm4Mac()));
        log.debug("SM4解密成功，原文长度: {}, 密文长度: {}",
                decryptedBody.length(), payload.length());
        return decryptedBody;
    }

    /** 以解密后的内容重建请求：改写 Content-Type 为 application/json 并更新 Content-Length */
    private static ServerHttpRequestDecorator buildDecryptedRequest(ServerHttpRequest request, byte[] forwardBytes) {
        return new ServerHttpRequestDecorator(request) {
            @Override
            public Flux<DataBuffer> getBody() {
                return Flux.just(new DefaultDataBufferFactory().wrap(forwardBytes));
            }

            @Override
            public org.springframework.http.HttpHeaders getHeaders() {
                org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
                headers.putAll(super.getHeaders());
                // 修改 Content-Type 为 application/json
                headers.set(org.springframework.http.HttpHeaders.CONTENT_TYPE,
                          org.springframework.http.MediaType.APPLICATION_JSON_VALUE);
                // 更新 Content-Length
                headers.setContentLength(forwardBytes.length);
                return headers;
            }
        };
    }

    /**
     * 该方法是否需要按「带请求体的写请求」处理。
     *
     * <p>POST/PUT 一律处理（含空体，用于等保加密标识校验）；
     * DELETE/PATCH 仅在携带请求体时处理——惯例上 DELETE 不带体
     * （{@code DELETE /documents/{id}} 之类），带体则说明是批量写操作。
     *
     * <p>【2026-11-15 FIX】判定依据由「仅 {@code Content-Length > 0}」补齐为
     * 「{@code Content-Length > 0} 或 {@code Transfer-Encoding: chunked}（大小写不敏感）」：
     * 分块传输的 DELETE/PATCH 无 Content-Length，旧实现直接跳过处理，
     * chunked 写请求体既不解密也不做强制加密校验，形成绕过面。
     */
    private boolean needsBodyHandling(ServerHttpRequest request) {
        String method = request.getMethod().name();
        if ("POST".equalsIgnoreCase(method) || "PUT".equalsIgnoreCase(method)) {
            return true;
        }
        if ("DELETE".equalsIgnoreCase(method) || "PATCH".equalsIgnoreCase(method)) {
            return request.getHeaders().getContentLength() > 0 || isChunked(request.getHeaders());
        }
        return false;
    }

    /**
     * 请求是否为分块传输（Transfer-Encoding 含 chunked，大小写不敏感；
     * HttpHeaders 按名取值本身已大小写不敏感）。
     */
    private static boolean isChunked(org.springframework.http.HttpHeaders headers) {
        String transferEncoding = headers.getFirst(org.springframework.http.HttpHeaders.TRANSFER_ENCODING);
        return transferEncoding != null
                && transferEncoding.toLowerCase(java.util.Locale.ROOT).contains("chunked");
    }

    /**
     * 白名单路径 - 不要求SM4加密。
     * 列表来自 Nacos aidemo.security.sm4-whitelist-paths（SecurityProperties 内置同款默认值兜底）。
     * 登录不得加入白名单：登录请求携带账号密码，强制模式下一并要求 SM4 加密。
     */
    private boolean isWhitelistPath(String path) {
        if (path == null) return false;
        List<String> whitelist = securityProperties.getSm4WhitelistPaths();
        if (whitelist == null || whitelist.isEmpty()) {
            return false;
        }
        // 与 AuthFilter 白名单同语义：精确匹配或前缀匹配（白名单路径后必须紧跟 "/"），
        // 防止 /api/admin/user/logoutAnything 命中 /api/admin/user/logout 绕过强制加密
        return whitelist.stream().anyMatch(whitePath -> {
            if (whitePath == null || whitePath.isBlank()) {
                return false;
            }
            String trimmed = whitePath.trim();
            return path.equals(trimmed) || path.startsWith(trimmed + "/");
        });
    }

    /**
     * 【等保2.0】拒绝未加密的请求
     */
    private Mono<Void> rejectWithoutEncryption(ServerWebExchange exchange) {
        return writeFriendlyError(exchange, HttpStatus.BAD_REQUEST,
                "安全策略要求所有请求必须使用SM4加密传输，请在请求头中添加 X-Encrypt-Type: SM4");
    }

    /**
     * 统一输出 Result 形状的友好 JSON 错误（细节只进日志，不回显内部信息）
     */
    private Mono<Void> writeFriendlyError(ServerWebExchange exchange, HttpStatus status, String message) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        String body = String.format("{\"code\":%d,\"message\":\"%s\",\"data\":null}", status.value(), message);
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        return response.writeWith(Mono.just(response.bufferFactory().wrap(bytes)));
    }

    @Override
    public int getOrder() {
        // 最高优先级，最先执行
        return Ordered.HIGHEST_PRECEDENCE;
    }
}