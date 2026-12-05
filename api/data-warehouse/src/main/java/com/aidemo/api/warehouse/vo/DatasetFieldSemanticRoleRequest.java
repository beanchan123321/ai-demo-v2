package com.aidemo.api.warehouse.vo;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 数据集字段语义角色的批量声明请求（租户侧管理页使用）。
 *
 * <p>{@code semanticRole} 留空表示<b>清除声明</b>，字段回落到推断值；
 * 非空时必须是 {@link com.aidemo.api.warehouse.enums.SemanticRole} 的合法取值。
 */
@Data
public class DatasetFieldSemanticRoleRequest {

    @NotNull(message = "数据集ID不能为空")
    private Long tableId;

    @Valid
    @NotEmpty(message = "语义角色列表不能为空")
    private List<RoleItem> roles;

    /** 单条声明：物理列名（或字段显示名）+ 角色编码。 */
    @Data
    public static class RoleItem {

        @NotBlank(message = "字段名不能为空")
        private String fieldName;

        /** 角色编码；null/空串表示清除声明。 */
        private String semanticRole;
    }
}
