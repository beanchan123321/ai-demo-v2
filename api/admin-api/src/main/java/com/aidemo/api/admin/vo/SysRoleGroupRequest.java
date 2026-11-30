package com.aidemo.api.admin.vo;

import com.aidemo.common.result.BasePageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

/**
 * 角色组请求VO
 * 用于：新增/编辑/分页查询（查询时 groupName 作为关键字、deptId 作为单位筛选）
 */
@Data
@EqualsAndHashCode(callSuper = true)
@SuppressWarnings("java:S2160") // Lombok @EqualsAndHashCode(callSuper=true) 已生成 equals/hashCode（含父类字段），Sonar 未识别生成方法
@Schema(description = "角色组请求参数")
public class SysRoleGroupRequest extends BasePageQuery {
    private static final long serialVersionUID = 1L;

    /** 主键：更新时由请求体传递（原 PUT /{id} 路径参数），新增/查询时为空 */
    @Schema(description = "角色组ID（更新时必填）")
    private Long id;

    @Schema(description = "关键字（名称/编码模糊匹配，仅查询时使用）")
    private String keyword;

    @Schema(description = "角色组名称")
    @NotBlank(message = "角色组名称不能为空", groups = SysRoleGroupRequest.SaveCheck.class)
    @Size(max = 50, message = "角色组名称长度不能超过50个字符")
    private String groupName;

    @Schema(description = "角色组编码")
    @Size(max = 50, message = "角色组编码长度不能超过50个字符")
    private String groupCode;

    @Schema(description = "描述")
    @Size(max = 500, message = "描述长度不能超过500个字符")
    private String description;

    @Schema(description = "所属单位ID（查询时作为筛选条件；新增/编辑时为角色组所属单位，空=通用）")
    private Long deptId;

    @Schema(description = "排序号")
    private Integer sortOrder;

    @Schema(description = "状态(0=禁用,1=正常)")
    @Min(value = 0, message = "状态值不能小于0")
    @Max(value = 1, message = "状态值不能大于1")
    private Integer status;

    @Schema(description = "组内角色ID列表（新增/编辑时使用）")
    private List<Long> roleIds;

    /**
     * 新增校验分组（名称必填）
     */
    public interface SaveCheck {
    }
}
