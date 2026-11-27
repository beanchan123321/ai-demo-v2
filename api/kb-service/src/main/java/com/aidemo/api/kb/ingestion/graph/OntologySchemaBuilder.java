package com.aidemo.api.kb.ingestion.graph;

import com.aidemo.api.kb.common.approval.ApprovalStatus;
import com.aidemo.api.kb.ontology.entity.OntClass;
import com.aidemo.api.kb.ontology.entity.OntProperty;
import com.aidemo.api.kb.ontology.entity.OntRelation;
import com.aidemo.api.kb.ontology.mapper.OntClassMapper;
import com.aidemo.api.kb.ontology.mapper.OntPropertyMapper;
import com.aidemo.api.kb.ontology.mapper.OntRelationMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 读取 MySQL 已审批通过的本体（ont_class/ont_property/ont_relation），拼装为 JSON Schema。
 */
@Component
@RequiredArgsConstructor
public class OntologySchemaBuilder {

    private final OntClassMapper ontClassMapper;
    private final OntPropertyMapper ontPropertyMapper;
    private final OntRelationMapper ontRelationMapper;
    private final ObjectMapper objectMapper;

    public record OntologySnapshot(String jsonSchema, String promptDescription, boolean empty) {}

    public OntologySnapshot buildForTenant(long tenantId) {
        List<OntClass> approvedClasses = ontClassMapper.selectAll(tenantId).stream()
                .filter(c -> ApprovalStatus.APPROVED.name().equals(c.getApprovalStatus()))
                .toList();

        if (approvedClasses.isEmpty()) {
            return new OntologySnapshot(null, "", true);
        }

        Set<Long> approvedClassIds = approvedClasses.stream()
                .map(OntClass::getId)
                .collect(Collectors.toSet());

        List<String> classCodes = approvedClasses.stream().map(OntClass::getCode).toList();
        StringBuilder desc = new StringBuilder("可用本体类：\n");
        for (OntClass clazz : approvedClasses) {
            List<OntProperty> props = ontPropertyMapper.selectByClass(tenantId, clazz.getId());
            String propText = props.stream()
                    .map(p -> p.getCode() + "(" + p.getName() + ":" + p.getDataType() + ")")
                    .collect(Collectors.joining(", "));
            desc.append("- ").append(clazz.getCode()).append(" (").append(clazz.getName()).append(")");
            if (!propText.isEmpty()) {
                desc.append(" 属性: [").append(propText).append("]");
            }
            desc.append("\n");
        }

        List<OntRelation> relations = ontRelationMapper.selectByClass(tenantId, null).stream()
                .filter(r -> approvedClassIds.contains(r.getSourceClassId())
                        && approvedClassIds.contains(r.getTargetClassId()))
                .toList();
        List<String> relationCodes = new ArrayList<>();
        if (!relations.isEmpty()) {
            desc.append("可用本体关系：\n");
            for (OntRelation rel : relations) {
                relationCodes.add(rel.getCode());
                desc.append("- ").append(rel.getCode()).append(" (").append(rel.getName()).append(")\n");
            }
        }

        String schemaJson = buildJsonSchema(classCodes, relationCodes);
        return new OntologySnapshot(schemaJson, desc.toString(), false);
    }

    private String buildJsonSchema(List<String> classCodes, List<String> relationCodes) {
        Map<String, Object> entityProps = new LinkedHashMap<>();
        entityProps.put("name", Map.of("type", "string"));
        entityProps.put("classCode", Map.of("type", "string", "enum", classCodes));
        entityProps.put("aliases", Map.of("type", "array", "items", Map.of("type", "string")));
        entityProps.put("properties", Map.of("type", "object", "additionalProperties", true));

        Map<String, Object> entityItem = new LinkedHashMap<>();
        entityItem.put("type", "object");
        entityItem.put("properties", entityProps);
        entityItem.put("required", List.of("name", "classCode"));

        Map<String, Object> relProps = new LinkedHashMap<>();
        relProps.put("sourceName", Map.of("type", "string"));
        relProps.put("relationCode", relationCodes.isEmpty()
                ? Map.of("type", "string")
                : Map.of("type", "string", "enum", relationCodes));
        relProps.put("targetName", Map.of("type", "string"));

        Map<String, Object> relItem = new LinkedHashMap<>();
        relItem.put("type", "object");
        relItem.put("properties", relProps);
        relItem.put("required", List.of("sourceName", "relationCode", "targetName"));

        Map<String, Object> rootProps = new LinkedHashMap<>();
        rootProps.put("entities", Map.of("type", "array", "items", entityItem));
        rootProps.put("relations", Map.of("type", "array", "items", relItem));

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("type", "object");
        root.put("properties", rootProps);
        root.put("required", List.of("entities", "relations"));
        root.put("additionalProperties", false);

        return objectMapper.writeValueAsString(root);
    }
}
