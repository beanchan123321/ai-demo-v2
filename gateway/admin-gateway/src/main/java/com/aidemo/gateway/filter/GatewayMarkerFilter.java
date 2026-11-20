//@AI-GEN:2026-10-27 [NEW] by [GLM] ZR
package com.aidemo.gateway.filter;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * 【等保2.0】内部鉴权标记：网关代理的请求统一注入 X-Gateway-Verified 头，
 * 下游服务的 InternalAuthFilter 凭该头放行"已经网关鉴权"的流量；
 * 无此头的请求（服务间直连/内网直连）须携带 X-Internal-Token 共享密钥，否则 403。
 */
@Component
public class GatewayMarkerFilter implements GlobalFilter, Ordered {

    public static final String MARKER_HEADER = "X-Gateway-Verified";
    public static final String MARKER_VALUE = "1";
    public static final String TOKEN_HEADER = "X-Internal-Token";

    /** 服务间共享令牌：网关与下游服务必须配置同一值（环境变量 AIDEMO_INTERNAL_TOKEN） */
    private final String internalToken;

    public GatewayMarkerFilter(
            @org.springframework.beans.factory.annotation.Value("${aidemo.internal-token:}") String internalToken) {
        this.internalToken = internalToken;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerWebExchange mutated = exchange.mutate()
                .request(r -> r.headers(h -> {
                    // 【等保2.0】先剥离外部伪造值再注入可信值，防止外部直传内部鉴权头
                    h.remove(MARKER_HEADER);
                    h.remove(TOKEN_HEADER);
                    h.set(MARKER_HEADER, MARKER_VALUE);
                    if (internalToken != null && !internalToken.isBlank()) {
                        h.set(TOKEN_HEADER, internalToken);
                    }
                }))
                .build();
        return chain.filter(mutated);
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE; // 最先注入，后续过滤器与下游均可见
    }
}
