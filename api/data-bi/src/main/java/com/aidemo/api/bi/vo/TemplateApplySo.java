package com.aidemo.api.bi.vo;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 应用模板到大屏的请求体：原路径参数 templateId 与 query 参数 panelId 合并为请求体。
 */
@Data
public class TemplateApplySo {

    @NotNull(message = "模板ID不能为空")
    private Long templateId;

    @NotNull(message = "驾驶舱ID不能为空")
    private Long panelId;
}
