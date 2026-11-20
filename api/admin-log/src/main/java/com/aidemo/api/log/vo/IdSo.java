//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB URL去ID
package com.aidemo.api.log.vo;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 主键请求体：GET /api/log/operation/{id}、/exception/{id}、/access/{id} 三个路径变量端点
 * 翻转为 POST /detail + JSON body（URL 去 ID 契约，路径变量一并消除）。
 */
@Data
public class IdSo {

    @NotNull(message = "ID不能为空")
    private Long id;
}
