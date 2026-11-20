package com.aidemo.api.admin.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 角色用户分配请求。
 *
 * <p>原 PUT /api/admin/role/{id}/users 的路径参数 roleId 改为请求体传递。
 *
 * @author wzj
 * @date 2026-11-06
 */
@Data
@Schema(description = "角色用户分配请求")
public class SysRoleUserAssignRequest {

    @Schema(description = "角色ID", example = "1")
    @NotNull(message = "角色ID不能为空")
    private Long roleId;

    @Schema(description = "用户ID列表")
    private List<Long> userIds;
}
