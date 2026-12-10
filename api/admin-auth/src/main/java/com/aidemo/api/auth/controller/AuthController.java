// Sonar S1192：重复字面量提取常量
// N16 来源 IP 门控：/check 不再无条件信任 X-Real-IP——仅当 TCP 直连对端属于 aidemo.security.client-ip.trusted-proxies（默认 loopback+RFC1918）时采信，否则用 remoteAddr，防 localgw/内网直连 8083 伪造审计 IP
// P1修 /check：Authorization 改可选让无凭据流量进审计分支、每请求日志降 DEBUG、限流键封顶防膨胀，COD-AUTH/COD-LOG-01
package com.aidemo.api.auth.controller;

import com.aidemo.api.auth.service.AuthService;
import com.aidemo.api.auth.support.TrustedClientIpResolver;
import com.aidemo.api.auth.vo.AuthCheckRequest;
import com.aidemo.api.auth.vo.AuthRefreshRequest;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.Result;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.lang.Nullable;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * 认证与权限验证 Controller
 * 供 Gateway 调用验证 token 和权限
 */
@Slf4j
@RestController
@RequestMapping("/api/auth")
public class AuthController {
    // Sonar S1192：重复字面量提取常量（响应体/审计字段名）
    private static final String KEY_USER_ID = "userId";
    private static final String KEY_USERNAME = "username";


    private final AuthService authService;
    private final ObjectMapper objectMapper;
    private final StringRedisTemplate redisTemplate;
    @Nullable
    private final RocketMQTemplate rocketMQTemplate;
    /** N16 客户端来源 IP 解析（可信代理门控） */
    private final TrustedClientIpResolver clientIpResolver;

    public AuthController(AuthService authService,
                          ObjectMapper objectMapper,
                          StringRedisTemplate redisTemplate,
                          @Nullable RocketMQTemplate rocketMQTemplate,
                          TrustedClientIpResolver clientIpResolver) {
        this.authService = authService;
        this.objectMapper = objectMapper;
        this.redisTemplate = redisTemplate;
        this.rocketMQTemplate = rocketMQTemplate;
        this.clientIpResolver = clientIpResolver;
    }

    /**
     * 验证token并检查权限。
     * 高频内部接口（网关每个请求调用一次），不加 @OperationLog（会淹没操作日志流水），
     * 鉴权失败/越权走 access-audit-log 审计通道。
     */
    @PostMapping("/check")
    public Result<Map<String, Object>> check(
            HttpServletRequest servletRequest,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @Valid @RequestBody(required = false) AuthCheckRequest body) {
        String path = body != null ? body.getPath() : null;
        if (log.isDebugEnabled()) {
            log.debug("[check] 认证检查, path={}", path);
        }

        // 提取 token（仅接受 Authorization 头，不接受 body 传 token）
        String token = extractBearerToken(authHeader);

        if (token == null || token.isEmpty()) {
            log.warn("Auth check failed: missing token");
            sendAccessAuditLog(null, null, path, "未登录", servletRequest);
            return Result.error(401, "未登录或token已过期");
        }

        // 验证 token
        AuthService.TokenInfo tokenInfo = authService.validateToken(token);
        if (tokenInfo == null) {
            sendAccessAuditLog(null, null, path, "token无效或已过期", servletRequest);
            return Result.error(401, "token无效或已过期");
        }

        // 检查路径权限
        // 授权 fail-closed：path 缺失时拒绝（原实现跳过检查直接放行，等保越权整改项）
        if (path == null || path.isBlank()) {
            sendAccessAuditLog(tokenInfo.getUserId(), tokenInfo.getUsername(), null, "鉴权请求缺少path", servletRequest);
            return new Result<>(403, "鉴权请求缺少目标路径", null);
        }
        boolean allowed = authService.checkPermission(tokenInfo, path, body != null ? body.getMethod() : null);
        if (!allowed) {
            // 发送越权日志
            sendAccessAuditLog(tokenInfo.getUserId(), tokenInfo.getUsername(), path, "权限不足", servletRequest);
            // 返回用户信息用于网关记录越权日志
            Map<String, Object> errorData = new HashMap<>();
            errorData.put(KEY_USER_ID, tokenInfo.getUserId());
            errorData.put(KEY_USERNAME, tokenInfo.getUsername());
            return new Result<>(403, "权限不足", errorData);
        }

        // 返回用户信息 + 权限编码
        Map<String, Object> data = new HashMap<>();
        appendUserInfo(data, tokenInfo);
        return Result.success(data);
    }

    /** Bearer Token 提取（S1541：自 check 提取，语义不变） */
    private static String extractBearerToken(String authHeader) {
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            return authHeader.substring(7);
        }
        return null;
    }

    /** 响应用户信息组装（S1541：自 check 提取，语义不变） */
    private static void appendUserInfo(Map<String, Object> data, AuthService.TokenInfo tokenInfo) {
        data.put(KEY_USER_ID, tokenInfo.getUserId());
        data.put(KEY_USERNAME, tokenInfo.getUsername());
        data.put("permCodes", tokenInfo.getPermCodes());
        data.put("roleCodes", tokenInfo.getRoleCodes());
    }

    /**
     * 发送鉴权审计日志到 RocketMQ（401 未认证与 403 越权共用；userId 为 null 即 401 场景）。
     * 401 消息按 ip+path 限速（每分钟至多 1 条）：/check 被异常流量打的时候防止审计消息洪泛。
     */
    private void sendAccessAuditLog(Long userId, String username, String path, String reason,
                                    HttpServletRequest request) {
        if (userId == null && !shouldSend401Audit(request, path)) {
            return;
        }
        try {
            Map<String, Object> msg = new HashMap<>();
            // 业务级消息ID：消费端据此做幂等去重（RocketMQ at-least-once 语义下防重复入库）
            msg.put("messageId", UUID.randomUUID().toString());
            msg.put("logType", "AUTH_FAILURE");
            msg.put(KEY_USER_ID, userId);
            msg.put(KEY_USERNAME, username);
            msg.put("accessUri", path);
            msg.put("httpMethod", request != null ? request.getMethod() : null);
            msg.put("ip", getClientIp(request));
            msg.put("userAgent", request != null ? request.getHeader("User-Agent") : null);
            msg.put("requiredPerm", reason);
            // 补齐结果字段：401 未认证 / 403 越权，消费端与网关侧 AUTH_FAILURE 记录口径一致
            msg.put("statusCode", userId == null ? 401 : 403);
            msg.put("success", false);
            msg.put("requestId", request != null ? request.getHeader("X-Request-Id") : null);

            String messageJson = objectMapper.writeValueAsString(msg);
            if (rocketMQTemplate != null) {
                rocketMQTemplate.asyncSend("access-audit-log",
                    MessageBuilder.withPayload(messageJson).build(),
                    new org.apache.rocketmq.client.producer.SendCallback() {
                        @Override
                        public void onSuccess(org.apache.rocketmq.client.producer.SendResult sendResult) {
                            log.debug("鉴权审计日志发送成功: msgId={}", sendResult.getMsgId());
                        }

                        @Override
                        public void onException(Throwable e) {
                            log.warn("鉴权审计日志发送失败: {}", e.getMessage());
                        }
                    });
            }
        } catch (Exception e) {
            log.warn("记录鉴权审计日志失败: {}", e.getMessage());
        }
    }

    /**
     * 401 审计限速：同一 ip+path 每分钟只发一条（Redis SETNX，限流失败时放行保证审计不丢）
     */
    private boolean shouldSend401Audit(HttpServletRequest request, String path) {
        try {
            String ip = getClientIp(request);
            // 键封顶：path 是调用方可控输入，截断+去控制字符防 key 膨胀与注入 //
            String safePath = path == null ? "-" : path.replaceAll("[\r\n]", "").substring(0, Math.min(120, path.length()));
            String key = "auth:401audit:" + (ip == null ? "unknown" : ip) + ":" + safePath;
            Boolean first = redisTemplate.opsForValue().setIfAbsent(key, "1", 1, TimeUnit.MINUTES);
            return Boolean.TRUE.equals(first);
        } catch (Exception e) {
            return true;
        }
    }

    private String getClientIp(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        // N16（2026-11-11）：X-Real-IP 由网关 AuthFilter 发起 /check 时透传。
        // 原实现无条件采信该头——localgw/内网直连 8083 的调用方可伪造审计 IP。
        // 现仅当 TCP 直连对端属于可信代理网段（aidemo.security.client-ip.trusted-proxies，
        // 默认 loopback + RFC1918）时采信 X-Real-IP，否则回退 remoteAddr。
        return clientIpResolver.resolve(request);
    }

    /**
     * 健康检查
     */
    @GetMapping("/health")
    public Result<String> health() {
        log.info("[health] 健康检查");
        return Result.success("Auth service is running");
    }

    /**
     * 【等保2.0】Refresh Token 刷新 — Access Token 过期后用此接口获取新 Token。
     * 每次刷新轮换 Refresh Token：旧 Token 立即作废，响应携带新 refreshToken，前端必须持久化替换。
     * 请求体: { "refreshToken": "uuid-string" }
     * 响应: 新的 accessToken + 新的 refreshToken + 用户权限信息
     */
    @OperationLog(module = "认证", operation = "刷新登录令牌", description = "刷新Token")
    @PostMapping("/refresh")
    public Result<Map<String, Object>> refresh(@Valid @RequestBody AuthRefreshRequest body) {
        log.info("[refresh] Refresh Token 刷新请求");
        AuthService.TokenInfo tokenInfo = authService.refreshToken(body.getRefreshToken());
        if (tokenInfo == null) {
            return Result.error(401, "Refresh Token 无效或已过期，请重新登录");
        }

        Map<String, Object> data = new HashMap<>();
        data.put("token", tokenInfo.getAccessToken());
        data.put("refreshToken", tokenInfo.getNewRefreshToken());
        data.put(KEY_USER_ID, tokenInfo.getUserId());
        data.put(KEY_USERNAME, tokenInfo.getUsername());
        data.put("permCodes", tokenInfo.getPermCodes());
        data.put("roleCodes", tokenInfo.getRoleCodes());
        data.put("apiPaths", tokenInfo.getApiPaths());
        return Result.success(data);
    }
}
