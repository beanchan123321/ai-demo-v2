package com.aidemo.api.agent.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 工具出参与长会话上下文裁剪器：默认最大 4 KB，防上下文膨胀。
 */
@Component
@RequiredArgsConstructor
public class ToolResultTrimmer {

    public static final int MAX_BYTES = 4096;
    private static final int MAX_ARRAY_ITEMS = 12;
    private static final Set<String> NOISY_FIELDS = Set.of("embedding", "vector", "rawBytes", "stackTrace");
    private static final List<String> SEMANTIC_PRESERVE_FIELDS = List.of(
            "querySource", "appliedMql", "metricDefinitions", "drilldownContext", "ontologyBindings");

    private final ObjectMapper objectMapper;

    public record TrimResult(String content, boolean trimmed) {}

    public TrimResult trim(String raw) {
        if (raw == null || raw.isBlank()) {
            return new TrimResult("{}", false);
        }
        String candidate = raw;
        boolean modified = false;
        try {
            JsonNode root = objectMapper.readTree(raw);
            JsonNode pruned = pruneNode(root);
            String serialized = objectMapper.writeValueAsString(pruned);
            if (serialized.getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES) {
                if (serialized.length() < raw.length()) {
                    modified = true;
                }
                return new TrimResult(serialized, modified);
            }
            String structured = buildStructuredSummary(root, pruned);
            if (structured != null && structured.getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES) {
                return new TrimResult(structured, true);
            }
            candidate = serialized;
            modified = true;
        } catch (Exception ignored) {
            // 非 JSON 原文按字节截断
        }

        byte[] bytes = candidate.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= MAX_BYTES) {
            return new TrimResult(candidate, modified);
        }

        int cut = Math.min(candidate.length(), MAX_BYTES - 64);
        while (cut > 0 && candidate.substring(0, cut).getBytes(StandardCharsets.UTF_8).length > MAX_BYTES - 64) {
            cut -= 32;
        }
        String truncated = candidate.substring(0, Math.max(cut, 0)) + "...(trimmed_4kb)";
        return new TrimResult(truncated, true);
    }

    public List<String> compactHistory(List<String> history, int maxEntries) {
        if (history == null || history.size() <= maxEntries) {
            return history;
        }
        int keepTail = Math.max(4, maxEntries - 1);
        int headCount = history.size() - keepTail;
        StringBuilder digest = new StringBuilder("EARLIER_STEPS_SUMMARY(" + headCount + " entries): ");
        for (int i = 0; i < headCount; i++) {
            String item = history.get(i);
            String line = item.replace('\n', ' ');
            digest.append('[').append(i + 1).append("] ")
                    .append(line.length() > 120 ? line.substring(0, 120) + "..." : line)
                    .append("; ");
        }
        List<String> compacted = new ArrayList<>();
        compacted.add(digest.toString());
        compacted.addAll(history.subList(headCount, history.size()));
        return compacted;
    }

    private String buildStructuredSummary(JsonNode original, JsonNode pruned) {
        try {
            for (int stringCap : new int[]{600, 240, 80}) {
                ObjectNode summary = objectMapper.createObjectNode();
                summary.put("truncated", true);
                if (original.isArray()) {
                    summary.put("totalCount", original.size());
                    ArrayNode samples = objectMapper.createArrayNode();
                    int maxItems = Math.min(pruned.size(), stringCap == 600 ? 6 : 3);
                    for (int i = 0; i < maxItems; i++) {
                        samples.add(capStrings(pruned.get(i), stringCap));
                    }
                    summary.set("sampleItems", samples);
                } else if (original.isObject()) {
                    ObjectNode stats = objectMapper.createObjectNode();
                    Iterator<Map.Entry<String, JsonNode>> fields = pruned.fields();
                    while (fields.hasNext()) {
                        Map.Entry<String, JsonNode> entry = fields.next();
                        String key = entry.getKey();
                        JsonNode origVal = original.path(key);
                        JsonNode val = entry.getValue();
                        if (origVal.isArray()) {
                            stats.put(key + "_totalCount", origVal.size());
                            ArrayNode samples = objectMapper.createArrayNode();
                            int maxItems = Math.min(val.size(), stringCap == 600 ? 5 : 2);
                            for (int i = 0; i < maxItems; i++) {
                                samples.add(capStrings(val.get(i), stringCap));
                            }
                            summary.set(key, samples);
                        } else {
                            summary.set(key, capStrings(val, stringCap));
                        }
                    }
                    if (!stats.isEmpty()) {
                        summary.set("stats", stats);
                    }
                }
                copySemanticFields(original, summary);
                String json = objectMapper.writeValueAsString(summary);
                if (json.getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES) {
                    return json;
                }
            }
            ObjectNode minimal = objectMapper.createObjectNode();
            minimal.put("truncated", true);
            if (original.isArray()) {
                minimal.put("totalCount", original.size());
            } else if (original.has("total")) {
                minimal.set("total", original.get("total"));
            }
            copySemanticFields(original, minimal);
            minimal.put("summary", "PAYLOAD_EXCEEDED_4KB_SEE_EVIDENCE");
            String minJson = objectMapper.writeValueAsString(minimal);
            if (minJson.getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES) {
                return minJson;
            }
            // 超限时仅保留轻量语义锚点（querySource / ontologyBindings / 精简版 drilldownContext）
            ObjectNode compact = objectMapper.createObjectNode();
            compact.put("truncated", true);
            if (original.has("querySource")) {
                compact.set("querySource", original.get("querySource"));
            }
            if (original.has("ontologyBindings")) {
                compact.set("ontologyBindings", original.get("ontologyBindings"));
            }
            if (original.has("drilldownContext") && original.get("drilldownContext").isObject()) {
                JsonNode dd = original.get("drilldownContext");
                ObjectNode slimDd = objectMapper.createObjectNode();
                if (dd.has("supported")) {
                    slimDd.set("supported", dd.get("supported"));
                }
                if (dd.has("datasetId")) {
                    slimDd.set("datasetId", dd.get("datasetId"));
                }
                if (dd.has("metricCode")) {
                    slimDd.set("metricCode", dd.get("metricCode"));
                }
                compact.set("drilldownContext", slimDd);
            }
            compact.put("summary", "PAYLOAD_EXCEEDED_4KB_SEE_EVIDENCE");
            return objectMapper.writeValueAsString(compact);
        } catch (Exception ex) {
            return null;
        }
    }

    private static void copySemanticFields(JsonNode src, ObjectNode target) {
        if (src == null || !src.isObject()) {
            return;
        }
        for (String key : SEMANTIC_PRESERVE_FIELDS) {
            if (src.has(key) && !src.get(key).isNull()) {
                target.set(key, src.get(key));
            }
        }
    }

    private JsonNode capStrings(JsonNode node, int maxChars) {
        if (node == null) {
            return null;
        }
        if (node.isTextual()) {
            String text = node.asText();
            if (text.length() > maxChars) {
                return objectMapper.getNodeFactory().textNode(text.substring(0, maxChars) + "...");
            }
            return node;
        }
        if (node.isObject()) {
            ObjectNode obj = objectMapper.createObjectNode();
            node.fields().forEachRemaining(e -> obj.set(e.getKey(), capStrings(e.getValue(), maxChars)));
            return obj;
        }
        if (node.isArray()) {
            ArrayNode arr = objectMapper.createArrayNode();
            int cap = Math.min(node.size(), 5);
            for (int i = 0; i < cap; i++) {
                arr.add(capStrings(node.get(i), maxChars));
            }
            return arr;
        }
        return node;
    }

    private JsonNode pruneNode(JsonNode node) {
        if (node == null) {
            return null;
        }
        if (node.isObject()) {
            ObjectNode obj = objectMapper.createObjectNode();
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                if (!NOISY_FIELDS.contains(entry.getKey())) {
                    obj.set(entry.getKey(), pruneNode(entry.getValue()));
                }
            }
            return obj;
        }
        if (node.isArray()) {
            ArrayNode arr = objectMapper.createArrayNode();
            int limit = Math.min(node.size(), MAX_ARRAY_ITEMS);
            for (int i = 0; i < limit; i++) {
                arr.add(pruneNode(node.get(i)));
            }
            return arr;
        }
        return node;
    }
}
