//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB URL去ID
package com.aidemo.api.bi.vo;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 大屏 ID 请求体（panelId 语义）：chart/list、filter/list、panel/link(GET 读)、panel/share(GET 读)
 * 四个 GET 端点翻转为 POST + JSON body 共用（契约第 3 条：同形 DTO 复用）。
 */
@Data
public class PanelIdSo {

    @NotNull(message = "看板ID不能为空")
    private Long panelId;
}
