package com.aidemo.api.admin.vo;

import com.aidemo.common.result.BasePageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 角色请求VO
 * 用于：新增/更新/分页查询
 */
@Data
@EqualsAndHashCode(callSuper = true)
@SuppressWarnings("java:S2160") // Lombok @EqualsAndHashCode(callSuper=true) 已生成 equals/hashCode（含父类字段），Sonar 未识别生成方法
@Schema(description = "角色请求参数")
public class SysRoleRequest extends BasePageQuery {
    private static final long serialVersionUID = 1L;

    /** 主键：更新时由请求体传递（原 PUT /{id} 路径参数），新增/查询时为空 */
    @Schema(description = "角色ID（更新时必填）")
    private Long id;

    @Schema(description = "角色名称")
    @NotBlank(message = "角色名称不能为空")
    @Size(max = 50, message = "角色名称长度不能超过50个字符")
    private String roleName;

    @Schema(description = "角色编码")
    @NotBlank(message = "角色编码不能为空")
    @Size(max = 50, message = "角色编码长度不能超过50个字符")
    private String roleCode;

    @Schema(description = "角色描述")
    @Size(max = 500, message = "角色描述长度不能超过500个字符")
    private String description;

    @Schema(description = "所属单位ID（查询时作为筛选条件；新增/编辑时为角色所属单位，空=通用）")
    private Long deptId;

    @Schema(description = "排序号")
    private Integer sortOrder;

    @Schema(description = "状态(0=禁用,1=正常)")
    @Min(value = 0, message = "状态值不能小于0")
    @Max(value = 1, message = "状态值不能大于1")
    private Integer status;

    /** 非内置角色修改 roleCode 属提权面（roleCode 是互斥矩阵/网关 api_path 授权的关联键），
     * 操作人已启用 TOTP 时必须携带有效动态码（可选字段） // */
    @Schema(description = "TOTP 动态码（操作人已绑定双因素且本次修改角色编码时必填）")
    private String totpCode;
}
