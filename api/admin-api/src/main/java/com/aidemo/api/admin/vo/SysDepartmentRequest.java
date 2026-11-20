//@AI-GEN:2026-10-23 [NEW] by [GLM] CHB
package com.aidemo.api.admin.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 部门保存/更新请求 VO（Controller 不再直接接收实体，杜绝 deleted/createTime 等内部字段被外部注入）
 */
@Data
@Schema(description = "部门新增/更新请求")
public class SysDepartmentRequest {

    /** 主键：更新时由请求体传递（原 PUT /{id} 路径参数），新增时为空 */
    @Schema(description = "部门ID（更新时必填）")
    private Long id;

    @Schema(description = "部门名称")
    @NotBlank(message = "部门名称不能为空")
    //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB 50→100 对齐 DDL sys_dept.name varchar(100)（原 VO 与 DDL 不一致，60 字中文名前端放行后端必拒）
    @Size(max = 100, message = "部门名称长度不能超过100个字符")
    private String name;

    @Schema(description = "部门编码")
    @Size(max = 50, message = "部门编码长度不能超过50个字符")
    private String deptCode;

    @Schema(description = "上级部门ID（0=顶级）")
    @NotNull(message = "上级部门ID不能为空")
    @Min(value = 0, message = "上级部门ID不能小于0")
    private Long parentId;

    @Schema(description = "排序号")
    private Integer sortOrder;

    @Schema(description = "负责人")
    @Size(max = 50, message = "负责人长度不能超过50个字符")
    private String leader;

    @Schema(description = "联系电话")
    @Size(max = 20, message = "联系电话长度不能超过20个字符")
    private String phone;

    @Schema(description = "邮箱")
    @Size(max = 100, message = "邮箱长度不能超过100个字符")
    private String email;

    @Schema(description = "部门类型（集团总部/职能部门/会议管理部门/运维部门/技术支持部门/分公司）")
    @Size(max = 50, message = "部门类型长度不能超过50个字符")
    private String deptType;

    @Schema(description = "状态(0=停用,1=正常)")
    @Min(value = 0, message = "状态值不能小于0")
    @Max(value = 1, message = "状态值不能大于1")
    private Integer status;
}
