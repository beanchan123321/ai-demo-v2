package com.aidemo.api.agent.dag;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 内存级证据对齐器：在串行主键桥接（CHAINED）场景下，按 {@code entity_id} 对齐 KB 召回实体与 DW 实时明细。
 */
@Component
public class EvidenceAligner {

    public record AlignedView(
            boolean chained,
            int kbEntityCount,
            int dwMatchedCount,
            int alignedCount,
            int kbOnlyCount,
            boolean anyKbTruncated,
            List<String> truncatedWarnings
    ) {
    }

    public AlignedView align(List<AgentEvidence> evidences) {
        if (evidences == null || evidences.isEmpty()) {
            return new AlignedView(false, 0, 0, 0, 0, false, List.of());
        }
        Set<String> kbIds = new LinkedHashSet<>();
        Set<String> dwIds = new LinkedHashSet<>();
        boolean hasTruncated = false;
        List<String> warnings = new ArrayList<>();

        for (AgentEvidence ev : evidences) {
            if (ev.sourceType() == AgentEvidence.SourceType.KNOWLEDGE_BASE && ev.extractedEntities() != null) {
                AgentEvidence.ExtractedEntities ent = ev.extractedEntities();
                if (ent.entityIds() != null) {
                    kbIds.addAll(ent.entityIds());
                }
                if (ent.truncated()) {
                    hasTruncated = true;
                    warnings.add("step=" + ev.stepId() + " (" + ent.entityType()
                            + ") truncated=true, returned=" + (ent.entityIds() == null ? 0 : ent.entityIds().size()));
                }
            } else if (ev.sourceType() == AgentEvidence.SourceType.DATA_WAREHOUSE && ev.rawPayload() != null) {
                collectDwMatchedIds(ev.rawPayload(), dwIds);
            }
        }
        if (kbIds.isEmpty()) {
            return new AlignedView(false, 0, dwIds.size(), 0, 0, hasTruncated, List.copyOf(warnings));
        }
        int aligned = 0;
        for (String id : kbIds) {
            if (dwIds.contains(id)) {
                aligned++;
            }
        }
        int dwMatched = Math.max(aligned, dwIds.size());
        return new AlignedView(true, kbIds.size(), dwMatched, aligned,
                Math.max(0, kbIds.size() - aligned), hasTruncated, List.copyOf(warnings));
    }

    private static void collectDwMatchedIds(JsonNode payload, Set<String> out) {
        JsonNode rows = payload.has("rows") ? payload.get("rows") : payload.get("records");
        if (!rows.isArray()) {
            return;
        }
        for (JsonNode row : rows) {
            if (!row.isObject()) {
                continue;
            }
            var fields = row.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> e = fields.next();
                String k = e.getKey().toLowerCase();
                if ((k.endsWith("_id") || "id".equals(k)) && !e.getValue().isNull()) {
                    out.add(e.getValue().asText());
                }
            }
        }
    }
}
