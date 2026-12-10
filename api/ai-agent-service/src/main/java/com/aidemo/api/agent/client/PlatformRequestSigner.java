package com.aidemo.api.agent.client;

import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.common.auth.InternalAuthToken;
import com.aidemo.common.util.ServletRequestUtil;
import org.springframework.web.client.RestClient;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

/**
 * 跨服务调用统一签名头。
 *
 * <p>身份头是机械协议：租户、用户、时间戳、HMAC 与内部令牌。任何发起跨服务调用的
 * 客户端都复用同一份实现，避免各写一遍签名逻辑后口径漂移（漏签一个头就是 401/403）。
 * 这里不包含任何业务字段。
 */
public final class PlatformRequestSigner {

    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private PlatformRequestSigner() {
    }

    public static RestClient.RequestHeadersSpec<?> apply(RestClient.RequestHeadersSpec<?> spec,
                                                         TenantContext.Ctx ctx,
                                                         String traceId,
                                                         String idempotencyKey) {
        long ts = System.currentTimeMillis() / 1000L;
        String userIdStr = String.valueOf(ctx.userId());
        String tenantIdStr = String.valueOf(ctx.tenantId());
        String tsStr = String.valueOf(ts);
        String token = InternalAuthToken.get();
        spec.header("X-Tenant-Id", tenantIdStr)
                .header("X-Tenant-Sig", ServletRequestUtil.signTenant(token, userIdStr, tenantIdStr, tsStr))
                .header("X-User-Id", userIdStr)
                .header("X-Operator-Id", userIdStr)
                .header("X-User-Ts", tsStr)
                .header("X-User-Sig", signIdentity(token, userIdStr, tsStr))
                .header("X-Trace-Id", traceId == null ? "" : traceId)
                .header("X-Internal-Token", token);
        if (ctx.username() != null && !ctx.username().isBlank()) {
            spec.header("X-Operator-Name", ctx.username());
        }
        if (ctx.aclRoles() != null && !ctx.aclRoles().isEmpty()) {
            spec.header("X-Acl-Roles", String.join(",", ctx.aclRoles()));
        }
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            spec.header("X-Idempotency-Key", idempotencyKey);
        }
        return spec;
    }

    /** 用户身份签名：HMAC(token, userId:ts)；未配置内部令牌时返回空串（由下游判定）。 */
    public static String signIdentity(String token, String userId, String ts) {
        if (token == null || token.isBlank()) {
            return "";
        }
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(token.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            return HexFormat.of().formatHex(mac.doFinal((userId + ":" + ts).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            return "";
        }
    }
}
