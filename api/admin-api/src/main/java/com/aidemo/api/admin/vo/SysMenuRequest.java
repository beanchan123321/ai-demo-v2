package com.aidemo.api.admin.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 菜单请求VO
 */
@Data
@Schema(description = "菜单请求参数")
public class SysMenuRequest {

    /** 主键：更新时由请求体传递（原 PUT /{id} 路径参数），新增时为空 */
    @Schema(description = "菜单ID（更新时必填）")
    private Long id;

    @Schema(description = "父菜单ID")
    private Long parentId;

    @Schema(description = "菜单名称")
    @NotBlank(message = "菜单名称不能为空")
    @Size(max = 50, message = "菜单名称长度不能超过50个字符")
    private String menuName;

    @Schema(description = "菜单类型(0=菜单,1=按钮)")
    @Min(value = 0, message = "菜单类型值不能小于0")
    @Max(value = 1, message = "菜单类型值不能大于1")
    private Integer menuType;

    @Schema(description = "路由路径")
    @Size(max = 255, message = "路由路径长度不能超过255个字符")
    private String path;

    @Schema(description = "组件路径")
    @Size(max = 255, message = "组件路径长度不能超过255个字符")
    private String component;

    @Schema(description = "图标")
    @Size(max = 100, message = "图标名称长度不能超过100个字符")
    private String icon;

    @Schema(description = "排序号")
    private Integer sortOrder;

    @Schema(description = "状态(0=禁用,1=正常)")
    @Min(value = 0, message = "状态值不能小于0")
    @Max(value = 1, message = "状态值不能大于1")
    private Integer status;

    @Schema(description = "可见性(0=隐藏,1=显示)")
    @Min(value = 0, message = "可见性值不能小于0")
    @Max(value = 1, message = "可见性值不能大于1")
    private Integer visible;
}
