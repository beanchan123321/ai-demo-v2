package com.aidemo.gateway.filter;

import com.aidemo.common.util.TimeZones;
import com.aidemo.gateway.config.SecurityCheckProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 安全检查过滤器 - XSS防护
 * 负责检查请求内容（查询参数、请求头、POST/PUT body）是否包含XSS恶意代码。
 * SQL注入防护不在网关层做（body中SQL关键字误判率高），由后端BiSqlValidator+只读账号防护。
 * <p>ADV-152 Sonar 整改：filter 拆分为 CSRF/查询参数/请求头/请求体四级守卫（S1541/S1142），
 * 请求头检测拆值级判定消除深层嵌套（S134），请求体检测管线下沉 BodyXssChecker（S1200），行为保持。</p>
 */
@Slf4j
@Component
public class SecurityCheckFilter implements GlobalFilter, Ordered {

    // ISO 8601 时间格式
    private static final DateTimeFormatter TIMESTAMP_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    /** 检测到 XSS 时返回给前端/日志的威胁类型文案（与 BodyXssChecker 保持一致） */
    private static final String XSS_BLOCK_MESSAGE = "XSS攻击";
    //@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：body 检测下沉后保留 header 检测所需 XSS 正则（原类级常量）
    private static final Pattern XSS_PATTERN = Pattern.compile(
            "<script[\\s/>]|</script\\s*>|javascript:|on\\w+\\s*=|alert\\(|document\\.|eval\\(|expression\\(",
            Pattern.CASE_INSENSITIVE);

    // 跳过 XSS 检测的请求头（这些头的值经常包含类似 XSS 模式的子串，导致误判）
    private static final Set<String> HEADER_XSS_SKIP = Set.of(
            "cookie", "authorization", "proxy-authorization", "www-authenticate",
            "sec-ch-ua", "sec-ch-ua-mobile", "sec-ch-ua-platform"
    );

    /** 过滤器顺序偏移（S109 常量化：Ordered.HIGHEST_PRECEDENCE + FILTER_ORDER_OFFSET） */
    private static final int FILTER_ORDER_OFFSET = 2;

    /** CSRF 同源校验覆盖的请求头 */
    private static final String[] CSRF_SOURCE_HEADERS = {"Origin", "Referer"};

    private final SecurityCheckProperties securityCheckProperties;
    //@AI-GEN:2026-11-29 [NEW] by [GLM] CHB（ADV-152 S1200：请求体检测管线下沉 BodyXssChecker）
    private final BodyXssChecker bodyXssChecker;

    public SecurityCheckFilter(SecurityCheckProperties securityCheckProperties, BodyXssChecker bodyXssChecker) {
        this.securityCheckProperties = securityCheckProperties;
        this.bodyXssChecker = bodyXssChecker;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        return filterRequest(exchange, chain);
    }

    /** 请求检查主链路：CSRF → 查询参数 → 请求头 → 请求体（守卫返回 null 表示放行进入下一步） */
    private Mono<Void> filterRequest(ServerWebExchange exchange, GatewayFilterChain chain) {
        Mono<Void> block = firstBlockingGuard(exchange);
        if (block != null) {
            return block;
        }
        return handleBodyInspection(exchange, chain);
    }

    /** 依次执行 CSRF / 查询参数 / 请求头三类拦截守卫，返回第一个拦截响应或 null */
    private Mono<Void> firstBlockingGuard(ServerWebExchange exchange) {
        Mono<Void> csrfBlock = checkCsrf(exchange);
        if (csrfBlock != null) {
            return csrfBlock;
        }
        Mono<Void> queryBlock = checkQueryXss(exchange);
        if (queryBlock != null) {
            return queryBlock;
        }
        return checkHeaderXss(exchange);
    }

    /** 【等保2.0】CSRF 兜底：写方法校验 Origin/Referer 同源（头缺省放行——非浏览器客户端不带 Origin） */
    private Mono<Void> checkCsrf(ServerWebExchange exchange) {
        ServerHttpRequest request = exchange.getRequest();
        if (!isCsrfProtectedMethod(request.getMethod())) {
            return null;
        }
        String csrfBlock = checkSameOrigin(request);
        if (csrfBlock != null) {
            log.warn("CSRF 拦截（跨站 Origin/Referer），IP: {}, URI: {}, detail: {}",
                    request.getRemoteAddress(), request.getURI(), csrfBlock);
            return blockResponse(exchange, "跨站请求被拒绝");
        }
        return null;
    }

    /** CSRF 校验覆盖的写方法（POST/PUT/DELETE/PATCH） */
    private static boolean isCsrfProtectedMethod(HttpMethod method) {
        return method == HttpMethod.POST || method == HttpMethod.PUT
                || method == HttpMethod.DELETE || method == HttpMethod.PATCH;
    }

    /** 查询参数 XSS 守卫（查询参数始终检测） */
    private Mono<Void> checkQueryXss(ServerWebExchange exchange) {
        ServerHttpRequest request = exchange.getRequest();
        String queryThreat = detectXss(request.getQueryParams());
        if (queryThreat != null) {
            log.warn("检测到XSS（查询参数），IP: {}, URI: {}", request.getRemoteAddress(), request.getURI());
            return blockResponse(exchange, queryThreat);
        }
        return null;
    }

    /** 请求头 XSS 守卫（请求头始终检测） */
    private Mono<Void> checkHeaderXss(ServerWebExchange exchange) {
        ServerHttpRequest request = exchange.getRequest();
        String headerThreat = detectHeaderXss(request.getHeaders());
        if (headerThreat != null) {
            log.warn("检测到XSS（请求头），IP: {}, URI: {}", request.getRemoteAddress(), request.getURI());
            return blockResponse(exchange, headerThreat);
        }
        return null;
    }

    /** 写方法请求体检查入口：POST/PUT/PATCH 才进入 body 检测链路 */
    private Mono<Void> handleBodyInspection(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        if (!isBodyInspectionMethod(request.getMethod())) {
            return chain.filter(exchange);
        }
        return inspectWriteBody(exchange, chain, request);
    }

    /** body 检测覆盖的方法（POST/PUT/PATCH） */
    private static boolean isBodyInspectionMethod(HttpMethod method) {
        return HttpMethod.POST.equals(method) || HttpMethod.PUT.equals(method) || HttpMethod.PATCH.equals(method);
    }

    /** multipart 跳过 → BI 白名单跳过 → body XSS 检测（判定顺序与原实现一致） */
    private Mono<Void> inspectWriteBody(ServerWebExchange exchange, GatewayFilterChain chain,
                                        ServerHttpRequest request) {
        if (isMultipartRequest(request)) {
            // multipart/form-data 请求跳过 body 检测（读取/重包装会破坏 multipart 边界和文件内容）
            return chain.filter(exchange);
        }
        String path = request.getPath().value();
        if (isBiPath(path)) {
            // BI 白名单路径：body 不做任何内容检测（SQL由后端BiSqlValidator+只读账号防护）
            return chain.filter(exchange);
        }
        if (isAgentJsonPath(path)) {
            return bodyXssChecker.checkJsonStructure(exchange, chain, securityCheckProperties.getAgentMaxBodyBytes());
        }
        // 非 BI 路径：body 检测 XSS
        return checkRequestBody(exchange, chain);
    }

    private boolean isAgentJsonPath(String path) {
        if (path == null) {
            return false;
        }
        List<String> prefixes = securityCheckProperties.getAgentJsonPaths();
        return prefixes != null && !prefixes.isEmpty() && containsBypassPrefix(prefixes, path);
    }

    /** multipart 请求判定 */
    private static boolean isMultipartRequest(ServerHttpRequest request) {
        MediaType contentType = request.getHeaders().getContentType();
        return contentType != null && MediaType.MULTIPART_FORM_DATA.includes(contentType);
    }

    /**
     * 判断是否为 BI body 检测白名单路径
     * 白名单来自 Nacos 配置 gateway.security-check.bypass-paths（未配置时用代码默认值）。
     * 前缀匹配是段边界语义（条目 trim + 去尾斜杠归一化，之后必须整段相等
     * 或紧跟 "/"）：防止配置裸前缀 "/api/bi" 时 "/api/biEvil" 之类路径命中绕过 body 检测。
     */
    private boolean isBiPath(String path) {
        if (path == null) {
            return false;
        }
        List<String> prefixes = securityCheckProperties.getBypassPaths();
        if (prefixes == null || prefixes.isEmpty()) {
            return false;
        }
        return containsBypassPrefix(prefixes, path);
    }

    /** 白名单前缀遍历命中判定（S909 continue 反转 + S122 单行双语句拆分） */
    private static boolean containsBypassPrefix(List<String> prefixes, String path) {
        for (String raw : prefixes) {
            String prefix = normalizeBypassPrefix(raw);
            if (prefix != null && matchesBypassPrefix(path, prefix)) {
                return true;
            }
        }
        return false;
    }

    /** 段边界前缀匹配：整段相等或紧跟 "/" */
    private static boolean matchesBypassPrefix(String path, String prefix) {
        return path.equals(prefix) || path.startsWith(prefix + "/");
    }

    /** 白名单条目归一化：trim + 去尾斜杠；空条目返回 null（跳过） */
    private static String normalizeBypassPrefix(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String prefix = raw.trim();
        if (prefix.length() > 1 && prefix.endsWith("/")) {
            prefix = prefix.substring(0, prefix.length() - 1);
        }
        if (prefix.isEmpty()) {
            return null;
        }
        return prefix;
    }

    /** 请求体 XSS 检查委托 BodyXssChecker（S1200：检测管线职责下沉） */
    private Mono<Void> checkRequestBody(ServerWebExchange exchange, GatewayFilterChain chain) {
        return bodyXssChecker.check(exchange, chain);
    }

    /**
     * 检测查询参数中的 XSS
     */
    private String detectXss(MultiValueMap<String, String> queryParams) {
        for (List<String> values : queryParams.values()) {
            String threat = detectValueList(values);
            if (threat != null) {
                return threat;
            }
        }
        return null;
    }

    /** 一组值逐个检测，命中返回威胁类型（S134：拆出值级判定消除深层嵌套） */
    private String detectValueList(List<String> values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            String threat = detectValue(value);
            if (threat != null) {
                return threat;
            }
        }
        return null;
    }

    /** 单值 XSS 判定：解码后命中关键字返回威胁类型 */
    private String detectValue(String value) {
        String decoded = decodeIfNeeded(value);
        if (decoded != null && XSS_PATTERN.matcher(decoded).find()) {
            return XSS_BLOCK_MESSAGE;
        }
        return null;
    }

    /**
     * 检测请求头中的 XSS
     */
    private String detectHeaderXss(HttpHeaders headers) {
        // Spring 7 HttpHeaders: use headerNames() + get() instead of Map methods
        for (String name : headers.headerNames()) {
            // 跳过易误判的标准头（Cookie 中的 session_expiry= 等会触发 on\w+= 误报）
            if (!HEADER_XSS_SKIP.contains(name.toLowerCase(Locale.ROOT))) {
                String threat = detectValueList(headers.get(name));
                if (threat != null) {
                    return threat;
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

    /** URL 解码，失败保留原文（UTF-8 下实际不会抛出，防御性处理；S1166 补日志） */
    private static String safeDecode(String content) {
        if (content == null || content.isEmpty()) {
            return content;
        }
        try {
            return URLDecoder.decode(content, StandardCharsets.UTF_8.name());
        } catch (UnsupportedEncodingException e) {
            log.debug("URL 解码失败，保留原文继续检测");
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
        return Ordered.HIGHEST_PRECEDENCE + FILTER_ORDER_OFFSET;
    }

    /**
     * CSRF 兜底校验：写方法携带 Origin/Referer 时，其主机名必须与请求 Host 的主机名一致（同源，忽略端口——
     * 代理/端口映射下网关收到的 Host 无对外端口）。头缺省（服务间调用、curl、E2E 等非浏览器客户端）放行；
     * SM4 加密请求体本身已阻断跨站伪造，本校验仅为纵深防御。
     * 字面量 {@code null} 源（沙箱 iframe /
     * 跨源重定向，浏览器会发 {@code Origin: null}）与解析不出主机的带值头，
     * 旧实现经 {@code uri.getHost() == null} 分支被<b>无条件跳过校验</b>（fail-open）。
     * 现改为按配置处理：默认视为跨站拒绝；仅当运维显式配置
     * {@code gateway.security-check.allow-null-origin=true} 时恢复放行（Origin 与 Referer 口径一致）。
     */
    private String checkSameOrigin(ServerHttpRequest request) {
        String host = resolveRequestHost(request);
        for (String headerName : CSRF_SOURCE_HEADERS) {
            String value = request.getHeaders().getFirst(headerName);
            if (value != null && !value.isBlank()) {
                String block = checkSourceHeader(host, headerName, value);
                if (block != null) {
                    return block;
                }
            }
        }
        return null;
    }

    /** 解析请求 Host 主机名（小写归一化；无 Host 头返回 null，S1774 三元拆分） */
    private static String resolveRequestHost(ServerHttpRequest request) {
        var hostHeader = request.getHeaders().getHost();
        if (hostHeader == null) {
            return null;
        }
        return hostHeader.getHostName().toLowerCase(Locale.ROOT);
    }

    /**
     * 单个 Origin/Referer 头值校验：返回 null 表示放行（含配置放行），否则返回拦截原因。
     * 字面量 "null" 源（沙箱 iframe、跨源重定向、file://）：显式拒绝，不再跳过。
     */
    private String checkSourceHeader(String host, String headerName, String value) {
        String trimmed = value.trim();
        if ("null".equalsIgnoreCase(trimmed)) {
            return resolveNullSourceResult(headerName, value);
        }
        try {
            return checkResolvableSource(host, headerName, trimmed);
        } catch (IllegalArgumentException e) {
            log.warn("CSRF 源头格式非法，拒绝: header={}, value={}", headerName, value);
            return headerName + " 格式非法: " + value;
        }
    }

    /** 带值且可解析的源校验：解析不出主机按配置处理，主机不一致拒绝跨站 */
    private String checkResolvableSource(String host, String headerName, String value) {
        URI uri = URI.create(value);
        String normalizedOriginHost = normalizeOriginHost(uri.getHost());
        if (normalizedOriginHost == null) {
            // 带值但解析不出主机（无 scheme 相对形式等）：与跨站同等对待，不再跳过
            return resolveUnresolvableHostResult(headerName, value);
        }
        if (host == null || !host.equalsIgnoreCase(normalizedOriginHost)) {
            return headerName + " 跨站: " + value;
        }
        return null;
    }

    /** 字面量 null 源处理：配置放行或拒绝（S1774/S864：配置与拦截拆 if/else） */
    private String resolveNullSourceResult(String headerName, String value) {
        if (securityCheckProperties.isAllowNullOrigin()) {
            return null;
        }
        return headerName + " 空源(null): " + value;
    }

    /** 解析不出主机的源处理：配置放行或拒绝（S1774/S864：配置与拦截拆 if/else） */
    private String resolveUnresolvableHostResult(String headerName, String value) {
        if (securityCheckProperties.isAllowNullOrigin()) {
            return null;
        }
        return headerName + " 无法解析主机: " + value;
    }

    /** 源主机名归一化：空白返回 null，其余小写 */
    private static String normalizeOriginHost(String originHost) {
        if (originHost == null || originHost.isBlank()) {
            return null;
        }
        return originHost.toLowerCase(Locale.ROOT);
    }
}
