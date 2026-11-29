package com.aidemo.api.bi.filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
/**
 * 大屏公开链接限流过滤器。
 *
 * <p>【等保2.0 B3-12】{@code /api/bi/panel/view/**} 免登录，是唯一对外暴露的取数面：
 * 单个链接若被脚本高频拉取，会同时打满 data-bi 线程、Doris 连接与下游数据源。
 * 网关白名单只做鉴权放行，没有频率约束，因此在应用侧按「客户端 IP + 链接」维度做
 * 固定窗口计数（300 次/分钟，可用 {@code bi.public-link.rate-limit-per-minute} 调整）。
 *
 * <p>为什么不用网关 RequestRateLimiter：链接 token 在 path 中，网关 KeyResolver 需额外
 * 解析路径段；且该限流只应作用于公开链接，放在 data-bi 内可精确匹配前缀、生效范围最小。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PublicLinkRateLimitFilter extends OncePerRequestFilter {
    private static final String PUBLIC_LINK_PREFIX = "/panel/view/";
    private static final String RATE_LIMIT_KEY_PREFIX = "bi:link:rl:";
    /** INCR 与首次设 TTL 原子完成，避免 key 永不过期把链接永久限死 */
    private static final DefaultRedisScript<Long> RATE_LIMIT_SCRIPT = new DefaultRedisScript<>(
            "local c = redis.call('incr', KEYS[1]) "
                    + "if c == 1 then redis.call('expire', KEYS[1], ARGV[1]) end "
                    + "return c", Long.class);
    // by [GLM] CHB Sonar S109：HTTP 状态码与限流键哈希截取长度字面量提取常量
    private static final int HTTP_TOO_MANY_REQUESTS = 429;
    /** 限流键取哈希前 32 位十六进制字符 */
    private static final int RATE_LIMIT_KEY_HASH_LENGTH = 32;

    private final StringRedisTemplate redisTemplate;
    @Value("${bi.public-link.rate-limit-per-minute:300}")
    private int limitPerMinute;
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String uri = request.getRequestURI();
        if (!uri.contains(PUBLIC_LINK_PREFIX) || limitPerMinute <= 0) {
            filterChain.doFilter(request, response);
            return;
        }
        String key = RATE_LIMIT_KEY_PREFIX
                + sha256Hex(clientIp(request) + "|" + uri).substring(0, RATE_LIMIT_KEY_HASH_LENGTH);
        Long count = redisTemplate.execute(RATE_LIMIT_SCRIPT, List.of(key), "60");
        if (count != null && count > limitPerMinute) {
            log.warn("[PublicLinkRateLimit] 限流命中, uri={}, ip={}, count={}", uri, clientIp(request), count);
            response.setStatus(HTTP_TOO_MANY_REQUESTS);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"code\":429,\"message\":\"请求过于频繁，请稍后重试\",\"data\":null}");
            return;
        }
        filterChain.doFilter(request, response);
    }
    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            // 取最左侧地址；网关会覆盖该头，避免客户端自带伪造值影响分桶
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
    private static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }
}
