package com.aidemo.api.warehouse.controller;

import com.aidemo.api.warehouse.enums.SemanticRole;
import com.aidemo.api.warehouse.service.DataIntelligenceService;
import com.aidemo.api.warehouse.service.DatasetService;
import com.aidemo.api.warehouse.vo.DatasetFieldVO;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.Result;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 数据集字段语义角色的内部声明入口。
 *
 * <p>为什么需要独立入口：语义角色（人员列 / 路径列 / 模块列 …）是**数据事实**，
 * 既不能从字段类型推断，也不应写进 Agent 代码的列名正则。数据侧在这里声明一次，
 * 下游统一读 {@code dataset-catalog} 返回的 {@code semanticRole}。
 *
 * <p>写入语义：
 * <ul>
 *   <li>只更新 {@code semantic_role}，不覆盖展示名/枚举/描述；</li>
 *   <li>字段元数据行不存在时新建一行；</li>
 *   <li>先全量校验（字段归属 + 角色取值）再落库，避免部分写入。</li>
 * </ul>
 */
@Slf4j
@RestController
@RequestMapping("/internal/dataset-field-meta")
@RequiredArgsConstructor
public class InternalDatasetFieldMetaController {

    private static final String ROLE_SOURCE_DECLARED = "DECLARED";

    private final DatasetService datasetService;
    private final DataIntelligenceService dataIntelligenceService;

    /**
     * 声明字段语义角色。
     *
     * <p>入参：{@code {"datasetId":"123","roles":[{"fieldName":"access_uri","semanticRole":"URI"}]}}，
     * 也接受 {@code datasetOrTable=ds:<id>}。
     */
    @PostMapping("/semantic-roles")
    public Result<Map<String, Object>> declareSemanticRoles(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> req = body == null ? Map.of() : body;
        Long datasetId = InternalOntologyController.optionalDatasetId(
                req.get("datasetOrTable"), req.get("datasetId"));
        if (datasetId == null) {
            throw new BusinessException(400, "datasetId 不能为空");
        }
        List<Map<String, Object>> items = parseItems(req.get("roles"));
        Map<String, String> canonicalNames = canonicalFieldNames(datasetId);

        List<Map<String, Object>> planned = new ArrayList<>();
        for (Map<String, Object> item : items) {
            String fieldName = text(item.get("fieldName"));
            String actualName = fieldName == null ? null : canonicalNames.get(fieldName.toLowerCase(Locale.ROOT));
            if (actualName == null) {
                throw new BusinessException(400, "字段不属于该数据集: " + fieldName);
            }
            SemanticRole role = SemanticRole.requireValid(text(item.get("semanticRole")));
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("fieldName", actualName);
            row.put("semanticRole", role.name());
            row.put("roleSource", ROLE_SOURCE_DECLARED);
            planned.add(row);
        }

        // 全部校验通过后才落库，保证「有一条非法就不写任何行」
        for (Map<String, Object> row : planned) {
            dataIntelligenceService.declareFieldSemanticRole(datasetId,
                    String.valueOf(row.get("fieldName")), String.valueOf(row.get("semanticRole")));
        }
        log.info("[declareSemanticRoles] 语义角色声明完成, datasetId={}, count={}", datasetId, planned.size());

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("datasetId", String.valueOf(datasetId));
        out.put("updated", planned.size());
        out.put("roles", planned);
        return Result.success(out);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> parseItems(Object raw) {
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            throw new BusinessException(400, "roles 不能为空");
        }
        List<Map<String, Object>> items = new ArrayList<>();
        for (Object entry : list) {
            if (!(entry instanceof Map<?, ?> map)) {
                throw new BusinessException(400, "roles 的元素必须是对象");
            }
            items.add((Map<String, Object>) map);
        }
        return items;
    }

    /** 字段名索引：物理列名与中文名都映射到物理列名，便于调用方用任一种标识声明。 */
    private Map<String, String> canonicalFieldNames(Long datasetId) {
        List<DatasetFieldVO> fields = datasetService.getFields(datasetId);
        if (fields == null || fields.isEmpty()) {
            throw new BusinessException(404, "数据集不存在或没有字段: " + datasetId);
        }
        Map<String, String> names = new LinkedHashMap<>();
        for (DatasetFieldVO field : fields) {
            String origin = text(field.getOriginName());
            if (origin == null) {
                continue;
            }
            names.put(origin.toLowerCase(Locale.ROOT), origin);
            String alias = text(field.getName());
            if (alias != null) {
                names.putIfAbsent(alias.toLowerCase(Locale.ROOT), origin);
            }
        }
        return names;
    }

    private static String text(Object raw) {
        if (raw == null) {
            return null;
        }
        String value = String.valueOf(raw).trim();
        return value.isEmpty() ? null : value;
    }
}
