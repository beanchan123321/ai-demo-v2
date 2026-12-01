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
            if (serialized.length() < raw.length()) {
                candidate = serialized;
                modified = true;
            }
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
