package com.aidemo.api.admin.vo;

import com.aidemo.common.result.BasePageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 用户分页查询VO
 */
@Data
@EqualsAndHashCode(callSuper = true)
@SuppressWarnings("java:S2160") // Lombok @EqualsAndHashCode(callSuper=true) 已生成 equals/hashCode（含父类字段），Sonar 未识别生成方法
@Schema(description = "用户分页查询参数")
public class SysUserPageQuery extends BasePageQuery {
    private static final long serialVersionUID = 1L;

    @Schema(description = "用户名(模糊查询)", example = "admin")
    private String username;

    @Schema(description = "状态(0=禁用,1=正常)", example = "1")
    private Integer status;

    @Schema(description = "部门ID", example = "2")
    private Long departmentId;
}
