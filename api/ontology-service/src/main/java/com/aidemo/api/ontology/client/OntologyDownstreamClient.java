package com.aidemo.api.ontology.client;

import com.aidemo.api.ontology.config.OntologyProperties;
import com.aidemo.api.ontology.config.TenantContext;
import com.aidemo.api.ontology.dto.OntologyHubDtos;
import com.aidemo.common.auth.InternalAuthToken;
import com.aidemo.common.util.SensitiveTextMasker;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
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
    private static final Pattern EMAIL_PATTERN = Pattern.compile("([a-zA-Z0-9._%+-]{1,3})[a-zA-Z0-9._%+-]*(@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,})");
    /** 通用 IP 规则编码：由数据绑定配置驱动，Java 侧不感知任何业务类编码。 */
    private static final String RULE_IP = "IP";
    private static final Pattern IPV4_CANDIDATE = Pattern.compile("(?<![\\d.])(?:\\d{1,3}\\.){3}\\d{1,3}(?![\\d.])");
    private static final Pattern IPV6_CANDIDATE =
            Pattern.compile("(?i)(?<![0-9a-f:])(?:[0-9a-f]{0,4}:){2,7}[0-9a-f]{0,4}(?![0-9a-f:])");
    private static final int IPV6_HEXTET_COUNT = 8;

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

    public boolean isSupportedDirectService(String targetService) {
        return resolveServiceBaseUrl(targetService) != null;
    }

    /**
     * 直连下游微服务执行 TOOL 类型本体动作（不再经 ai-agent-service 中转，彻底解耦循环依赖）。
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> dispatchDirectRestAction(String targetService,
                                                        String httpMethod,
                                                        String endpointPath,
                                                        Map<String, Object> mappedParams,
                                                        String idempotencyKey,
                                                        TenantContext.Ctx ctx) {
        String baseUrl = resolveServiceBaseUrl(targetService);
        if (baseUrl == null) {
            throw new IllegalArgumentException("不支持的本体动作目标服务: " + targetService);
        }
        Map<String, Object> safeParams = mappedParams == null ? Collections.emptyMap() : mappedParams;
        String resolvedPath = resolvePathParams(endpointPath, safeParams);
        String url = baseUrl + resolvedPath;

        long ts = System.currentTimeMillis() / 1000L;
        String userIdStr = String.valueOf(ctx.userId());
        String tenantIdStr = String.valueOf(ctx.tenantId());
        String tsStr = String.valueOf(ts);
        String token = InternalAuthToken.get();
        String sig = signIdentity(token, userIdStr, tsStr);
        String tenantSig = com.aidemo.common.util.ServletRequestUtil.signTenant(token, userIdStr, tenantIdStr, tsStr);

        if ("GET".equalsIgnoreCase(httpMethod)) {
            UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(url);
            String rawPath = endpointPath == null ? "" : endpointPath;
            for (Map.Entry<String, Object> entry : safeParams.entrySet()) {
                if (entry.getValue() != null && !rawPath.contains("{" + entry.getKey() + "}")) {
                    builder.queryParam(entry.getKey(), entry.getValue());
                }
            }
            RestClient.RequestHeadersSpec<?> spec = restClient.get()
                    .uri(builder.build().toUriString())
                    .header("X-Tenant-Id", tenantIdStr)
                    .header("X-Tenant-Sig", tenantSig)
                    .header("X-User-Id", userIdStr)
                    .header("X-Operator-Id", userIdStr)
                    .header("X-User-Ts", tsStr)
                    .header("X-User-Sig", sig)
                    .header("X-Internal-Token", token);
            applyOptionalHeaders(spec, ctx, idempotencyKey);
            Map<String, Object> resp = spec.retrieve().body(new ParameterizedTypeReference<>() {});
            return resp == null ? Collections.emptyMap() : resp;
        }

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
        applyOptionalHeaders(spec, ctx, idempotencyKey);
        Map<String, Object> resp = spec.body(safeParams).retrieve().body(new ParameterizedTypeReference<>() {});
        return resp == null ? Collections.emptyMap() : resp;
    }

    private void applyOptionalHeaders(RestClient.RequestHeadersSpec<?> spec, TenantContext.Ctx ctx, String idempotencyKey) {
        if (ctx.operatorName() != null && !ctx.operatorName().isBlank()) {
            spec.header("X-Operator-Name", ctx.operatorName());
        }
        if (ctx.requestId() != null && !ctx.requestId().isBlank()) {
            spec.header("X-Request-Id", ctx.requestId());
        }
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            spec.header("X-Idempotency-Key", idempotencyKey);
        }
    }

    private String resolvePathParams(String path, Map<String, Object> params) {
        if (path == null || !path.contains("{") || params == null) {
            return path;
        }
        String resolved = path;
        for (Map.Entry<String, Object> entry : params.entrySet()) {
            String placeholder = "{" + entry.getKey() + "}";
            if (resolved.contains(placeholder) && entry.getValue() != null) {
                resolved = resolved.replace(placeholder, String.valueOf(entry.getValue()));
            }
        }
        return resolved;
    }

    private String resolveServiceBaseUrl(String targetService) {
        if (targetService == null) {
            return null;
        }
        return switch (targetService.trim().toLowerCase()) {
            case "data-warehouse" -> properties.getDataWarehouseUrl();
            case "monitor-service" -> properties.getMonitorServiceUrl();
            case "admin-api" -> properties.getAdminApiUrl();
            case "kb-service" -> properties.getKbServiceUrl();
            case "ai-gateway-service" -> properties.getAiGatewayUrl();
            default -> null;
        };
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
     * 获取数仓数据集 AI 智能元数据（摘要/推荐过滤/分组维度/指标/字段语义）；仅 data-warehouse 支持，不可达时降级返回 null。
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> fetchDatasetIntelligence(String sourceService,
                                                        String datasetOrTable,
                                                        TenantContext.Ctx ctx) {
        if (!"data-warehouse".equalsIgnoreCase(sourceService) || datasetOrTable == null || !datasetOrTable.startsWith("ds:")) {
            return null;
        }
        try {
            Map<String, Object> resp = postJson(
                    properties.getDataWarehouseUrl() + "/internal/ontology/dataset-intelligence",
                    Map.of("datasetOrTable", datasetOrTable),
                    ctx,
                    null);
            if (resp != null && resp.get("data") instanceof Map<?, ?> data) {
                return (Map<String, Object>) data;
            }
            return null;
        } catch (Exception ex) {
            log.debug("获取数据集AI智能元数据失败（降级为null）: dataset={}, err={}", datasetOrTable, ex.getMessage());
            return null;
        }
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
        return maskMap(row, rules);
    }

    private Map<String, Object> maskMap(Map<?, ?> source, Set<String> rules) {
        Map<String, Object> masked = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : source.entrySet()) {
            String key = entry.getKey() == null ? "" : String.valueOf(entry.getKey());
            masked.put(key, maskValue(key, entry.getValue(), rules));
        }
        return masked;
    }

    private Object maskValue(String fieldName, Object value, Set<String> rules) {
        if (value instanceof String str) {
            return maskStringValue(fieldName, str, rules);
        }
        if (value instanceof Map<?, ?> map) {
            return maskMap(map, rules);
        }
        if (value instanceof List<?> list) {
            List<Object> maskedList = new ArrayList<>(list.size());
            for (Object item : list) {
                maskedList.add(maskValue(fieldName, item, rules));
            }
            return maskedList;
        }
        return value;
    }

    private String maskStringValue(String fieldName, String raw, Set<String> rules) {
        String lowerField = fieldName == null ? "" : fieldName.toLowerCase();
        String result = raw;
        if (rules.contains("PHONE") || lowerField.contains("phone") || lowerField.contains("mobile")) {
            result = SensitiveTextMasker.maskPhone(result);
        }
        if (rules.contains("ID_CARD") || lowerField.contains("id_card") || lowerField.contains("idcard")) {
            result = SensitiveTextMasker.maskResidentIdCards(result);
        }
        if (rules.contains("EMAIL") || lowerField.contains("email")) {
            result = EMAIL_PATTERN.matcher(result).replaceAll("$1***$2");
        }
        if (rules.contains(RULE_IP) || isIpFieldName(lowerField)) {
            result = maskIpAddresses(result);
        }
        if (lowerField.contains("secret") || lowerField.contains("token")
                || lowerField.contains("password") || lowerField.contains("api_key") || lowerField.contains("apikey")) {
            return "[MASKED_SECRET]";
        }
        // 兜底叠加 ai-gateway-service GuardrailService 口径
        result = SensitiveTextMasker.maskPhone(result);
        result = SensitiveTextMasker.maskResidentIdCards(result);
        result = SensitiveTextMasker.maskApiKeys(result);
        return result;
    }

    /**
     * 字段名本身明确指向 IP 时做兜底脱敏；不做 contains("ip") 之类的宽匹配，避免误伤 description 等字段。
     */
    private boolean isIpFieldName(String lowerField) {
        if (lowerField.isEmpty()) {
            return false;
        }
        if ("ip".equals(lowerField) || lowerField.endsWith("_ip") || lowerField.startsWith("ip_")) {
            return true;
        }
        return lowerField.contains("ipaddress") || lowerField.contains("ip_addr")
                || "clientip".equals(lowerField) || "remoteip".equals(lowerField)
                || "sourceip".equals(lowerField) || "destip".equals(lowerField)
                || "ipv4".equals(lowerField) || "ipv6".equals(lowerField);
    }

    private String maskIpAddresses(String value) {
        OntologyProperties.Masking masking = properties.getMasking();
        OntologyProperties.Ip ipConfig = masking == null || masking.getIp() == null
                ? new OntologyProperties.Ip()
                : masking.getIp();
        String ipv4Masked = maskIpv4Addresses(value, ipConfig.getKeepSegmentsV4());
        return maskIpv6Addresses(ipv4Masked, ipConfig.getKeepSegmentsV6());
    }

    private String maskIpv4Addresses(String value, int keepSegments) {
        Matcher matcher = IPV4_CANDIDATE.matcher(value);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String masked = maskIpv4(matcher.group(), keepSegments);
            if (masked == null) {
                continue;
            }
            matcher.appendReplacement(out, Matcher.quoteReplacement(masked));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private String maskIpv4(String candidate, int keepSegments) {
        String[] parts = candidate.split("\\.");
        for (String part : parts) {
            int octet;
            try {
                octet = Integer.parseInt(part);
            } catch (NumberFormatException ex) {
                return null;
            }
            if (octet < 0 || octet > 255) {
                return null;
            }
        }
        int keep = Math.max(0, Math.min(3, keepSegments));
        StringBuilder masked = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) {
                masked.append('.');
            }
            masked.append(i < keep ? parts[i] : "*");
        }
        return masked.toString();
    }

    private String maskIpv6Addresses(String value, int keepSegments) {
        Matcher matcher = IPV6_CANDIDATE.matcher(value);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            List<String> hextets = expandIpv6(matcher.group());
            if (hextets == null) {
                continue;
            }
            matcher.appendReplacement(out, Matcher.quoteReplacement(maskIpv6(hextets, keepSegments)));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private String maskIpv6(List<String> hextets, int keepSegments) {
        int keep = Math.max(0, Math.min(IPV6_HEXTET_COUNT - 1, keepSegments));
        StringBuilder masked = new StringBuilder();
        for (int i = 0; i < hextets.size(); i++) {
            if (i > 0) {
                masked.append(':');
            }
            masked.append(i < keep ? hextets.get(i) : "*");
        }
        return masked.toString();
    }

    /**
     * 将候选 IPv6 文本展开为 8 个 hextet；不是合法地址时返回 null，避免把时间、MAC 等文本误判为 IP。
     */
    private List<String> expandIpv6(String candidate) {
        if (candidate == null || candidate.isEmpty()) {
            return null;
        }
        int compression = candidate.indexOf("::");
        if (compression >= 0 && candidate.indexOf("::", compression + 2) >= 0) {
            return null;
        }
        if (compression < 0) {
            List<String> hextets = splitHextets(candidate);
            return hextets != null && hextets.size() == IPV6_HEXTET_COUNT ? hextets : null;
        }
        List<String> left = splitHextets(candidate.substring(0, compression));
        List<String> right = splitHextets(candidate.substring(compression + 2));
        if (left == null || right == null) {
            return null;
        }
        int fill = IPV6_HEXTET_COUNT - left.size() - right.size();
        if (fill < 1) {
            return null;
        }
        List<String> hextets = new ArrayList<>(IPV6_HEXTET_COUNT);
        hextets.addAll(left);
        for (int i = 0; i < fill; i++) {
            hextets.add("0");
        }
        hextets.addAll(right);
        return hextets;
    }

    private List<String> splitHextets(String part) {
        if (part == null || part.isEmpty()) {
            return List.of();
        }
        String[] raw = part.split(":", -1);
        List<String> hextets = new ArrayList<>(raw.length);
        for (String hextet : raw) {
            if (hextet.isEmpty() || hextet.length() > 4) {
                return null;
            }
            for (int i = 0; i < hextet.length(); i++) {
                if (Character.digit(hextet.charAt(i), 16) < 0) {
                    return null;
                }
            }
            hextets.add(hextet.toLowerCase(Locale.ROOT));
        }
        return hextets;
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
