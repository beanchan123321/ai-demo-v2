package com.aidemo.common.filter;

import com.aidemo.common.auth.InternalAuthToken;
import com.aidemo.common.util.ServletRequestUtil;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * 【等保2.0】服务间内部鉴权（servlet 服务通用）。
 *
 * <p>放行条件（满足其一）：
 * <ol>
 *   <li>请求头 {@code X-Internal-Token} 与 {@code aidemo.internal-token} 定长比较一致 —— 网关或合法服务间调用；</li>
 *   <li>路径命中放行清单 {@code aidemo.internal-auth.allow-path-prefixes}（默认 {@code /actuator,/error}）。</li>
 * </ol>
 * 其余（内网直连服务端口、伪造设备/第三方请求）一律 403。
 *
 * <p><b>开关语义（B2-A1 改造）</b>：{@code aidemo.internal-auth.enabled} 缺省即开启
 * （{@code matchIfMissing = true}）。改造前该键从未在任何配置中设置，过滤器实际从未生效——
 * 所谓「服务间鉴权」形同虚设。现在默认开启，未注入令牌时全部拒绝（fail-closed），
 * 只有运维显式置 {@code false}（本地单服务调试）才退回旧行为并打 WARN。
 *
 * <p><b>身份头守卫（B2-A3）</b>：另注册 {@code identityHeaderGuardFilter}（order 0），
 * 对携带 {@code X-User-Id}/{@code X-Operator-Id} 但签名缺失或非法的请求直接 401。
 * 全部 Controller 仍按原方式读取身份头，但由于污染头到不了业务层，等价于「统一取用户」且覆盖后续新增接口。
 *
 * <p>WebFlux 网关不加载本类（@ConditionalOnClass Servlet 守卫，同 GlobalExceptionHandler 模式）。
 */
@Slf4j
@Configuration
@ConditionalOnClass(name = "jakarta.servlet.http.HttpServletRequest")
@ConditionalOnProperty(name = "aidemo.internal-auth.enabled", havingValue = "true", matchIfMissing = true)
public class InternalAuthFilterConfig {

    private static final List<String> DEFAULT_ALLOW_PREFIXES = List.of("/actuator", "/error");

    /** 守卫/鉴权失败对应的 HTTP 状态码 */
    private static final int HTTP_UNAUTHORIZED = 401;
    private static final int HTTP_FORBIDDEN = 403;

    @Bean
    public FilterRegistrationBean<OncePerRequestFilter> identityHeaderGuardFilter(
            @Value("${aidemo.internal-auth.allow-path-prefixes:/actuator,/error}") String allowPrefixes) {
        final List<String> allow = parsePrefixes(allowPrefixes);
        FilterRegistrationBean<OncePerRequestFilter> reg = new FilterRegistrationBean<>();
        reg.setFilter(new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                            FilterChain chain) throws IOException, ServletException {
                String path = request.getRequestURI();
                if (pathAllowed(path, allow) || ServletRequestUtil.identityHeadersTrusted(request)) {
                    chain.doFilter(request, response);
                    return;
                }
                log.warn("[IdentityHeaderGuard] 身份头签名缺失/非法，拒绝请求：path={}, remote={}",
                        path, request.getRemoteAddr());
                response.setStatus(HTTP_UNAUTHORIZED);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write(
                        "{\"code\":401,\"message\":\"invalid identity signature\",\"success\":false}");
            }
        });
        reg.addUrlPatterns("/*");
        reg.setOrder(0);
        reg.setName("identityHeaderGuardFilter");
        return reg;
    }

    @Bean
    public FilterRegistrationBean<OncePerRequestFilter> internalAuthFilter(
            @Value("${aidemo.internal-auth.allow-path-prefixes:/actuator,/error}") String allowPrefixes) {
        final List<String> allow = parsePrefixes(allowPrefixes);
        FilterRegistrationBean<OncePerRequestFilter> reg = new FilterRegistrationBean<>();
        reg.setFilter(new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                            FilterChain chain) throws IOException, ServletException {
                String path = request.getRequestURI();
                // 【等保2.0】仅以共享令牌为信任依据；X-Gateway-Verified 可被外部伪造，不再单独放行
                boolean allowed = pathAllowed(path, allow)
                        || InternalAuthToken.matches(request.getHeader("X-Internal-Token"));
                if (allowed) {
                    chain.doFilter(request, response);
                    return;
                }
                response.setStatus(HTTP_FORBIDDEN);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"code\":403,\"message\":\"internal auth failed\",\"success\":false}");
            }
        });
        reg.addUrlPatterns("/*");
        reg.setOrder(1); // 尽早执行
        reg.setName("internalAuthFilter");
        return reg;
    }

    private static List<String> parsePrefixes(String raw) {
        if (raw == null || raw.isBlank()) {
            return DEFAULT_ALLOW_PREFIXES;
        }
        List<String> parsed = Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        if (parsed.isEmpty()) {
            return DEFAULT_ALLOW_PREFIXES;
        }
        return parsed;
    }

    // 放行匹配必须是精确路径或目录前缀，消除前缀超集豁免：否则 /api/.../receiveXXX 也会命中
    // /api/.../receive 的匿名放行与身份头守卫旁路，任何以放行条目开头的未来端点会静默变成匿名可达。
    // 语义：条目匹配「条目本身」或「条目 + / 开头的子路径」（/actuator → /actuator/health，/actuatorX 不放行）。
    static boolean pathAllowed(String path, List<String> allow) {
        for (String entry : allow) {
            if (path.equals(entry)) {
                return true;
            }
            String dirPrefix;
            if (entry.endsWith("/")) {
                dirPrefix = entry;
            } else {
                dirPrefix = entry + "/";
            }
            if (path.startsWith(dirPrefix)) {
                return true;
            }
        }
        return false;
    }
}
