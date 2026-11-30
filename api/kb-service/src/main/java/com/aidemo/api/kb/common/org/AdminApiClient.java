package com.aidemo.api.kb.common.org;

import com.aidemo.common.result.Result;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * admin-api 微服务调用客户端：通过 HTTP 接口获取用户所属组织与部门树，禁止跨库直查 sys_user/sys_department。
 */
@Slf4j
@Component
public class AdminApiClient {

    private static final long DEPT_CACHE_TTL_MS = 30_000L;

    private final RestClient restClient;
    private final String internalToken;

    private final AtomicReference<List<DeptDto>> cachedDepts = new AtomicReference<>(List.of());
    private volatile long cacheExpireAt = 0L;

    public AdminApiClient(@Value("${kb.admin-api.base-url:http://admin-api:8082}") String baseUrl,
                          @Value("${aidemo.internal-token:}") String internalToken) {
        this.internalToken = internalToken != null ? internalToken : "";
        this.restClient = RestClient.builder().baseUrl(baseUrl).build();
    }

    public UserProfileDto getUserProfile(long userId) {
        if (userId <= 0) {
            return null;
        }
        try {
            String userIdStr = String.valueOf(userId);
            String ts = String.valueOf(Instant.now().getEpochSecond());
            RestClient.RequestBodySpec spec = restClient.post()
                    .uri("/api/admin/user/profile/current")
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-User-Id", userIdStr)
                    .header("X-Operator-Id", userIdStr)
                    .header("X-User-Ts", ts)
                    .header("X-User-Sig", signIdentity(userIdStr, ts));
            if (StringUtils.hasText(internalToken)) {
                spec.header("X-Internal-Token", internalToken);
            }
            Result<UserProfileDto> resp = spec.body(Map.of())
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            return resp != null && resp.getCode() == 200 ? resp.getData() : null;
        } catch (Exception ex) {
            log.warn("调用 admin-api 获取用户资料失败: userId={}, err={}", userId, ex.getMessage());
            return null;
        }
    }

    public List<DeptDto> listEnabledDepts() {
        long now = System.currentTimeMillis();
        List<DeptDto> snapshot = cachedDepts.get();
        if (now < cacheExpireAt && !snapshot.isEmpty()) {
            return snapshot;
        }
        try {
            RestClient.RequestHeadersSpec<?> spec = restClient.get()
                    .uri("/api/admin/dept/list?status=1");
            if (StringUtils.hasText(internalToken)) {
                spec.header("X-Internal-Token", internalToken);
            }
            Result<List<DeptDto>> resp = spec.retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            if (resp != null && resp.getCode() == 200 && resp.getData() != null) {
                List<DeptDto> fresh = List.copyOf(resp.getData());
                cachedDepts.set(fresh);
                cacheExpireAt = now + DEPT_CACHE_TTL_MS;
                return fresh;
            }
        } catch (Exception ex) {
            log.warn("调用 admin-api 获取部门列表失败: err={}", ex.getMessage());
        }
        return cachedDepts.get();
    }

    private String signIdentity(String userId, String ts) {
        if (!StringUtils.hasText(internalToken)) {
            return "";
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(internalToken.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] raw = mac.doFinal((userId + ":" + ts).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(raw);
        } catch (Exception e) {
            return "";
        }
    }

    @Data
    public static class UserProfileDto {
        private Long id;
        private String username;
        private String realName;
        private Long departmentId;
        private String departmentName;
    }

    @Data
    public static class DeptDto {
        private Long id;
        private Long parentId;
        private String name;
    }
}
