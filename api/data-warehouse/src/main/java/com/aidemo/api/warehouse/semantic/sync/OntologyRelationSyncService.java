package com.aidemo.api.warehouse.semantic.sync;

import com.aidemo.api.warehouse.entity.DwDatasetJoin;
import com.aidemo.api.warehouse.mapper.DwDatasetJoinMapper;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemModel;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemRelation;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemModelMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemRelationMapper;
import com.aidemo.common.http.RestClients;
import com.aidemo.common.util.IdUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * 从 {@code ontology-service} 只读拉取 {@code OntClass} 与 {@code OntRelation} 导入 {@code sem_relation} 草稿。
 *
 * <p>严格遵守轻耦合红线：
 * <ul>
 *   <li>仅只读调用 {@code GET /api/ontology/classes/catalog} 与 {@code POST /api/ontology/relations/list}；</li>
 *   <li>导入的 {@code sem_relation} 默认置为 {@code DISABLED}，绝不自动激活；</li>
 *   <li>优先依据 {@code dw_dataset_join} 或双方模型 {@code primaryKeyCol} 推断预填 {@code joinKeysJson}，待人工确认后启用。</li>
 * </ul>
 */
@Slf4j
@Service
public class OntologyRelationSyncService {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);

    private final SemModelMapper modelMapper;
    private final SemRelationMapper relationMapper;
    private final DwDatasetJoinMapper datasetJoinMapper;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;
    private final String internalToken;

    @Autowired
    public OntologyRelationSyncService(
            SemModelMapper modelMapper,
            SemRelationMapper relationMapper,
            DwDatasetJoinMapper datasetJoinMapper,
            ObjectMapper objectMapper,
            @Value("${warehouse.ontology.base-url:http://ontology-service:8095}") String ontologyBaseUrl,
            @Value("${aidemo.internal-token:}") String internalToken) {
        this.modelMapper = modelMapper;
        this.relationMapper = relationMapper;
        this.datasetJoinMapper = datasetJoinMapper;
        this.objectMapper = objectMapper;
        this.internalToken = internalToken != null ? internalToken : "";
        String base = ontologyBaseUrl.endsWith("/")
                ? ontologyBaseUrl.substring(0, ontologyBaseUrl.length() - 1) : ontologyBaseUrl;
        this.restClient = RestClients.builder(CONNECT_TIMEOUT, READ_TIMEOUT)
                .baseUrl(base)
                .defaultHeader("X-Internal-Token", this.internalToken)
                .build();
    }

    public record ImportResult(
            int totalFetched,
            int importedCount,
            int skippedCount,
            List<SemRelation> importedRelations
    ) {
    }

    @Transactional(rollbackFor = Exception.class)
    public ImportResult importFromOntology(String operator) {
        var getSpec = restClient.get().uri("/api/ontology/classes/catalog");
        applySystemSignature(getSpec);
        String catalogJson = getSpec.retrieve().body(String.class);

        var postSpec = restClient.post().uri("/api/ontology/relations/list");
        applySystemSignature(postSpec);
        String relationsJson = postSpec.body(Map.of()).retrieve().body(String.class);
        return importFromPayloads(catalogJson, relationsJson, operator);
    }

    private void applySystemSignature(RestClient.RequestHeadersSpec<?> spec) {
        String userId = "0";
        String ts = String.valueOf(System.currentTimeMillis() / 1000L);
        spec.header("X-User-Id", userId);
        spec.header("X-Operator-Id", userId);
        spec.header("X-User-Ts", ts);
        if (!internalToken.isBlank()) {
            spec.header("X-User-Sig", sign(internalToken, userId + ":" + ts));
        }
    }

    private static String sign(String secret, String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            return "";
        }
    }

    /**
     * 可测试核心导入逻辑：解析 catalog 与 relations JSON 并落库 {@code DISABLED} 草稿。
     */
    @Transactional(rollbackFor = Exception.class)
    public ImportResult importFromPayloads(String catalogJson, String relationsJson, String operator) {
        Map<Long, String> classIdToCode = parseClassIdToCode(catalogJson);
        List<JsonNode> ontRelations = parseRelations(relationsJson);
        if (ontRelations.isEmpty()) {
            return new ImportResult(0, 0, 0, List.of());
        }

        List<SemModel> allModels = modelMapper.selectList(null, null);
        Map<String, SemModel> modelByOntCode = new HashMap<>();
        if (allModels != null) {
            for (SemModel m : allModels) {
                if (m.getOntologyObjectCode() != null && !m.getOntologyObjectCode().isBlank()) {
                    modelByOntCode.putIfAbsent(m.getOntologyObjectCode().trim(), m);
                }
            }
        }

        String op = (operator == null || operator.isBlank()) ? "system" : operator.trim();
        List<SemRelation> imported = new ArrayList<>();
        int skipped = 0;

        for (JsonNode relNode : ontRelations) {
            long sourceClassId = relNode.path("sourceClassId").asLong(0L);
            long targetClassId = relNode.path("targetClassId").asLong(0L);
            String linkCode = relNode.path("code").asText("").trim();
            if (linkCode.isBlank()) {
                skipped++;
                continue;
            }
            String leftClassCode = classIdToCode.get(sourceClassId);
            String rightClassCode = classIdToCode.get(targetClassId);
            SemModel leftModel = leftClassCode != null ? modelByOntCode.get(leftClassCode) : null;
            SemModel rightModel = rightClassCode != null ? modelByOntCode.get(rightClassCode) : null;
            if (leftModel == null || rightModel == null) {
                skipped++;
                continue;
            }

            String relCode = "ont_" + linkCode;
            if (relationMapper.countByCode(relCode, null) > 0) {
                skipped++;
                continue;
            }

            SemRelation semRel = new SemRelation();
            semRel.setId(IdUtil.nextId());
            semRel.setCode(relCode);
            semRel.setLeftModelId(leftModel.getId());
            semRel.setRightModelId(rightModel.getId());
            semRel.setJoinType("LEFT");
            // 始终默认 DISABLED，待人工确认 cardinality 与 joinKeysJson 后再启用
            semRel.setStatus("DISABLED");
            semRel.setSourceType("ONTOLOGY_SYNC");
            semRel.setOntologyLinkCode(linkCode);
            semRel.setCardinality(null);
            semRel.setJoinKeysJson(inferJoinKeysJson(leftModel, rightModel));
            semRel.setCreateBy(op);
            semRel.setUpdateBy(op);
            semRel.setDeleted(0);
            relationMapper.insert(semRel);
            imported.add(semRel);
        }

        log.info("[OntologySync] OntRelation 导入 sem_relation 完成: fetched={}, imported={}, skipped={}",
                ontRelations.size(), imported.size(), skipped);
        return new ImportResult(ontRelations.size(), imported.size(), skipped, imported);
    }

    private String inferJoinKeysJson(SemModel leftModel, SemModel rightModel) {
        try {
            List<DwDatasetJoin> joins = datasetJoinMapper.selectByDatasetId(leftModel.getDatasetId());
            if (joins != null) {
                for (DwDatasetJoin j : joins) {
                    if (rightModel.getDatasetId().equals(j.getJoinDatasetId())
                            || rightModel.getDatasetId().equals(j.getRightTableId())) {
                        String cond = j.getJoinCondition();
                        if (cond != null && cond.contains("=")) {
                            String[] parts = cond.split("=");
                            if (parts.length == 2) {
                                return objectMapper.writeValueAsString(List.of(Map.of(
                                        "leftCol", cleanCol(parts[0]),
                                        "rightCol", cleanCol(parts[1]))));
                            }
                        }
                    }
                }
            }
            if (leftModel.getPrimaryKeyCol() != null && rightModel.getPrimaryKeyCol() != null) {
                return objectMapper.writeValueAsString(List.of(Map.of(
                        "leftCol", leftModel.getPrimaryKeyCol(),
                        "rightCol", rightModel.getPrimaryKeyCol())));
            }
        } catch (Exception ex) {
            log.debug("[OntologySync] 推断关联键失败: err={}", ex.getMessage());
        }
        return null;
    }

    private static String cleanCol(String expr) {
        String s = expr.trim();
        int dot = s.lastIndexOf('.');
        return dot >= 0 ? s.substring(dot + 1).replace("`", "").trim() : s.replace("`", "").trim();
    }

    private Map<Long, String> parseClassIdToCode(String catalogJson) {
        Map<Long, String> map = new HashMap<>();
        if (catalogJson == null || catalogJson.isBlank()) {
            return map;
        }
        try {
            JsonNode root = objectMapper.readTree(catalogJson);
            JsonNode data = root.has("data") ? root.get("data") : root;
            JsonNode classes = data.has("classes") ? data.get("classes") : data;
            if (classes != null && classes.isArray()) {
                for (JsonNode c : classes) {
                    long id = c.path("id").asLong(0L);
                    String code = c.path("code").asText("");
                    if (id > 0 && !code.isBlank()) {
                        map.put(id, code);
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("[OntologySync] 解析 classes/catalog 失败: err={}", ex.getMessage());
        }
        return map;
    }

    private List<JsonNode> parseRelations(String relationsJson) {
        List<JsonNode> list = new ArrayList<>();
        if (relationsJson == null || relationsJson.isBlank()) {
            return list;
        }
        try {
            JsonNode root = objectMapper.readTree(relationsJson);
            JsonNode data = root.has("data") ? root.get("data") : root;
            if (data != null && data.isArray()) {
                data.forEach(list::add);
            }
        } catch (Exception ex) {
            log.warn("[OntologySync] 解析 relations/list 失败: err={}", ex.getMessage());
        }
        return list;
    }
}
