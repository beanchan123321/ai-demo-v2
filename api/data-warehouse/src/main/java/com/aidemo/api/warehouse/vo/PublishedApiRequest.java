//@AI-GEN:2026-10-13 [NEW] by [GLM] ZR
package com.aidemo.api.warehouse.vo;

import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 数据集发布接口请求 VO（发布与更新共用）。
 */
@Data
public class PublishedApiRequest {
    /** 发布接口 ID：仅更新时必填（原由路径变量 /{id} 承载） */
    private Long id;

    /** 源数据集 ID（发布时必填） */
    private Long datasetId;

    /** 接口名称 */
    private String name;

    /** 描述 */
    //@AI-GEN:2026-11-04 [FIX] by [GLM] ZR 描述长度校验（列 varchar(1000)）
    @Size(max = 1000, message = "描述长度不能超过1000")
    private String description;

    /** 状态: 1=启用 0=停用（更新时可传） */
    private Integer status;
}
