//@AI-GEN:2026-10-23 [MOD] by [GLM] CHB - 补充实体类缺失注释
package com.aidemo.api.warehouse.entity;

import lombok.Data;
import java.time.LocalDateTime;

/**
 * Dataset JOIN 配置实体 - 暂时存根，防止编译错误
 */
@Data
public class DwDatasetJoin {
    /** 主键ID */
    private Long id;
    private Long datasetId;      // for getDatasetId()
    private Long joinDatasetId;  // for getJoinDatasetId()
    /** 左表ID */
    private Long leftTableId;
    /** 右表ID */
    private Long rightTableId;
    /** 关联类型（INNER/LEFT/RIGHT） */
    private String joinType;
    /** 关联条件 */
    private String joinCondition;
    /** 排序序号 */
    private Integer sortOrder;
    /** 是否启用 */
    private Integer enabled;
    /** 创建时间 */
    private LocalDateTime createTime;
}
