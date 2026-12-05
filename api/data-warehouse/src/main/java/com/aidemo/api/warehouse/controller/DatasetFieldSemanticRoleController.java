package com.aidemo.api.warehouse.controller;

import com.aidemo.api.warehouse.service.DataIntelligenceService;
import com.aidemo.api.warehouse.service.DatasetService;
import com.aidemo.api.warehouse.vo.DatasetFieldSemanticRoleRequest;
import com.aidemo.api.warehouse.vo.DatasetFieldVO;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 数据集管理页的字段语义角色声明入口（租户侧，带数据集写权限校验）。
 *
 * <p>与内部接口 {@code /internal/dataset-field-meta/semantic-roles} 的区别：
 * 这里是业务方自助维护，按数据集做所有权校验，并支持<b>清除声明</b>（回落到推断值）。
 */
@Slf4j
@Tag(name = "数据集字段语义角色", description = "字段语义角色声明与清除")
@RestController
@RequestMapping("/api/warehouse/dataset/fields")
@RequiredArgsConstructor
public class DatasetFieldSemanticRoleController {

    private final DatasetService datasetService;
    private final DataIntelligenceService dataIntelligenceService;

    /**
     * 批量声明或清除字段语义角色。
     *
     * <p>入参：{@code {"tableId":"1","roles":[{"fieldName":"access_uri","semanticRole":"URI"}]}}；
     * {@code semanticRole} 为空表示清除该字段的声明。
     */
    @Operation(summary = "批量声明或清除字段语义角色")
    @OperationLog(module = "数据集字段", operation = "声明语义角色", description = "批量声明或清除字段语义角色")
    @PostMapping("/semanticRoles")
    public Result<Map<String, Object>> declareSemanticRoles(
            @Valid @RequestBody DatasetFieldSemanticRoleRequest request,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        String operator = operatorName != null && !operatorName.isBlank() ? operatorName : username;
        datasetService.assureWriteAccess(request.getTableId(), operator);

        Map<String, String> canonicalNames = canonicalFieldNames(request.getTableId());
        Map<String, String> planned = new LinkedHashMap<>();
        for (DatasetFieldSemanticRoleRequest.RoleItem item : request.getRoles()) {
            String key = item.getFieldName().trim().toLowerCase(Locale.ROOT);
            String actualName = canonicalNames.get(key);
            if (actualName == null) {
                throw new BusinessException(400, "字段不属于该数据集: " + item.getFieldName());
            }
            // 空角色即「清除声明」，在边界处就归一为 null，避免把空白串传给下游
            String rawRole = item.getSemanticRole();
            planned.put(actualName, rawRole == null || rawRole.isBlank() ? null : rawRole.trim());
        }

        int updated = dataIntelligenceService.applyFieldSemanticRoles(request.getTableId(), planned);
        log.info("[declareSemanticRoles] 语义角色声明完成, datasetId={}, requested={}, updated={}",
                request.getTableId(), planned.size(), updated);

        List<Map<String, Object>> rows = new ArrayList<>();
        planned.forEach((fieldName, role) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("fieldName", fieldName);
            row.put("semanticRole", role == null || role.isBlank() ? null : role.trim().toUpperCase(Locale.ROOT));
            rows.add(row);
        });
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("tableId", String.valueOf(request.getTableId()));
        out.put("updated", updated);
        out.put("roles", rows);
        return Result.success(out);
    }

    /** 字段名索引：物理列名与显示名都映射到物理列名，便于页面用任一种标识提交。 */
    private Map<String, String> canonicalFieldNames(Long tableId) {
        List<DatasetFieldVO> fields = datasetService.getFields(tableId);
        if (fields == null || fields.isEmpty()) {
            throw new BusinessException(404, "数据集不存在或没有字段: " + tableId);
        }
        Map<String, String> names = new LinkedHashMap<>();
        for (DatasetFieldVO field : fields) {
            String origin = field.getOriginName() == null ? null : field.getOriginName().trim();
            if (origin == null || origin.isEmpty()) {
                continue;
            }
            names.put(origin.toLowerCase(Locale.ROOT), origin);
            String alias = field.getName() == null ? null : field.getName().trim();
            if (alias != null && !alias.isEmpty()) {
                names.putIfAbsent(alias.toLowerCase(Locale.ROOT), origin);
            }
        }
        return names;
    }
}
