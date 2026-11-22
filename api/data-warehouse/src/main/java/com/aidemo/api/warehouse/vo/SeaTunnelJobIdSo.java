package com.aidemo.api.warehouse.vo;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * SeaTunnel 作业标识请求体：原路径参数 jobId 改为请求体传递。
 */
@Data
public class SeaTunnelJobIdSo {

    @NotBlank(message = "作业ID不能为空")
    private String jobId;
}
