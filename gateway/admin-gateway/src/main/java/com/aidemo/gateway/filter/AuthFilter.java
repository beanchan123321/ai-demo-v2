//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3776：filter 拆出身份剥离/鉴权转发/响应处理私有方法（决策顺序与日志不变）；S1192 认证服务异常/userId/username/message/X-Request-Id 提常量；S8491 删除悬空 Javadoc；S135 白名单循环归一化提取（单 continue）
//@AI-GEN:2026-10-24 [MOD] by [GLM] CHB
//@AI-GEN:2026-11-06 [MOD] by [GLM] CHB AUTH_FAILURE审计补statusCode/success；/check转发X-Real-IP；IP解析与审计发送收敛到ClientIpUtil/AuditLogSender
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 鉴权fail-closed：/check响应缺code或缺userId一律401（COD-AUTH-01）；isSuspiciousPath补分号参数消除与".."前缀段；白名单条目归一化；身份改经exchange属性供限流采信
package com.aidemo.gateway.filter;

import com.aidemo.gateway.config.AuthProperties;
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
import java.util.Map;
import java.util.UUID;

/**
 * 认证过滤器 - 验证token并检查权限
 * 使用 WebClient 调用 admin-auth 服务，避免与 FeignClient 的循环依赖
 * 鉴权失败时通过 RocketMQ 发送审计日志
 */
@Slf4j
@Component
public class AuthFilter implements GlobalFilter, Ordered {

    private final AuthProperties authProperties;
    private final ObjectMapper objectMapper;
    private final WebClient authWebClient;
    private final AuditLogSender auditLogSender;

    /**
     * 认证检查端点：lb:// 协议由 Spring Cloud LoadBalancer 的
     * ReactorLoadBalancerExchangeFilterFunction 解析。
     * 【注意】spring-cloud-commons 5.0.x 起 LB 过滤器只装配到 @LoadBalanced 限定的
     * WebClient.Builder Bean（4.x 是所有注入的 builder），注入点必须带 @LoadBalanced
     * 限定符（Bean 定义见 LoadBalancedWebClientConfig），否则 lb:// 直接失败只能走兜底。
     */
    private static final String AUTH_CHECK_LB_URI = "lb://admin-auth/api/auth/check";

    /**
     * 【2026-11-15 FIX】鉴权通过后写入 exchange 的身份属性（限流等下游组件的身份唯一来源）。
     * 入站 X-User-Id 头在入口已被无条件剥离（防伪造），AuthFilter 校验通过后才回写身份头
     * 并同步设置本属性；下游组件（如 RateLimiterConfig）只允许采信本属性，
     * 不得直接读入站身份头（COD-AUTH 身份红线）。
     */
    public static final String AUTH_USER_ID_ATTR = "aidemo.gateway.authUserId";

    /** 路径中残留的百分号编码（用于多重编码还原，见 decodePath） */
    private static final java.util.regex.Pattern ENCODED_SEQUENCE =
            java.util.regex.Pattern.compile("%[0-9a-fA-F]{2}");

    /** auth 服务不可用/响应异常时对客户端的统一提示文案（S1192） */
    private static final String MSG_AUTH_SERVICE_ERROR = "认证服务异常";
    /** /check 响应 JSON 的 claim 键名（S1192） */
    private static final String KEY_USER_ID = "userId";
    private static final String KEY_USERNAME = "username";
    private static final String KEY_MESSAGE = "message";
    /** 网关↔admin-auth 请求 ID 透传头（S1192） */
    private static final String HEADER_REQUEST_ID = "X-Request-Id";

    private final String internalToken; //@AI-GEN:2026-10-27 [NEW] by [GLM] ZR 等保服务间鉴权

    public AuthFilter(AuthProperties authProperties,
                      ObjectMapper objectMapper,
                      @org.springframework.cloud.client.loadbalancer.LoadBalanced WebClient.Builder webClientBuilder,
                      AuditLogSender auditLogSender,
                      @org.springframework.beans.factory.annotation.Value("${aidemo.internal-token:}") String internalToken) {
        this.internalToken = internalToken;
        this.authProperties = authProperties;
        this.objectMapper = objectMapper;
        // 认证调用位于所有非白名单请求的关键路径：必须设连接/响应超时，
        // 否则 admin-auth 假死时每个请求无限等待，网关 event loop 被拖垮整体雪崩
        this.authWebClient = webClientBuilder
                .clientConnector(new ReactorClientHttpConnector(
                        HttpClient.create()
                                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 3000)
                                .responseTimeout(Duration.ofSeconds(5))))
                .build();
        this.auditLogSender = auditLogSender;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String rawPath = exchange.getRequest().getURI().getPath();
        // 【等保2.0 B4-4】按解码后的路径做判断：URI.getPath() 保留 %2e%2e 之类编码，
        // 直接拿它做前缀匹配会让 /api/admin/user/login/%2e%2e/list 命中登录白名单，
        // 下游容器再规整成 /api/admin/user/list 即绕过鉴权。
        String path;
        try {
            path = decodePath(rawPath);
        } catch (IllegalArgumentException e) {
            log.warn("拒绝非法编码路径: {}", rawPath);
            return writeResponse(exchange, HttpStatus.BAD_REQUEST, 400, "非法请求路径");
        }

        // 路径规范化防御：解码后的路径含点段/双斜杠/反斜杠时直接拒绝，
        // 防止 /api/admin/user/login/../受保护路径 骗过白名单前缀匹配后直通下游
        if (isSuspiciousPath(path)) {
            log.warn("拒绝可疑路径: {}", path);
            return writeResponse(exchange, HttpStatus.BAD_REQUEST, 400, "非法请求路径");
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
                .request(r -> r.headers(headers -> {
                    headers.remove("X-Operator-Id");
                    headers.remove("X-User-Id");
                    headers.remove("X-User-Sig");
                    headers.remove("X-User-Ts");
                    headers.remove("X-Operator-Name");
                    headers.remove("X-Username");
                }))
                .build();
    }

    /**
     * 非白名单路径的鉴权主流程：校验 Bearer token → 调 admin-auth /check → 按结果放行或拒绝
     */
    private Mono<Void> authenticateAndForward(ServerWebExchange exchange, String path, GatewayFilterChain chain) {
        // 提取 Authorization header
        String authHeader = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            log.warn("缺少token, 路径: {}", path);
            sendAccessAuditLog(null, null, path, exchange.getRequest(), null, 401);
            return unauthorized(exchange, "未登录或token已过期");
        }
        String token = authHeader.substring(7);
        if (token.isEmpty()) {
            log.warn("token为空, 路径: {}", path);
            sendAccessAuditLog(null, null, path, exchange.getRequest(), null, 401);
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
                .onErrorResume(e -> {
                    // 超时类错误不再兜底（兜底也是同一服务，只会双倍等待），直接走外层 503
                    if (e instanceof java.util.concurrent.TimeoutException || isTimeoutMessage(e)) {
                        return Mono.error(e);
                    }
                    // lb 解析失败（无可用实例/过滤器未装配）→ 兜底直连
                    log.warn("lb://admin-auth 调用失败({}: {}), 使用兜底 URL: {}, 路径: {}",
                            e.getClass().getSimpleName(), e.getMessage(),
                            authProperties.getAuthServiceUrl(), path);
                    return callAuthCheck(authProperties.getAuthServiceUrl() + "/api/auth/check",
                            token, bodyJson, exchange.getRequest());
                })
                .onErrorResume(e -> {
                    // 仅捕获认证服务调用异常，不捕获下游路由错误
                    log.error("调用auth服务异常: {}, 路径: {}", e.getMessage(), path);
                    sendAccessAuditLog(null, null, path, exchange.getRequest(), MSG_AUTH_SERVICE_ERROR, 503);
                    return Mono.just("{\"code\":503,\"message\":\"认证服务异常\"}");
                });
    }

    /** 解析 /check 应答并执行 fail-closed 决策（缺 code / 缺 userId 一律 401） */
    private Mono<Void> handleAuthResponse(ServerWebExchange exchange, String path,
                                          GatewayFilterChain chain, String responseBody) {
        try {
            JsonNode json = objectMapper.readTree(responseBody);
            // 【2026-11-15 FIX·fail-closed】/check 响应缺 code 字段视为契约破坏，
            // 不得默认 200 放行：一律 401 拒绝并审计（旧实现 fail-open）
            if (!json.has("code") || json.get("code").isNull()) {
                log.warn("auth响应缺少code字段, 视为鉴权失败, 路径: {}", path);
                sendAccessAuditLog(null, null, path, exchange.getRequest(), "认证响应格式非法", 401);
                return unauthorized(exchange, MSG_AUTH_SERVICE_ERROR);
            }
            int code = json.get("code").asInt();
            if (code == 200) {
                return forwardAuthenticated(exchange, path, chain, json);
            }
            return rejectByAuthCode(exchange, path, json, code);
        } catch (Exception e) {
            log.error("解析auth响应失败: {}", e.getMessage());
            sendAccessAuditLog(null, null, path, exchange.getRequest(), MSG_AUTH_SERVICE_ERROR, 401);
            return unauthorized(exchange, MSG_AUTH_SERVICE_ERROR);
        }
    }

    /**
     * code==200：校验可信身份后回写身份头并放行转发。
     * 【2026-11-15 FIX·fail-closed】code==200 但拿不到 userId：无法建立可信身份，一律 401 拒绝
     */
    private Mono<Void> forwardAuthenticated(ServerWebExchange exchange, String path,
                                            GatewayFilterChain chain, JsonNode json) {
        JsonNode data = json.get("data");
        Long userId = (data != null && data.has(KEY_USER_ID) && !data.get(KEY_USER_ID).isNull())
                ? data.get(KEY_USER_ID).asLong() : null;
        if (userId == null) {
            log.warn("auth响应code=200但缺少userId, 视为鉴权失败, 路径: {}", path);
            sendAccessAuditLog(null, null, path, exchange.getRequest(), "认证响应缺少用户身份", 401);
            return unauthorized(exchange, MSG_AUTH_SERVICE_ERROR);
        }
        String username = (data != null && data.has(KEY_USERNAME) && !data.get(KEY_USERNAME).isNull())
                ? data.get(KEY_USERNAME).asText() : null;
        log.debug("Token验证通过, userId: {}, username: {}, 路径: {}", userId, username, path);
        String userIdStr = String.valueOf(userId);
        // Spring Framework 7 已移除 ServerWebExchange.Builder.attribute：
        // 直接写入 exchange 共享属性 map（mutate 出的 decorator 与原 exchange
        // 同一 map，下游过滤器一律可见；SCG 自身过滤器同款写法）
        exchange.getAttributes().put(AUTH_USER_ID_ATTR, userIdStr);
        ServerWebExchange modifiedExchange = exchange.mutate()
                .request(r -> r.headers(headers -> {
                    // 身份头已在入口剥离，这里写入JWT校验结果（userId 已 fail-closed 保证非空）
                    headers.set("X-Operator-Id", userIdStr);
                    headers.set("X-User-Id", userIdStr);
                    if (username != null) {
                        headers.set("X-Operator-Name", username);
                        headers.set("X-Username", username);
                    }
                    // 【等保2.0】身份头签名：下游可据此判断 X-User-Id 确由网关签发，
                    // 防止内网直连伪造身份（详见 ServletRequestUtil.getOperatorId）
                    String ts = String.valueOf(System.currentTimeMillis() / 1000);
                    headers.set("X-User-Ts", ts);
                    headers.set("X-User-Sig", signIdentity(userIdStr, ts));
                }))
                .build();
        return chain.filter(modifiedExchange);
    }

    /**
     * code!=200 的拒绝分支：403/503 特判，其余一律 401（认证服务不可用返回 503，
     * 返回 401 会让前端误清登录态、把全部用户"踢下线"）
     */
    private Mono<Void> rejectByAuthCode(ServerWebExchange exchange, String path, JsonNode json, int code) {
        String message = json.has(KEY_MESSAGE) ? json.get(KEY_MESSAGE).asText() : "认证失败";
        log.warn("Token验证失败, code: {}, message: {}, 路径: {}", code, message, path);

        // 从 auth 响应中提取用户信息用于审计日志
        JsonNode data = json.get("data");
        Long userId = (data != null && data.has(KEY_USER_ID)) ? data.get(KEY_USER_ID).asLong() : null;
        String username = (data != null && data.has(KEY_USERNAME)) ? data.get(KEY_USERNAME).asText() : null;

        if (code == 403) {
            sendAccessAuditLog(userId, username, path, exchange.getRequest(), message, 403);
            return forbidden(exchange, message);
        }
        if (code == 503) {
            sendAccessAuditLog(userId, username, path, exchange.getRequest(), message, 503);
            return writeResponse(exchange, HttpStatus.SERVICE_UNAVAILABLE, 503, message);
        }
        sendAccessAuditLog(userId, username, path, exchange.getRequest(), message, 401);
        return unauthorized(exchange, message);
    }

    /** 【等保2.0】身份头签名：HMAC-SHA256(userId + ":" + ts, internalToken)，十六进制小写 */
    private String signIdentity(String userId, String ts) {
        if (internalToken == null || internalToken.isBlank()) {
            return "";
        }
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(
                    internalToken.getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] raw = mac.doFinal((userId + ":" + ts)
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(raw);
        } catch (Exception e) {
            log.warn("身份头签名失败: {}", e.getMessage());
            return "";
        }
    }

    /**
     * 调用 admin-auth /api/auth/check（baseUrl 支持 lb:// 或 http:// 直连）。
     * 转发 X-Real-IP（前置 njet 注入的客户端真实 IP）与 X-Request-Id：
     * /check 由网关直连调用、admin-auth 端口不对外，故该头在 admin-auth 侧可信，
     * 其 AUTH_FAILURE 审计才能记录真实客户端 IP；未配置前置代理时 X-Real-IP 缺省，
     * admin-auth 回退 TCP 对端地址（=网关），与历史行为一致。
     */
    private Mono<String> callAuthCheck(String uri, String token, String bodyJson, ServerHttpRequest clientRequest) {
        //@AI-GEN:2026-10-27 [MOD] by [GLM] ZR 等保服务间鉴权：/check 为网关发起的服务间调用，携带内部令牌与网关标记
        String realIp = clientRequest.getHeaders().getFirst("X-Real-IP");
        String requestId = clientRequest.getHeaders().getFirst(HEADER_REQUEST_ID);
        return authWebClient.post()
                .uri(uri)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header("X-Internal-Token", internalToken)
                .header(GatewayMarkerFilter.MARKER_HEADER, GatewayMarkerFilter.MARKER_VALUE)
                .headers(h -> {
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

    private boolean isTimeoutMessage(Throwable e) {
        return e.getMessage() != null && e.getMessage().toLowerCase().contains("timeout");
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

    /**
     * 反复解码直到不再含 %XX（最多 3 次），用于把 %2e%2e / %252e 这类双重编码还原后再判断。
     * 非法编码抛 IllegalArgumentException，由调用方转 400。
     */
    static String decodePath(String rawPath) {
        if (rawPath == null) {
            return null;
        }
        String current = rawPath;
        for (int i = 0; i < 3 && ENCODED_SEQUENCE.matcher(current).find(); i++) {
            String decoded = org.springframework.web.util.UriUtils.decode(current, StandardCharsets.UTF_8);
            if (decoded.equals(current)) {
                break;
            }
            current = decoded;
        }
        return current;
    }

    /**
     * 解码后路径含点段（./ ../）、双斜杠、反斜杠即视为可疑。
     * 这类路径可能骗过白名单 startsWith 前缀匹配后被下游容器 normalize 成受保护路径。
     *
     * <p>【2026-11-15 FIX】补充两道防线：
     * <ul>
     *   <li>Tomcat 参数消除：每个 segment 先按第一个 {@code ';'} 截断再判断，
     *       {@code ..;jsessionid=xxx} 这类「点段+路径参数」不再漏判（Tomcat 会把
     *       {@code ;} 后内容当路径参数消除，规整出 {@code ..} 目录穿越）；</li>
     *   <li>{@code '..'} 前缀段（如 {@code ..;x}、{@code ..foo}）一律判可疑，
     *       覆盖截断前后各种变体。</li>
     * </ul>
     * 保留 {@code //} 与 {@code \\} 检查。
     */
    static boolean isSuspiciousPath(String path) {
        if (path == null) {
            return false;
        }
        if (path.contains("//") || path.contains("\\")) {
            return true;
        }
        for (String segment : path.split("/")) {
            // Tomcat 参数消除：分号后为路径参数（;jsessionid=...），先截断再判定
            int semicolon = segment.indexOf(';');
            String effective = semicolon >= 0 ? segment.substring(0, semicolon) : segment;
            if (".".equals(effective) || effective.startsWith("..")) {
                return true;
            }
        }
        return false;
    }

    private boolean isWhitelistPath(String path) {
        if (path == null) return false;
        for (String raw : authProperties.getWhitelistPaths()) {
            // 条目归一化：去首尾空白与多余尾斜杠（配置笔误 /login/ 时不再产生 /login// 匹配盲区），
            // 匹配仍是段边界语义：精确相等，或白名单路径后紧跟 "/"，
            // 防止 /loginAttack 绕过 /login（2026-11-15 FIX·COD-AUTH 白名单前缀段边界）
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
        return whitePath.isEmpty() ? null : whitePath;
    }

    private Mono<Void> unauthorized(ServerWebExchange exchange, String message) {
        return writeResponse(exchange, HttpStatus.UNAUTHORIZED, 401, message);
    }

    private Mono<Void> forbidden(ServerWebExchange exchange, String message) {
        return writeResponse(exchange, HttpStatus.FORBIDDEN, 403, message);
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
        } catch (Exception e) {
            bytes = ("{\"code\":" + code + ",\"message\":\"" + httpStatus.getReasonPhrase() + "\"}")
                    .getBytes(StandardCharsets.UTF_8);
        }
        return response.writeWith(Mono.just(response.bufferFactory().wrap(bytes)));
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 3;
    }
}
