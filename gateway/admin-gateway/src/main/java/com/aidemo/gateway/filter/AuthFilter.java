//@AI-GEN:2026-11-29 [MOD] by [GLM] CHB ADV-152 Sonar 存量修复（路径防御拆 PathGuardUtils、
// 身份签名拆 IdentitySigner 降 S1200 耦合，修 S1142/S1774/S109/S2211/S1166 等；行为保持重构）
package com.aidemo.gateway.filter;

import com.aidemo.gateway.config.AuthProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.netty.channel.ChannelOption;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import reactor.netty.http.client.HttpClient;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeoutException;

/**
 * 认证过滤器 - 验证token并检查权限
 * 使用 WebClient 调用 admin-auth 服务，避免与 FeignClient 的循环依赖
 * 鉴权失败时通过 RocketMQ 发送审计日志
 */
@Slf4j
@Component
public class AuthFilter implements GlobalFilter, Ordered {

    /**
     * 认证检查端点：lb:// 协议由 Spring Cloud LoadBalancer 的
     * ReactorLoadBalancerExchangeFilterFunction 解析。
     * 【注意】spring-cloud-commons 5.0.x 起 LB 过滤器只装配到 @LoadBalanced 限定的
     * WebClient.Builder Bean（4.x 是所有注入的 builder），注入点必须带 @LoadBalanced
     * 限定符（Bean 定义见 LoadBalancedWebClientConfig），否则 lb:// 直接失败只能走兜底。
     */
    private static final String AUTH_CHECK_LB_URI = "lb://admin-auth/api/auth/check";

    /**
     * 鉴权通过后写入 exchange 的身份属性（限流等下游组件的身份唯一来源）。
     * 入站 X-User-Id 头在入口已被无条件剥离（防伪造），AuthFilter 校验通过后才回写身份头
     * 并同步设置本属性；下游组件（如 RateLimiterConfig）只允许采信本属性，
     * 不得直接读入站身份头（COD-AUTH 身份红线）。
     */
    public static final String AUTH_USER_ID_ATTR = "aidemo.gateway.authUserId";

    /** auth 服务不可用/响应异常时对客户端的统一提示文案 */
    private static final String MSG_AUTH_SERVICE_ERROR = "认证服务异常";
    /** /check 响应 JSON 的 claim 键名 */
    private static final String KEY_USER_ID = "userId";
    private static final String KEY_USERNAME = "username";
    private static final String KEY_MESSAGE = "message";
    /** 网关↔admin-auth 请求 ID 透传头 */
    private static final String HEADER_REQUEST_ID = "X-Request-Id";

    /** Bearer 前缀（token 提取长度同此） */
    private static final String BEARER_PREFIX = "Bearer ";
    /** 业务响应码/HTTP 状态码（网关统一响应契约沿用同值） */
    private static final int HTTP_OK = 200;
    private static final int HTTP_BAD_REQUEST = 400;
    private static final int HTTP_UNAUTHORIZED = 401;
    private static final int HTTP_FORBIDDEN = 403;
    private static final int HTTP_SERVICE_UNAVAILABLE = 503;
    /** 认证调用连接/响应超时：认证位于所有非白名单请求关键路径，必须显式设置 */
    private static final int AUTH_CONNECT_TIMEOUT_MS = 3000;
    private static final long AUTH_RESPONSE_TIMEOUT_SECONDS = 5;
    /** X-User-Ts 秒级时间戳换算基数 */
    private static final long MILLIS_PER_SECOND = 1000L;
    /** 过滤器优先级：HIGHEST_PRECEDENCE 之后的偏移量 */
    private static final int FILTER_ORDER_OFFSET = 3;

    private final AuthProperties authProperties;
    private final ObjectMapper objectMapper;
    private final WebClient authWebClient;
    private final AuditLogSender auditLogSender;

    private final String internalToken; // 等保服务间鉴权

    @org.springframework.beans.factory.annotation.Value("${gateway.default-tenant-id:1}")
    private String defaultTenantId = "1";

    public AuthFilter(AuthProperties authProperties,
                      ObjectMapper objectMapper,
                      @org.springframework.cloud.client.loadbalancer.LoadBalanced WebClient.Builder webClientBuilder,
                      AuditLogSender auditLogSender,
                      @org.springframework.beans.factory.annotation.Value(
                              "${aidemo.internal-token:}") String internalToken) {
        this.internalToken = internalToken;
        this.authProperties = authProperties;
        this.objectMapper = objectMapper;
        // 认证调用位于所有非白名单请求的关键路径：必须设连接/响应超时，
        // 否则 admin-auth 假死时每个请求无限等待，网关 event loop 被拖垮整体雪崩
        this.authWebClient = webClientBuilder
                .clientConnector(new ReactorClientHttpConnector(
                        HttpClient.create()
                                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, AUTH_CONNECT_TIMEOUT_MS)
                                .responseTimeout(Duration.ofSeconds(AUTH_RESPONSE_TIMEOUT_SECONDS))))
                .build();
        this.auditLogSender = auditLogSender;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String rawPath = exchange.getRequest().getURI().getPath();
        // 【等保2.0 B4-4】按解码后的路径做判断：URI.getPath() 保留 %2e%2e 之类编码，
        // 直接拿它做前缀匹配会让 /api/admin/user/login/%2e%2e/list 命中登录白名单，
        // 下游容器再规整成 /api/admin/user/list 即绕过鉴权。
        Mono<Void> rejection = null;
        String path = null;
        try {
            path = decodePath(rawPath);
        } catch (IllegalArgumentException e) {
            log.warn("拒绝非法编码路径: {}", rawPath, e);
            rejection = writeResponse(exchange, HttpStatus.BAD_REQUEST, HTTP_BAD_REQUEST, "非法请求路径");
        }
        // 路径规范化防御：解码后的路径含点段/双斜杠/反斜杠时直接拒绝，
        // 防止 /api/admin/user/login/../受保护路径 骗过白名单前缀匹配后直通下游
        if (rejection == null && isSuspiciousPath(path)) {
            log.warn("拒绝可疑路径: {}", path);
            rejection = writeResponse(exchange, HttpStatus.BAD_REQUEST, HTTP_BAD_REQUEST, "非法请求路径");
        }
        if (rejection != null) {
            return rejection;
        }

        // 无条件剥离外部伪造的身份头（所有请求，含白名单路径）：
        // 下游服务完全信任 X-User-Id 等头做数据权限，若不剥离，
        // 白名单路径上的外部请求可携带伪造身份直达下游
        ServerWebExchange cleanedExchange = stripForgedIdentityHeaders(exchange);

        // 白名单路径放行（身份头已剥离）
        if (isWhitelistPath(path)) {
            log.debug("白名单路径放行: {}", path);
            return chain.filter(cleanedExchange);
        }

        return authenticateAndForward(cleanedExchange, path, chain);
    }

    /** 入口剥离六个身份头（防白名单路径伪造身份直达下游） */
    private ServerWebExchange stripForgedIdentityHeaders(ServerWebExchange exchange) {
        return exchange.mutate()
                .request(r -> r.headers((HttpHeaders headers) -> {
                    headers.remove("X-Operator-Id");
                    headers.remove("X-User-Id");
                    headers.remove("X-User-Sig");
                    headers.remove("X-User-Ts");
                    headers.remove("X-Operator-Name");
                    headers.remove("X-Username");
                    // 租户/角色头由服务端决定，客户端伪造一律剥离
                    headers.remove("X-Tenant-Id");
                    headers.remove("X-Tenant-Sig");
                    headers.remove("X-Acl-Roles");
                }))
                .build();
    }

    /**
     * 非白名单路径的鉴权主流程：校验 Bearer token → 调 admin-auth /check → 按结果放行或拒绝
     */
    private Mono<Void> authenticateAndForward(ServerWebExchange exchange, String path, GatewayFilterChain chain) {
        // 提取 Authorization header
        String authHeader = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
            log.warn("缺少token, 路径: {}", path);
            sendAccessAuditLog(null, null, path, exchange.getRequest(), null, HTTP_UNAUTHORIZED);
            return unauthorized(exchange, "未登录或token已过期");
        }
        String token = authHeader.substring(BEARER_PREFIX.length());
        if (token.isEmpty()) {
            log.warn("token为空, 路径: {}", path);
            sendAccessAuditLog(null, null, path, exchange.getRequest(), null, HTTP_UNAUTHORIZED);
            return unauthorized(exchange, "未登录或token已过期");
        }
        return callAuthCheckWithFallback(exchange, path, token)
                .flatMap(responseBody -> handleAuthResponse(exchange, path, chain, responseBody));
    }

    /**
     * 通过 WebClient 调用 admin-auth 服务验证 token：lb:// 响应式负载均衡，
     * 无阻塞 choose/线程切换；服务发现不可用（无实例）时兜底直连配置 URL
     */
    private Mono<String> callAuthCheckWithFallback(ServerWebExchange exchange, String path, String token) {
        Map<String, String> body = new HashMap<>();
        body.put("path", path);
        body.put("method", exchange.getRequest().getMethod().name());
        String bodyJson;
        try {
            bodyJson = objectMapper.writeValueAsString(body);
        } catch (Exception e) {
            return Mono.error(e);
        }
        return callAuthCheck(AUTH_CHECK_LB_URI, token, bodyJson, exchange.getRequest())
                .onErrorResume((Throwable e) -> {
                    // 超时类错误不再兜底（兜底也是同一服务，只会双倍等待），直接走外层 503
                    if (e instanceof TimeoutException || isTimeoutMessage(e)) {
                        return Mono.error(e);
                    }
                    // lb 解析失败（无可用实例/过滤器未装配）→ 兜底直连
                    log.warn("lb://admin-auth 调用失败({}: {}), 使用兜底 URL: {}, 路径: {}",
                            e.getClass().getSimpleName(), e.getMessage(),
                            authProperties.getAuthServiceUrl(), path);
                    return callAuthCheck(authProperties.getAuthServiceUrl() + "/api/auth/check",
                            token, bodyJson, exchange.getRequest());
                })
                .onErrorResume((Throwable e) -> {
                    // 仅捕获认证服务调用异常，不捕获下游路由错误
                    log.error("调用auth服务异常: {}, 路径: {}", e.getMessage(), path);
                    sendAccessAuditLog(null, null, path, exchange.getRequest(),
                            MSG_AUTH_SERVICE_ERROR, HTTP_SERVICE_UNAVAILABLE);
                    return Mono.just("{\"code\":503,\"message\":\"认证服务异常\"}");
                });
    }

    /** 解析 /check 应答并执行 fail-closed 决策（缺 code / 缺 userId 一律 401） */
    private Mono<Void> handleAuthResponse(ServerWebExchange exchange, String path,
                                          GatewayFilterChain chain, String responseBody) {
        Mono<Void> outcome;
        try {
            JsonNode json = objectMapper.readTree(responseBody);
            outcome = resolveAuthOutcome(exchange, path, chain, json);
        } catch (Exception e) {
            log.error("解析auth响应失败: {}", e.getMessage());
            sendAccessAuditLog(null, null, path, exchange.getRequest(), MSG_AUTH_SERVICE_ERROR, HTTP_UNAUTHORIZED);
            outcome = unauthorized(exchange, MSG_AUTH_SERVICE_ERROR);
        }
        return outcome;
    }

    /** fail-closed 决策：缺 code 字段视为契约破坏一律 401；code==200 进入放行校验 */
    private Mono<Void> resolveAuthOutcome(ServerWebExchange exchange, String path,
                                          GatewayFilterChain chain, JsonNode json) {
        // fail-closed：/check 响应缺 code 字段视为契约破坏，
        // 不得默认 200 放行：一律 401 拒绝并审计（旧实现 fail-open）
        if (!json.has("code") || json.get("code").isNull()) {
            log.warn("auth响应缺少code字段, 视为鉴权失败, 路径: {}", path);
            sendAccessAuditLog(null, null, path, exchange.getRequest(), "认证响应格式非法", HTTP_UNAUTHORIZED);
            return unauthorized(exchange, MSG_AUTH_SERVICE_ERROR);
        }
        int code = json.get("code").asInt();
        if (code == HTTP_OK) {
            return forwardAuthenticated(exchange, path, chain, json);
        }
        return rejectByAuthCode(exchange, path, json, code);
    }

    /**
     * code==200：校验可信身份后回写身份头并放行转发。
     * fail-closed：code==200 但拿不到 userId 时无法建立可信身份，一律 401 拒绝
     */
    private Mono<Void> forwardAuthenticated(ServerWebExchange exchange, String path,
                                            GatewayFilterChain chain, JsonNode json) {
        JsonNode data = json.get("data");
        Long userId = null;
        if (data != null && data.has(KEY_USER_ID) && !data.get(KEY_USER_ID).isNull()) {
            userId = data.get(KEY_USER_ID).asLong();
        }
        if (userId == null) {
            log.warn("auth响应code=200但缺少userId, 视为鉴权失败, 路径: {}", path);
            sendAccessAuditLog(null, null, path, exchange.getRequest(), "认证响应缺少用户身份", HTTP_UNAUTHORIZED);
            return unauthorized(exchange, MSG_AUTH_SERVICE_ERROR);
        }
        String username = null;
        if (data != null && data.has(KEY_USERNAME) && !data.get(KEY_USERNAME).isNull()) {
            username = data.get(KEY_USERNAME).asText();
        }
        String aclRoles = extractRoleCodesHeader(data);
        log.debug("Token验证通过, userId: {}, username: {}, 路径: {}", userId, username, path);
        return attachIdentityHeaders(exchange, userId, username, aclRoles)
                .flatMap(modifiedExchange -> chain.filter(modifiedExchange));
    }

    private static String extractRoleCodesHeader(JsonNode data) {
        if (data == null || !data.has("roleCodes") || !data.get("roleCodes").isArray()) {
            return "";
        }
        java.util.List<String> roles = new java.util.ArrayList<>();
        for (JsonNode n : data.get("roleCodes")) {
            if (n != null && !n.isNull()) {
                String code = n.asText("").trim();
                if (!code.isEmpty()) {
                    roles.add(code);
                }
            }
        }
        return String.join(",", roles);
    }

    /**
     * 回写身份头并设置 exchange 身份属性（供下游限流等采信，COD-AUTH 身份红线）。
     * 拆出本方法将 headers lambda 行数压到 S5612 上限内。
     */
    private Mono<ServerWebExchange> attachIdentityHeaders(ServerWebExchange exchange, Long userId,
                                                            String username, String aclRoles) {
        String userIdStr = String.valueOf(userId);
        // Spring Framework 7 已移除 ServerWebExchange.Builder.attribute：
        // 直接写入 exchange 共享属性 map（mutate 出的 decorator 与原 exchange
        // 同一 map，下游过滤器一律可见；SCG 自身过滤器同款写法）
        exchange.getAttributes().put(AUTH_USER_ID_ATTR, userIdStr);
        ServerWebExchange modifiedExchange = exchange.mutate()
                .request(r -> r.headers((HttpHeaders headers) -> {
                    // 身份头已在入口剥离，这里写入JWT校验结果（userId 已 fail-closed 保证非空）
                    headers.set("X-Operator-Id", userIdStr);
                    headers.set("X-User-Id", userIdStr);
                    setUsernameHeaders(headers, username);
                    if (aclRoles != null && !aclRoles.isBlank()) {
                        headers.set("X-Acl-Roles", aclRoles);
                    }
                    // 【等保2.0】身份头签名：下游可据此判断 X-User-Id 确由网关签发，
                    // 防止内网直连伪造身份（详见 ServletRequestUtil.getOperatorId）
                    String ts = String.valueOf(System.currentTimeMillis() / MILLIS_PER_SECOND);
                    String tenantIdStr = (defaultTenantId == null || defaultTenantId.isBlank()) ? "1" : defaultTenantId.trim();
                    headers.set("X-Tenant-Id", tenantIdStr);
                    headers.set("X-User-Ts", ts);
                    headers.set("X-User-Sig", signIdentity(userIdStr, ts));
                    headers.set("X-Tenant-Sig", IdentitySigner.signTenant(internalToken, userIdStr, tenantIdStr, ts));
                }))
                .build();
        return Mono.just(modifiedExchange);
    }

    /** username 非空时补写操作者名/用户名两个身份头（headers lambda 行数拆分） */
    private static void setUsernameHeaders(HttpHeaders headers, String username) {
        if (username != null) {
            headers.set("X-Operator-Name", username);
            headers.set("X-Username", username);
        }
    }

    /**
     * code!=200 的拒绝分支：403/503 特判，其余一律 401（认证服务不可用返回 503，
     * 返回 401 会让前端误清登录态、把全部用户"踢下线"）
     */
    private Mono<Void> rejectByAuthCode(ServerWebExchange exchange, String path, JsonNode json, int code) {
        String message = "认证失败";
        if (json.has(KEY_MESSAGE)) {
            message = json.get(KEY_MESSAGE).asText();
        }
        log.warn("Token验证失败, code: {}, message: {}, 路径: {}", code, message, path);

        // 从 auth 响应中提取用户信息用于审计日志
        JsonNode data = json.get("data");
        Long userId = null;
        if (data != null && data.has(KEY_USER_ID)) {
            userId = data.get(KEY_USER_ID).asLong();
        }
        String username = null;
        if (data != null && data.has(KEY_USERNAME)) {
            username = data.get(KEY_USERNAME).asText();
        }

        if (code == HTTP_FORBIDDEN) {
            sendAccessAuditLog(userId, username, path, exchange.getRequest(), message, HTTP_FORBIDDEN);
            return forbidden(exchange, message);
        }
        if (code == HTTP_SERVICE_UNAVAILABLE) {
            sendAccessAuditLog(userId, username, path, exchange.getRequest(), message, HTTP_SERVICE_UNAVAILABLE);
            return writeResponse(exchange, HttpStatus.SERVICE_UNAVAILABLE, HTTP_SERVICE_UNAVAILABLE, message);
        }
        sendAccessAuditLog(userId, username, path, exchange.getRequest(), message, HTTP_UNAUTHORIZED);
        return unauthorized(exchange, message);
    }

    /** 【等保2.0】身份头签名：HMAC-SHA256(userId + ":" + ts, internalToken)，十六进制小写（实现见 IdentitySigner） */
    private String signIdentity(String userId, String ts) {
        return IdentitySigner.sign(internalToken, userId, ts);
    }

    /**
     * 调用 admin-auth /api/auth/check（baseUrl 支持 lb:// 或 http:// 直连）。
     * 转发 X-Real-IP（前置 njet 注入的客户端真实 IP）与 X-Request-Id：
     * /check 由网关直连调用、admin-auth 端口不对外，故该头在 admin-auth 侧可信，
     * 其 AUTH_FAILURE 审计才能记录真实客户端 IP；未配置前置代理时 X-Real-IP 缺省，
     * admin-auth 回退 TCP 对端地址（=网关），与历史行为一致。
     */
    private Mono<String> callAuthCheck(String uri, String token, String bodyJson, ServerHttpRequest clientRequest) {
        // /check 为网关发起的服务间调用，携带内部令牌与网关标记
        String realIp = clientRequest.getHeaders().getFirst("X-Real-IP");
        String requestId = clientRequest.getHeaders().getFirst(HEADER_REQUEST_ID);
        return authWebClient.post()
                .uri(uri)
                .header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + token)
                .header("X-Internal-Token", internalToken)
                .header(GatewayMarkerFilter.MARKER_HEADER, GatewayMarkerFilter.MARKER_VALUE)
                .headers((HttpHeaders h) -> {
                    if (realIp != null && !realIp.isBlank()) {
                        h.set("X-Real-IP", realIp);
                    }
                    if (requestId != null && !requestId.isBlank()) {
                        h.set(HEADER_REQUEST_ID, requestId);
                    }
                })
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(bodyJson)
                .retrieve()
                .bodyToMono(String.class);
    }

    /** 超时类错误消息判定（静态方法供 lambda 调用，S2325） */
    private static boolean isTimeoutMessage(Throwable e) {
        return e.getMessage() != null && e.getMessage().toLowerCase(Locale.ROOT).contains("timeout");
    }

    /**
     * 发送鉴权审计日志到 RocketMQ（经 AuditLogSender 失败重试）。
     * statusCode 记录实际返回给客户端的状态码，success 恒为 false（AUTH_FAILURE 语义），
     * 消费端据此可区分 401 未认证 / 403 越权 / 503 认证服务不可用。
     */
    private void sendAccessAuditLog(Long userId, String username, String accessUri,
                                     ServerHttpRequest request, String reason, int statusCode) {
        try {
            Map<String, Object> msg = new HashMap<>();
            // 业务级消息ID：消费端据此做幂等去重（RocketMQ at-least-once 语义下防重复入库）
            msg.put("messageId", UUID.randomUUID().toString());
            msg.put("logType", "AUTH_FAILURE");
            msg.put(KEY_USER_ID, userId);
            msg.put(KEY_USERNAME, username);
            msg.put("accessUri", accessUri);
            msg.put("httpMethod", request.getMethod().name());
            msg.put("ip", getClientIp(request));
            msg.put("userAgent", request.getHeaders().getFirst(HttpHeaders.USER_AGENT));
            msg.put("statusCode", statusCode);
            msg.put("success", false);
            msg.put("requestId", request.getHeaders().getFirst(HEADER_REQUEST_ID));
            if (reason != null) {
                msg.put("requiredPerm", reason);
            }

            String messageJson = objectMapper.writeValueAsString(msg);
            // 在 boundedElastic 上异步发送，不阻塞响应式管道
            Mono.fromRunnable(() -> auditLogSender.send(messageJson, "AUTH_FAILURE",
                    request.getMethod().name() + " " + accessUri))
                    .subscribeOn(Schedulers.boundedElastic()).subscribe();
        } catch (Exception e) {
            log.warn("构建鉴权审计日志失败: {}", e.getMessage());
        }
    }

    /**
     * 客户端 IP：仅当直连地址在可信代理列表（支持 CIDR 网段）内才信任 X-Forwarded-For/X-Real-IP，
     * 否则一律用 TCP remoteAddress——网关是边缘入口，XFF 可被客户端任意伪造。
     */
    private String getClientIp(ServerHttpRequest request) {
        return ClientIpUtil.resolveClientIp(request, authProperties.getTrustedProxies());
    }

    /** 反复解码直到不再含 %XX 的多重编码还原（实现与测试回归集见 PathGuardUtils/AuthFilterPathTest） */
    static String decodePath(String rawPath) {
        return PathGuardUtils.decodePath(rawPath);
    }

    /** 解码后路径可疑判定（实现与测试回归集见 PathGuardUtils/AuthFilterPathTest） */
    static boolean isSuspiciousPath(String path) {
        return PathGuardUtils.isSuspiciousPath(path);
    }

    private boolean isWhitelistPath(String path) {
        if (path == null) {
            return false;
        }
        for (String raw : authProperties.getWhitelistPaths()) {
            // 条目归一化：去首尾空白与多余尾斜杠（配置笔误 /login/ 时不再产生 /login// 匹配盲区），
            // 匹配仍是段边界语义：精确相等，或白名单路径后紧跟 "/"，
            // 防止 /loginAttack 绕过 /login（白名单前缀匹配是段边界语义）
            String whitePath = normalizeWhitelistEntry(raw);
            if (whitePath == null) {
                continue;
            }
            if (path.equals(whitePath) || path.startsWith(whitePath + "/")) {
                return true;
            }
        }
        return false;
    }

    /** 白名单条目归一化：trim + 去多余尾斜杠；空条目返回 null（跳过） */
    private static String normalizeWhitelistEntry(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String whitePath = raw.trim();
        if (whitePath.length() > 1 && whitePath.endsWith("/")) {
            whitePath = whitePath.substring(0, whitePath.length() - 1);
        }
        if (whitePath.isEmpty()) {
            return null;
        }
        return whitePath;
    }

    private Mono<Void> unauthorized(ServerWebExchange exchange, String message) {
        return writeResponse(exchange, HttpStatus.UNAUTHORIZED, HTTP_UNAUTHORIZED, message);
    }

    private Mono<Void> forbidden(ServerWebExchange exchange, String message) {
        return writeResponse(exchange, HttpStatus.FORBIDDEN, HTTP_FORBIDDEN, message);
    }

    private Mono<Void> writeResponse(ServerWebExchange exchange, HttpStatus httpStatus, int code, String message) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(httpStatus);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        // 用 ObjectMapper 序列化，防止 message 含引号/反斜杠时产出非法 JSON
        byte[] bytes;
        try {
            Map<String, Object> body = new HashMap<>();
            body.put("code", code);
            body.put(KEY_MESSAGE, message);
            bytes = objectMapper.writeValueAsBytes(body);
        } catch (JsonProcessingException e) {
            log.warn("网关统一响应序列化失败，改用兜底 JSON: {}", e.getMessage(), e);
            bytes = ("{\"code\":" + code + ",\"message\":\"" + httpStatus.getReasonPhrase() + "\"}")
                    .getBytes(StandardCharsets.UTF_8);
        }
        return response.writeWith(Mono.just(response.bufferFactory().wrap(bytes)));
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + FILTER_ORDER_OFFSET;
    }
}
