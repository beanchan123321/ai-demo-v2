package com.aidemo.api.admin.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 角色权限分配请求
 */
@Data
@Schema(description = "角色权限分配请求")
public class SysRolePermissionAssignRequest {

    /** 主键：原 PUT /{id}/permissions 路径参数改为请求体传递 */
    @Schema(description = "角色ID", example = "1")
    @NotNull(message = "角色ID不能为空")
    private Long roleId;

    @Schema(description = "权限ID列表")
    @NotNull(message = "权限ID列表不能为空")
    private List<Long> permissionIds;
}
