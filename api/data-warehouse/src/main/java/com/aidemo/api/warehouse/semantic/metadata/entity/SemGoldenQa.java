package com.aidemo.api.warehouse.semantic.metadata.entity;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 语义层-标准问答对与回归评测集，对应表 {@code sem_golden_qa}。
 */
@Data
public class SemGoldenQa implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 雪花主键ID */
    private Long id;
    /** 标准业务问法 */
    private String question;
    /** 标准化改写后的问题 */
    private String normalizedQuestion;
    /** 路由类型：SEMANTIC/DATASET/DRILLDOWN */
    private String routeType;
    /** 预期 MQL JSON */
    private String expectedMqlJson;
    /** 预期参考 SQL */
    private String expectedSql;
    /** 涉及的语义模型编码列表 JSON */
    private String targetModelCodesJson;
    /** 涉及的 Dataset ID */
    private Long targetDatasetId;
    /** 标签 JSON */
    private String tagsJson;
    /** 人工校验人 */
    private String verifiedBy;
    /** 校验时间 */
    private LocalDateTime verifiedAt;
    /** Few-shot 命中次数 */
    private Long hitCount;
    /** 是否纳入回归评测集: 0=否, 1=是 */
    private Integer isRegressionCase;
    /** 状态：ACTIVE/DISABLED */
    private String status;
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
