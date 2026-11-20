//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3776：filter 拆出豁免判定/加密写出/超限中止私有方法（super.writeWith ≡ delegate.writeWith，行为逐句等价）
//@AI-GEN:2026-10-23 [NEW] by [GLM] CHB
package com.aidemo.gateway.filter;

import com.aidemo.common.config.SecurityProperties;
import com.aidemo.common.util.Sm4Util;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.reactivestreams.Publisher;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.http.server.reactive.ServerHttpResponseDecorator;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * SM4 响应加密过滤器（下行链路，与上行 Sm4DecryptFilter 配对实现双向加密）
 *
 * 开关：Nacos {@code aidemo.security.sm4-response-encryption}（默认关闭）。
 * 注意：实测该开关经 Nacos 动态修改后 @ConfigurationProperties 不会被 rebind
 * （RefreshEvent 的 changed keys 为空），需重启网关生效。
 * 开启后，网关把 /api/** 下游服务的 JSON 响应整体加密为
 * {@code Base64(ivHex + cipherHex)}（与前端 sm-crypto 互通格式），
 * 并将响应头改为 {@code Content-Type: text/plain} + {@code X-Encrypt-Type: SM4+BASE64}，
 * 前端响应拦截器按该头解密。
 *
 * 不加密的响应（保证功能不受影响）：
 * <ul>
 *   <li>SSE 流（text/event-stream）——AI 对话逐 token 输出，逐块加密会破坏流式语义；</li>
 *   <li>二进制（Excel/Word/zip/图片等非 JSON、非 text/plain 内容类型）——前端按 Blob 下载；</li>
 *   <li>空响应体（204/304 等）；</li>
 *   <li>超过 {@code aidemo.security.sm4-response-encrypt-max-bytes}（默认 256KB）的大响应——
 *       加密缓冲链路有约 9 倍堆内存放大，明文透传防止 dashboard 并发大响应打爆网关堆（前端按头自适应）；</li>
 *   <li>非 /api/ 路径。</li>
 * </ul>
 *
 * 网关自身的短路拒绝（Sm4DecryptFilter 400 / SecurityCheckFilter 400 / AuthFilter 401）
 * 优先级高于本过滤器（order 更小），响应体保持明文，前端无加密头时按明文处理，天然兼容。
 *
 * 此应用层加密不替代 HTTPS/TLS。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class Sm4ResponseEncryptFilter implements GlobalFilter, Ordered {

    private static final String ENCRYPT_TYPE_HEADER = "X-Encrypt-Type";

    private final SecurityProperties securityProperties;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getURI().getPath();

        if (!path.startsWith("/api/")) {
            return chain.filter(exchange);
        }
        // 开关值随启动绑定；Nacos 运行期修改不会 rebind（见类注释），需重启网关生效
        if (!Boolean.TRUE.equals(securityProperties.getSm4ResponseEncryption())) {
            return chain.filter(exchange);
        }
        // 【等保例外】发布 API 外部调用端点豁免加密：外部消费方无 SM4 密钥，密文对其无意义
        if (isExcludedFromEncryption(path)) {
            return chain.filter(exchange);
        }

        // 去掉 Accept-Encoding：下游若返回 gzip，密文与 Content-Encoding 会不一致且前端无法解密
        ServerHttpRequest request = exchange.getRequest().mutate()
                .headers(headers -> headers.remove(HttpHeaders.ACCEPT_ENCODING))
                .build();
        ServerWebExchange mutated = exchange.mutate().request(request).build();

        ServerHttpResponseDecorator decorated = new ServerHttpResponseDecorator(mutated.getResponse()) {
            @Override
            public Mono<Void> writeWith(Publisher<? extends DataBuffer> body) {
                MediaType contentType = getDelegate().getHeaders().getContentType();
                if (!isEncryptableContentType(contentType)) {
                    return super.writeWith(body);
                }

                // 【等保2.0 B2-B1】禁止无界缓冲：改造前 DataBufferUtils.join(body) 会把整包响应读进堆，
                // 100MB 响应（或攻击者构造的分块大响应）可把网关打到 OOM。
                // 现在先按 Content-Length 预判——超阈值直接流式透传、零缓冲；未声明长度时用有界 join，
                // 上限 = 阈值 + 1 字节，超出即放弃加密而不会撑爆堆。
                long maxBytes = securityProperties.getSm4ResponseEncryptMaxBytes();
                long declaredLength = getDelegate().getHeaders().getContentLength();
                if (declaredLength > maxBytes) {
                    log.info("SM4响应加密跳过(Content-Length {}B 超阈值 {}B，流式透传): {}",
                            declaredLength, maxBytes, path);
                    return super.writeWith(body);
                }
                int joinLimit = (int) Math.min(maxBytes + 1L, Integer.MAX_VALUE - 8L);

                return DataBufferUtils.join(body, joinLimit)
                        .defaultIfEmpty(getDelegate().bufferFactory().wrap(new byte[0]))
                        .flatMap(buffer -> encryptBufferedBody(getDelegate(), path, maxBytes, buffer))
                        .onErrorResume(DataBufferLimitException.class, e -> abortOversizedResponse(path, maxBytes));
            }
        };

        return chain.filter(mutated.mutate().response(decorated).build());
    }

    /**
     * 豁免前缀判定（S3776 提取）。
     * //@AI-GEN:2026-10-28 [NEW] by [GLM] ZR
     * //@AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题46）豁免前缀先归一化再比较：去除尾部 "/"（长度>1 时）。
     *     旧实现裸 startsWith(excluded)，配置写成 /xxx/open/ 时端点本体 /xxx/open 不命中，
     *     外部消费方收到无法解密的 SM4 密文（静默失效）；归一化后同类尾斜杠笔误天然免疫，
     *     也覆盖 Nacos 侧尚未重发布前的存量尾斜杠配置。依据：传输加密域（豁免清单命中语义）。
     */
    private boolean isExcludedFromEncryption(String path) {
        for (String excluded : securityProperties.getSm4ResponseEncryptExcludePaths()) {
            String normalized = normalizeExclusion(excluded);
            if (normalized != null && path.startsWith(normalized)) {
                return true;
            }
        }
        return false;
    }

    /** 豁免条目归一化：去除尾部 "/"（长度>1 时）；空条目返回 null（跳过） */
    private static String normalizeExclusion(String excluded) {
        if (excluded == null || excluded.isEmpty()) {
            return null;
        }
        return excluded.length() > 1 && excluded.endsWith("/")
                ? excluded.substring(0, excluded.length() - 1)
                : excluded;
    }

    /**
     * 对已聚合的响应体加密或按阈值明文透传（S3776：从 flatMap lambda 提取）。
     * 注：装饰器的 super.writeWith 即转发 delegate.writeWith，二者等价，故此处直接写 delegate。
     */
    private Mono<Void> encryptBufferedBody(ServerHttpResponse delegate, String path, long maxBytes, DataBuffer buffer) {
        byte[] bytes = new byte[buffer.readableByteCount()];
        buffer.read(bytes);
        DataBufferUtils.release(buffer);

        // 空响应体（204/304 等）没有内容可加密，也不写任何字节
        if (bytes.length == 0) {
            return Mono.empty();
        }

        // 超过阈值的大响应跳过加密、明文透传：加密链路（byte[]→String→hex→Base64）
        // 峰值占用约为明文的 9 倍，dashboard 并发大响应会打爆网关堆；
        // 前端拦截器按 X-Encrypt-Type 头判断，无头自动按明文处理
        if (bytes.length > maxBytes) {
            log.info("SM4响应加密跳过(超阈值明文透传): {} 明文 {}B > 阈值 {}B", path, bytes.length, maxBytes);
            return delegate.writeWith(Mono.just(delegate.bufferFactory().wrap(bytes)));
        }
        return writeEncryptedBody(delegate, path, bytes);
    }

    /** 加密响应体并改写响应头（Content-Type: text/plain + X-Encrypt-Type: SM4+BASE64） */
    private Mono<Void> writeEncryptedBody(ServerHttpResponse delegate, String path, byte[] bytes) {
        try {
            String plain = new String(bytes, StandardCharsets.UTF_8);
            // requireSm4Mac=true 时密文自动附带 HMAC-SM3 认证码（前端 sm4.js 同步校验）
            String cipherHex = Sm4Util.encryptToIvPrefixedHex(
                    plain, securityProperties.getSm4(),
                    Boolean.TRUE.equals(securityProperties.getRequireSm4Mac()));
            byte[] encrypted = Base64.getEncoder()
                    .encode(cipherHex.getBytes(StandardCharsets.UTF_8));

            HttpHeaders headers = delegate.getHeaders();
            headers.set(ENCRYPT_TYPE_HEADER, "SM4+BASE64");
            headers.setContentType(MediaType.TEXT_PLAIN);
            headers.setContentLength(encrypted.length);
            headers.remove(HttpHeaders.CONTENT_ENCODING);

            log.debug("SM4响应加密成功: {} 明文 {}B → 密文 {}B",
                    path, bytes.length, encrypted.length);
            return delegate.writeWith(Mono.just(delegate.bufferFactory().wrap(encrypted)));
        } catch (Exception e) {
            log.error("SM4响应加密失败: {}", path, e);
            return Mono.error(new RuntimeException("响应加密失败: " + e.getMessage(), e));
        }
    }

    /**
     * 未声明 Content-Length 且实际体量超过阈值+1：缓冲区已随异常释放，
     * 原始流无法重放，只能中断本次响应（改造前此场景是整包进堆，风险更高）。
     * 已知长度的响应在前面已被 Content-Length 预判拦截，不会走到这里。
     */
    private Mono<Void> abortOversizedResponse(String path, long maxBytes) {
        log.error("SM4响应加密放弃：未声明长度且超过阈值 {}B，已中断响应 path={}", maxBytes, path);
        return Mono.error(new IllegalStateException(
                "response exceeds sm4 encryption threshold without Content-Length"));
    }

    /**
     * 只加密文本类响应：JSON（含 application/*+json）与 text/plain。
     * SSE、二进制下载（octet-stream、office 文档、图片等）一律放行原文。
     */
    private boolean isEncryptableContentType(MediaType contentType) {
        if (contentType == null) {
            return false;
        }
        return contentType.includes(MediaType.APPLICATION_JSON)
                || contentType.includes(MediaType.TEXT_PLAIN)
                || contentType.getSubtype() != null && contentType.getSubtype().endsWith("+json");
    }

    @Override
    public int getOrder() {
        // 在 AuthFilter (HIGHEST_PRECEDENCE + 3) 之后：网关自身 401/400 短路响应保持明文，
        // 仅加密成功转发到下游服务的响应体
        return Ordered.HIGHEST_PRECEDENCE + 4;
    }
}
