package com.aidemo.api.monitor.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 启用/停用切换请求体（主键由路径变量改为请求体，enabled 由查询参数改为请求体）。
 */
@Data
public class ToggleRequest {

    @NotNull(message = "ID不能为空")
    private Long id;

    @NotNull(message = "启用状态不能为空")
    private Boolean enabled;
}