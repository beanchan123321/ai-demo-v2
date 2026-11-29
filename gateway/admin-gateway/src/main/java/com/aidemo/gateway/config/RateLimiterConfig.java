package com.aidemo.gateway.config;

import com.aidemo.gateway.filter.AuthFilter;
import com.aidemo.gateway.filter.ClientIpUtil;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * 网关限流配置 — 基于 Redis 令牌桶算法（等保2.0 限流/熔断要求）
 *
 * <p>提供两种 KeyResolver：
 * <ul>
 *   <li>ipKeyResolver — 已认证请求按网关校验后的用户 ID 限流，未认证（白名单/匿名）按
 *       可信代理门控解析出的客户端 IP 限流（默认）；</li>
 *   <li>userKeyResolver — 纯按认证用户 ID 限流（备选）。</li>
 * </ul>
 *
 * <p>身份红线：限流键不得读入站 {@code X-User-Id} 头（旧实现直接读它作为限流键，
 * 该头在进入网关时是客户端可任意伪造的输入（AuthFilter 入口才剥离并回写），
 * 攻击者每请求换一个随机 X-User-Id 即可获得独立令牌桶，限流被完全绕过。
 * 现改为只读 {@link AuthFilter#AUTH_USER_ID_ATTR} exchange 属性——该属性只可能由
 * 本网关 AuthFilter 在 token 校验通过后写入（入站身份头一律先剥离），
 * 取不到（白名单/未认证请求）时回退 {@link ClientIpUtil} 解析的客户端 IP。
 */
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S2211 lambda 显式参数类型 / S1774 三元拆解（userKeyResolver、resolveKey，行为保持）
@Configuration
public class RateLimiterConfig {

    private final AuthProperties authProperties;

    public RateLimiterConfig(AuthProperties authProperties) {
        this.authProperties = authProperties;
    }

    /**
     * 限流键（默认）：认证用户 → {@code user:<userId>}（取自 AuthFilter 写入的
     * exchange 属性，非入站头）；未认证/白名单 → 客户端真实 IP（trusted-walk 解析）。
     */
    @Bean
    @Primary
    public KeyResolver ipKeyResolver() {
        return (ServerWebExchange exchange) -> Mono.just(resolveKey(exchange));
    }

    /**
     * 按用户 ID 限流 — 需认证后生效（备选方案）；同样只采信网关校验后的身份属性，
     * 未认证请求统一归入 {@code anonymous} 桶。
     */
    @Bean
    public KeyResolver userKeyResolver() {
        return (ServerWebExchange exchange) -> {
            String key = resolveKey(exchange);
            String resolved;
            if (key.startsWith("user:")) {
                resolved = key;
            } else {
                resolved = "anonymous";
            }
            return Mono.just(resolved);
        };
    }

    /**
     * 限流键解析：优先 AuthFilter 校验后写入的身份属性（带 {@code user:} 前缀，
     * 避免与 IP 键空间互撞）；否则回退客户端 IP。
     *
     * @param exchange 当前请求上下文
     * @return 限流键：{@code user:<userId>} 或客户端 IP 或 {@code unknown}
     */
    private String resolveKey(ServerWebExchange exchange) {
        String userId = exchange.getAttribute(AuthFilter.AUTH_USER_ID_ATTR);
        if (userId != null && !userId.isBlank()) {
            return "user:" + userId;
        }
        // 白名单/未认证请求：按客户端真实 IP 限流（trusted-proxies 门控，防 XFF 伪造换桶绕过）
        String ip = ClientIpUtil.resolveClientIp(exchange.getRequest(), authProperties.getTrustedProxies());
        String resolved;
        if (ip != null && !ip.isBlank()) {
            resolved = ip;
        } else {
            resolved = "unknown";
        }
        return resolved;
    }
}
