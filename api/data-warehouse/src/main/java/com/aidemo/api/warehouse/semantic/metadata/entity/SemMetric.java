package com.aidemo.api.warehouse.semantic.metadata.entity;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 语义层-指标定义，对应表 {@code sem_metric}。
 */
@Data
public class SemMetric implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 雪花主键ID */
    private Long id;
    /** 指标唯一编码 */
    private String code;
    /** 指标中文名称 */
    private String name;
    /** 指标类型：ATOMIC/DERIVED/RATIO */
    private String metricType;
    /** ATOMIC/DERIVED 必填；跨模型 RATIO 可为空 */
    private Long modelId;
    /** 聚合类型：SUM/COUNT/COUNT_DISTINCT/AVG/MAX/MIN/CUSTOM */
    private String aggType;
    /** 聚合列名或指标公式 */
    private String aggExpr;
    /** 派生指标固化业务过滤条件 */
    private String filterExpr;
    /** 依赖的底层指标编码列表 JSON Array */
    private String refMetricCodesJson;
    /** 允许下钻/分组的维度编码白名单 JSON Array */
    private String allowedDimCodesJson;
    /** 默认绑定的时间维度编码 */
    private String timeDimCode;
    /** 展示单位 */
    private String unit;
    /** 小数保留位数 */
    private Integer precisionScale;
    /** 面向业务展示的口径说明 */
    private String formulaDesc;
    /** 下钻明细默认展示的底层 Dataset 列清单 JSON Array */
    private String drilldownColumnsJson;
    /** 同义词列表 JSON Array */
    private String synonymsJson;
    /** 审批状态：DRAFT/PENDING_APPROVAL/PUBLISHED/REJECTED/OFFLINE */
    private String approvalStatus;
    /** 版本号 */
    private Integer version;
    /** 审批人 */
    private String approvedBy;
    /** 审批时间 */
    private LocalDateTime approvedAt;
    /** 创建人 */
    private String createBy;
    /** 更新人 */
    private String updateBy;
    /** 创建时间 */
    private LocalDateTime createTime;
    /** 更新时间 */
    private LocalDateTime updateTime;
    /** 逻辑删除标记: 0=正常, 1=已删除 */
    private Integer deleted;
}
