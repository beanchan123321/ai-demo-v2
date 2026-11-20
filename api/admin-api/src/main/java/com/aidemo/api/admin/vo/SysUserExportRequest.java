//@AI-GEN:2026-10-16 [NEW] by [GLM] ZR
package com.aidemo.api.admin.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * 用户导出请求：勾选导出与按筛选条件全量导出共用。
 *
 * <p>ids 非空 = 只导出勾选用户；ids 为空 = 按 username/status/departmentId 导出当前搜索匹配的全部用户
 * （字段与列表页查询条件一一对应，不分页）。</p>
 */
@Data
@Schema(description = "用户导出请求")
public class SysUserExportRequest {

    @Schema(description = "待导出的用户 ID 列表（勾选导出；为空表示按筛选条件导出全部匹配数据）")
    private List<Long> ids;

    @Schema(description = "用户名（模糊匹配，与列表页搜索一致）")
    private String username;

    @Schema(description = "状态：1=正常，0=禁用")
    private Integer status;

    @Schema(description = "单位（部门）ID")
    private Long departmentId;
}
