package com.aidemo.api.agent.dag;

import com.aidemo.api.agent.client.AiGatewayClient;
import com.aidemo.api.agent.config.AiAgentProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * 轻量级 DAG Planner：判定用户问题是否属于 KB × DW 双路融合（{@code PARALLEL} 或 {@code CHAINED}），
 * 并生成经 {@link DagPlanValidator} 校验的 DAG 计划；单路问题或解析失败时返回 {@link Optional#empty()}，
 * 交由现有 ReAct 主循环处理。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DagPlanner {

    private static final String DEFAULT_SYSTEM_PROMPT =
            "Plan KB x DW fusion DAG as strict JSON: {\"route\":\"PARALLEL|CHAINED|NONE\",\"goal\":\"...\",\"nodes\":[...]}.";

    private final AiGatewayClient aiGatewayClient;
    private final AiAgentProperties properties;
    private final ObjectMapper objectMapper;
    private final InternalServiceClient serviceClient;
    private StringRedisTemplate redisTemplate;

    @Autowired(required = false)
    public void setRedisTemplate(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public Optional<DagPlan> plan(long tenantId, String traceId, String userQuestion, Long kbId) {
        return plan(tenantId, traceId, userQuestion, kbId, null);
    }

    public Optional<DagPlan> plan(long tenantId, String traceId, String userQuestion, Long kbId,
                                  com.aidemo.api.agent.config.TenantContext.Ctx ctx) {
        if (userQuestion == null || userQuestion.isBlank()) {
            return Optional.empty();
        }
        String cacheKey = buildPlanCacheKey(tenantId, kbId, userQuestion);
        if (redisTemplate != null) {
            try {
                String cachedRaw = redisTemplate.opsForValue().get(cacheKey);
                if (cachedRaw != null && !cachedRaw.isBlank()) {
                    if ("NONE".equals(cachedRaw)) {
                        return Optional.empty();
                    }
                    Optional<DagPlan> cachedPlan = parsePlan(cachedRaw);
                    if (cachedPlan.isPresent()) {
                        return cachedPlan;
                    }
                }
            } catch (Exception ex) {
                log.debug("读取 DagPlanner Redis 缓存忽略: {}", ex.getMessage());
            }
        }
        try {
            String logicCode = properties.getDag() != null ? properties.getDag().getPlannerLogicCode() : "";
            String sysPrompt = properties.getDag() != null
                    && properties.getDag().getPlannerSystemPrompt() != null
                    && !properties.getDag().getPlannerSystemPrompt().isBlank()
                    ? properties.getDag().getPlannerSystemPrompt() : DEFAULT_SYSTEM_PROMPT;
            String catalogHint = loadCatalogHint(ctx, traceId);
            String userPrompt = "Question: " + userQuestion
                    + "\nTodayDate: " + java.time.LocalDate.now()
                    + (kbId != null ? "\nkbId=" + kbId : "")
                    + (catalogHint.isEmpty() ? "" : "\nAvailableOntologyAndDatasets:\n" + catalogHint);
            AiGatewayClient.ChatResult res = aiGatewayClient.chat(
                    tenantId, traceId, "agent-dag-planner", logicCode, sysPrompt, userPrompt, null);
            Optional<DagPlan> parsed = parsePlan(res.content());
            if (redisTemplate != null && res.content() != null && !res.content().isBlank()) {
                try {
                    redisTemplate.opsForValue().set(
                            cacheKey, parsed.isPresent() ? res.content() : "NONE", Duration.ofMinutes(5));
                } catch (Exception ex) {
                    log.debug("写入 DagPlanner Redis 缓存忽略: {}", ex.getMessage());
                }
            }
            log.info("DAG Planner 判定: traceId={}, matched={}, mode={}, raw={}",
                    traceId, parsed.isPresent(), parsed.map(p -> p.mode().name()).orElse("NONE"),
                    res.content() == null ? "" : res.content().replaceAll("\\s+", " "));
            return parsed;
        } catch (Exception ex) {
            log.warn("DAG Planner 调用或解析失败，回退现有编排: traceId={}, err={}", traceId, ex.getMessage());
            return Optional.empty();
        }
    }

    private static String buildPlanCacheKey(long tenantId, Long kbId, String question) {
        String normalized = question.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(normalized.getBytes(StandardCharsets.UTF_8));
            return "dag:plan:" + tenantId + ":" + (kbId == null ? 0L : kbId) + ":" + HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            return "dag:plan:" + tenantId + ":" + normalized.hashCode();
        }
    }

    private String loadCatalogHint(com.aidemo.api.agent.config.TenantContext.Ctx ctx, String traceId) {
        if (ctx == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        try {
            JsonNode dsCat = serviceClient.postJson(InternalServiceClient.SVC_DW,
                    "/internal/ontology/dataset-catalog", Map.of(), ctx, traceId);
            JsonNode datasets = dsCat.path("datasets");
            if (datasets.isArray()) {
                for (JsonNode d : datasets) {
                    sb.append("- datasetOrTable=ds:").append(d.path("datasetId").asText())
                            .append(" (").append(d.path("name").asText()).append(")");
                    JsonNode fields = d.path("fields");
                    if (fields.isArray() && !fields.isEmpty()) {
                        sb.append(" fields=[");
                        int count = 0;
                        for (JsonNode f : fields) {
                            if (count > 0) {
                                sb.append(',');
                            }
                            sb.append(f.path("originName").asText(f.path("name").asText("")));
                            if (++count >= 12) {
                                break;
                            }
                        }
                        sb.append(']');
                    }
                    sb.append('\n');
                }
            }
        } catch (Exception ex) {
            log.debug("加载数据集目录提示失败，忽略: {}", ex.getMessage());
        }
        try {
            JsonNode cat = serviceClient.getJson(InternalServiceClient.SVC_ONTOLOGY,
                    "/api/ontology/classes/catalog", ctx, traceId);
            JsonNode items = cat.has("classes") ? cat.get("classes") : cat;
            if (items.isArray()) {
                for (JsonNode c : items) {
                    sb.append("- classCode=").append(c.path("code").asText())
                            .append(" (").append(c.path("name").asText()).append(")\n");
                }
            }
        } catch (Exception ex) {
            log.debug("加载本体目录提示失败，忽略: {}", ex.getMessage());
        }
        try {
            JsonNode metrics = serviceClient.postJson(InternalServiceClient.SVC_DW,
                    "/api/warehouse/semantic/metrics/list", Map.of("approvalStatus", "PUBLISHED"), ctx, traceId);
            JsonNode dims = serviceClient.postJson(InternalServiceClient.SVC_DW,
                    "/api/warehouse/semantic/dimensions/list", Map.of(), ctx, traceId);
            if (metrics.isArray() && !metrics.isEmpty()) {
                sb.append("AvailableSemanticMetricsAndDimensions (prefer queryMode=SEMANTIC_MQL):\n");
                for (JsonNode m : metrics) {
                    sb.append("- metricCode=").append(m.path("code").asText())
                            .append(" (").append(m.path("name").asText())
                            .append(", type=").append(m.path("metricType").asText())
                            .append(", modelId=").append(m.path("modelId").asText())
                            .append(", timeDimCode=").append(m.path("timeDimCode").asText())
                            .append(", unit=").append(m.path("unit").asText()).append(")\n");
                }
                if (dims.isArray()) {
                    for (JsonNode d : dims) {
                        sb.append("- dimCode=").append(d.path("code").asText())
                                .append(" (").append(d.path("name").asText())
                                .append(", type=").append(d.path("dimType").asText())
                                .append(", modelId=").append(d.path("modelId").asText()).append(")\n");
                    }
                }
            }
        } catch (Exception ex) {
            log.debug("加载语义层指标目录提示失败，忽略: {}", ex.getMessage());
        }
        return sb.toString();
    }

    Optional<DagPlan> parsePlan(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String cleaned = stripCodeFence(raw.trim());
        try {
            JsonNode root = objectMapper.readTree(cleaned);
            String route = root.path("route").asText("NONE").trim().toUpperCase();
            if ("NONE".equals(route) || !root.has("nodes") || !root.get("nodes").isArray()
                    || root.get("nodes").isEmpty()) {
                return Optional.empty();
            }
            DagPlan.ExecutionMode mode = DagPlan.ExecutionMode.valueOf(route);
            java.util.List<DagPlan.DagNode> rawNodes = objectMapper.convertValue(root.get("nodes"),
                    objectMapper.getTypeFactory().constructCollectionType(java.util.List.class, DagPlan.DagNode.class));
            java.util.List<DagPlan.DagNode> normalizedNodes = rawNodes.stream()
                    .map(n -> (n.dependsOn().isEmpty() && n.mode() == DagPlan.ExecutionMode.PARALLEL && !n.inputMapping().isEmpty())
                            ? new DagPlan.DagNode(n.stepId(), n.agent(), n.mode(), n.dependsOn(), Map.of(), n.params())
                            : n)
                    .toList();
            DagPlan plan = new DagPlan(root.path("goal").asText(""), mode, normalizedNodes);
            DagPlanValidator.validateAndLayer(plan);
            return Optional.of(plan);
        } catch (Exception ex) {
            log.warn("DAG Plan 校验未通过，回退 ReAct: err={}, raw={}", ex.getMessage(), cleaned);
            return Optional.empty();
        }
    }

    private static String stripCodeFence(String s) {
        if (s.startsWith("```")) {
            int firstNl = s.indexOf('\n');
            int lastFence = s.lastIndexOf("```");
            if (firstNl > 0 && lastFence > firstNl) {
                return s.substring(firstNl + 1, lastFence).trim();
            }
        }
        return s;
    }
}
