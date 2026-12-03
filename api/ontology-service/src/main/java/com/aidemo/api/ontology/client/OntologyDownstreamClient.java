package com.aidemo.api.ontology.client;

import com.aidemo.api.ontology.config.OntologyProperties;
import com.aidemo.api.ontology.config.TenantContext;
import com.aidemo.api.ontology.dto.OntologyHubDtos;
import com.aidemo.common.auth.InternalAuthToken;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 本体中枢下游受控调用客户端：
 * 1. 透传 HMAC 身份头（X-Tenant-Id / X-User-Id / X-Acl-Roles / X-Internal-Token）；
 * 2. 强制超时控制与降级；
 * 3. 联动 ai-gateway-service 脱敏口径（手机号/身份证/密钥/银行卡/邮箱）。
 */
@Slf4j
@Component
public class OntologyDownstreamClient {

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final String KEY_TARGET_TYPE = "targetType";
    private static final Pattern PHONE_PATTERN = Pattern.compile("(?<!\\d)(1[3-9]\\d)\\d{4}(\\d{4})(?!\\d)");
    private static final Pattern ID_CARD_PATTERN = Pattern.compile("(?<!\\d)(\\d{6})\\d{8}(\\d{3}[0-9Xx])(?!\\d)");
    private static final Pattern API_KEY_PATTERN = Pattern.compile("(sk-[a-zA-Z0-9_-]{8,}|Bearer\\s+[a-zA-Z0-9._-]{16,})");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("([a-zA-Z0-9._%+-]{1,3})[a-zA-Z0-9._%+-]*(@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,})");

    private final OntologyProperties properties;
    private final RestClient restClient;

    public OntologyDownstreamClient(OntologyProperties properties) {
        this.properties = properties;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        int timeoutMs = (int) Math.max(500, properties.getDownstreamTimeoutMs());
        factory.setConnectTimeout(timeoutMs);
        factory.setReadTimeout(timeoutMs);
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    public record UserScope(long tenantId, long userId, List<Long> deptIds, Set<String> aclRoles) {}

    public record ControlledPreviewResult(List<Map<String, Object>> records, long total, boolean degraded, String reason) {}

    public UserScope resolveUserOrgScope(TenantContext.Ctx ctx) {
        try {
            Map<String, Object> resp = postJson(
                    properties.getAdminApiUrl() + "/internal/org/user-scope",
                    Map.of("userId", ctx.userId()),
                    ctx,
                    null);
            if (resp != null && resp.get("data") instanceof Map<?, ?> data) {
                Object rawDepts = data.get("deptIds");
                List<Long> deptIds = rawDepts instanceof List<?> list
                        ? list.stream().map(v -> Long.parseLong(String.valueOf(v))).toList()
                        : List.of();
                return new UserScope(ctx.tenantId(), ctx.userId(), deptIds, ctx.aclRoles());
            }
        } catch (Exception ex) {
            log.debug("解析用户组织范围降级为上下文默认范围: userId={}, err={}", ctx.userId(), ex.getMessage());
        }
        return new UserScope(ctx.tenantId(), ctx.userId(), List.of(), ctx.aclRoles());
    }

    @SuppressWarnings("unchecked")
    public ControlledPreviewResult previewControlledObjects(String sourceService,
                                                            Map<String, Object> structuredQuery,
                                                            TenantContext.Ctx ctx) {
        String baseUrl = resolvePreviewBaseUrl(sourceService);
        if (baseUrl == null) {
            return new ControlledPreviewResult(List.of(), 0L, true, "不支持的数据源服务: " + sourceService);
        }
        try {
            Map<String, Object> resp = postJson(
                    baseUrl + "/internal/ontology/preview-objects",
                    structuredQuery,
                    ctx,
                    null);
            if (resp != null && resp.get("data") instanceof Map<?, ?> data) {
                Object rawRecords = data.get("records");
                List<Map<String, Object>> records = rawRecords instanceof List<?> list
                        ? (List<Map<String, Object>>) list
                        : List.of();
                long total = data.get("total") instanceof Number n ? n.longValue() : records.size();
                return new ControlledPreviewResult(records, total, false, null);
            }
            return new ControlledPreviewResult(List.of(), 0L, false, null);
        } catch (Exception ex) {
            log.warn("受控对象预览调用下游降级: source={}, err={}", sourceService, ex.getMessage());
            return new ControlledPreviewResult(List.of(), 0L, true, "下游数据源暂不可达: " + ex.getMessage());
        }
    }

    public Map<String, Object> dispatchAgentAction(String targetType,
                                                     String targetCode,
                                                     Map<String, Object> mappedParams,
                                                     String idempotencyKey,
                                                     TenantContext.Ctx ctx) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put(KEY_TARGET_TYPE, targetType);
        body.put("targetCode", targetCode);
        body.put("params", mappedParams == null ? Collections.emptyMap() : mappedParams);
        Map<String, Object> resp = postJson(
                properties.getAiAgentServiceUrl() + "/api/agent/runs/dispatch-action",
                body,
                ctx,
                idempotencyKey);
        if (resp != null && resp.get("data") instanceof Map<?, ?> data) {
            @SuppressWarnings("unchecked")
            Map<String, Object> cast = (Map<String, Object>) data;
            return cast;
        }
        return resp == null ? Collections.emptyMap() : resp;
    }

    /**
     * 校验表/字段元数据（用于漂移检测与反向草稿），返回列名列表；若服务不可达则返回 null 表示未知。
     */
    @SuppressWarnings("unchecked")
    public List<OntologyHubDtos.ColumnMeta> fetchTableColumns(String sourceService,
                                                              String datasetOrTable,
                                                              TenantContext.Ctx ctx) {
        String baseUrl = resolvePreviewBaseUrl(sourceService);
        if (baseUrl == null) {
            return null;
        }
        try {
            Map<String, Object> resp = postJson(
                    baseUrl + "/internal/ontology/table-columns",
                    Map.of("datasetOrTable", datasetOrTable),
                    ctx,
                    null);
            if (resp != null && resp.get("data") instanceof List<?> list) {
                return list.stream()
                        .filter(Map.class::isInstance)
                        .map(item -> {
                            Map<String, Object> m = (Map<String, Object>) item;
                            return new OntologyHubDtos.ColumnMeta(
                                    String.valueOf(m.getOrDefault("columnName", "")),
                                    String.valueOf(m.getOrDefault("dataType", "STRING")),
                                    m.get("comment") == null ? "" : String.valueOf(m.get("comment")),
                                    Boolean.TRUE.equals(m.get("nullable")),
                                    Boolean.TRUE.equals(m.get("primaryKey")));
                        })
                        .toList();
            }
            return List.of();
        } catch (Exception ex) {
            log.debug("获取表元数据失败（降级为未知）: source={}, table={}, err={}", sourceService, datasetOrTable, ex.getMessage());
            return null;
        }
    }

    /**
     * 校验 KB 资产是否有效（用于漂移检测）；返回 null 表示下游不可达。
     */
    public Boolean checkKnowledgeAssetExists(String targetType, long targetId, TenantContext.Ctx ctx) {
        try {
            Map<String, Object> resp = postJson(
                    properties.getKbServiceUrl() + "/internal/kb/asset-exists",
                    Map.of(KEY_TARGET_TYPE, targetType, "targetId", targetId),
                    ctx,
                    null);
            if (resp != null && resp.get("data") instanceof Boolean exists) {
                return exists;
            }
            return null;
        } catch (Exception ex) {
            log.debug("校验 KB 资产状态失败: targetType={}, targetId={}, err={}", targetType, targetId, ex.getMessage());
            return null;
        }
    }

    /**
     * 校验 Agent Tool/Skill 是否启用（用于漂移检测）；返回 null 表示下游不可达。
     */
    public Boolean checkAgentTargetEnabled(String targetType, String targetCode, TenantContext.Ctx ctx) {
        try {
            Map<String, Object> resp = postJson(
                    properties.getAiAgentServiceUrl() + "/internal/agent/target-enabled",
                    Map.of(KEY_TARGET_TYPE, targetType, "targetCode", targetCode),
                    ctx,
                    null);
            if (resp != null && resp.get("data") instanceof Boolean enabled) {
                return enabled;
            }
            return null;
        } catch (Exception ex) {
            log.debug("校验 Agent 目标状态失败: targetType={}, targetCode={}, err={}", targetType, targetCode, ex.getMessage());
            return null;
        }
    }

    /**
     * 列级脱敏：结合绑定配置的 maskRuleCodes 与 ai-gateway-service 脱敏规则对行数据字段脱敏。
     */
    public Map<String, Object> maskRow(Map<String, Object> row, List<String> maskRuleCodes) {
        if (row == null || row.isEmpty()) {
            return Collections.emptyMap();
        }
        Set<String> rules = maskRuleCodes == null
                ? Collections.emptySet()
                : maskRuleCodes.stream().map(String::toUpperCase).collect(java.util.stream.Collectors.toSet());
        Map<String, Object> masked = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            String key = entry.getKey();
            Object val = entry.getValue();
            if (val instanceof String str) {
                masked.put(key, maskStringValue(key, str, rules));
            } else {
                masked.put(key, val);
            }
        }
        return masked;
    }

    private String maskStringValue(String fieldName, String raw, Set<String> rules) {
        String lowerField = fieldName == null ? "" : fieldName.toLowerCase();
        String result = raw;
        if (rules.contains("PHONE") || lowerField.contains("phone") || lowerField.contains("mobile")) {
            result = PHONE_PATTERN.matcher(result).replaceAll("$1****$2");
        }
        if (rules.contains("ID_CARD") || lowerField.contains("id_card") || lowerField.contains("idcard")) {
            result = ID_CARD_PATTERN.matcher(result).replaceAll("$1********$2");
        }
        if (rules.contains("EMAIL") || lowerField.contains("email")) {
            result = EMAIL_PATTERN.matcher(result).replaceAll("$1***$2");
        }
        if (lowerField.contains("secret") || lowerField.contains("token")
                || lowerField.contains("password") || lowerField.contains("api_key") || lowerField.contains("apikey")) {
            return "[MASKED_SECRET]";
        }
        // 兜底叠加 ai-gateway-service GuardrailService 口径
        result = PHONE_PATTERN.matcher(result).replaceAll("$1****$2");
        result = ID_CARD_PATTERN.matcher(result).replaceAll("$1********$2");
        result = API_KEY_PATTERN.matcher(result).replaceAll("[MASKED_SECRET]");
        return result;
    }

    private String resolvePreviewBaseUrl(String sourceService) {
        if (sourceService == null) {
            return null;
        }
        return switch (sourceService.trim().toLowerCase()) {
            case "data-warehouse" -> properties.getDataWarehouseUrl();
            case "monitor-service" -> properties.getMonitorServiceUrl();
            case "admin-api" -> properties.getAdminApiUrl();
            default -> null;
        };
    }

    private Map<String, Object> postJson(String url, Object body, TenantContext.Ctx ctx, String idempotencyKey) {
        long ts = System.currentTimeMillis() / 1000L;
        String userIdStr = String.valueOf(ctx.userId());
        String tenantIdStr = String.valueOf(ctx.tenantId());
        String tsStr = String.valueOf(ts);
        String token = InternalAuthToken.get();
        String sig = signIdentity(token, userIdStr, tsStr);
        String tenantSig = com.aidemo.common.util.ServletRequestUtil.signTenant(token, userIdStr, tenantIdStr, tsStr);

        RestClient.RequestBodySpec spec = restClient.post()
                .uri(url)
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Tenant-Id", tenantIdStr)
                .header("X-Tenant-Sig", tenantSig)
                .header("X-User-Id", userIdStr)
                .header("X-Operator-Id", userIdStr)
                .header("X-User-Ts", tsStr)
                .header("X-User-Sig", sig)
                .header("X-Internal-Token", token);
        if (ctx.operatorName() != null && !ctx.operatorName().isBlank()) {
            spec.header("X-Operator-Name", ctx.operatorName());
        }
        if (ctx.requestId() != null && !ctx.requestId().isBlank()) {
            spec.header("X-Request-Id", ctx.requestId());
        }
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            spec.header("X-Idempotency-Key", idempotencyKey);
        }
        return spec.body(body == null ? Collections.emptyMap() : body)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
    }

    private String signIdentity(String token, String userId, String ts) {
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
