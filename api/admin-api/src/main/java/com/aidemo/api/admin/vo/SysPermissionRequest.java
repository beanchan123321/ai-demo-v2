package com.aidemo.api.admin.vo;

import com.aidemo.common.result.BasePageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 权限请求VO
 * 用于：新增/更新/分页查询
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "权限请求参数")
public class SysPermissionRequest extends BasePageQuery {
    private static final long serialVersionUID = 1L;

    /** 主键：更新时由请求体传递（原 PUT /{id} 路径参数），新增/查询时为空 */
    @Schema(description = "权限ID（更新时必填）")
    private Long id;

    @Schema(description = "所属菜单ID")
    private Long menuId;

    @Schema(description = "权限名称")
    @NotBlank(message = "权限名称不能为空")
    @Size(max = 50, message = "权限名称长度不能超过50个字符")
    private String permName;

    @Schema(description = "权限编码")
    @NotBlank(message = "权限编码不能为空")
    @Size(max = 100, message = "权限编码长度不能超过100个字符")
    private String permCode;

    @Schema(description = "权限类型(0=页面,1=按钮)")
    @NotNull(message = "权限类型不能为空")
    @Min(value = 0, message = "权限类型值不能小于0")
    @Max(value = 1, message = "权限类型值不能大于1")
    private Integer permType;

    @Schema(description = "API请求路径")
    private String apiPath;

    @Schema(description = "权限描述")
    @Size(max = 500, message = "权限描述长度不能超过500个字符")
    private String description;

    @Schema(description = "状态(0=禁用,1=正常)")
    @Min(value = 0, message = "状态值不能小于0")
    @Max(value = 1, message = "状态值不能大于1")
    private Integer status;
}
