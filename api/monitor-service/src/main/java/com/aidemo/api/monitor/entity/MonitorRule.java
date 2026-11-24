package com.aidemo.api.monitor.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;
import java.time.LocalDateTime;

/**
 * 监控规则实体类
 * <p>定义智能监控告警规则，支持从数据集采集指标数据，并根据预设阈值触发告警通知。</p>
 */
@Data
public class MonitorRule {
    
    /** 主键 ID；以字符串返回，避免雪花 ID 在浏览器端精度丢失 */
    @JsonSerialize(using = ToStringSerializer.class)
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long id;
    
    /** 规则名称 */
    private String name;

    /**
     * 系统预置规则编码（如 DLQ_DEAD_LETTER）：系统级告警（MQ 上报）按此编码路由到规则，
     * 用户自建规则恒为 NULL。有值即系统预置规则：不允许删除、不允许改类型。
     */
    //@AI-GEN:2026-10-27 [NEW] by [GLM] CHB
    private String ruleCode;

    /** 是否系统预置规则：0=用户自建，1=系统预置（禁删，可配置修改） */
    //@AI-GEN:2026-10-27 [NEW] by [GLM] CHB
    private Integer systemPreset;

    /** 任务描述/规则描述（需求 5.9 告警配置-基础信息必填项） */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（列远程已存在，实体此前未映射）
    private String description;

    /** 关联的数据集数据源 ID (对应 data-warehouse 的 dw_datasource 表) */
    private Long datasourceId;

    /**
     * 关联的数据集 ID（对应 data-warehouse 的 dw_dataset_table.id）
     * <p>指标采集按此 ID 取数：由 data-warehouse 按数据集自身类型（db/sql/api/excel）执行，
     * 而不是把数据集名称当作物理表名</p>
     */
    //@AI-GEN:2026-10-22 [NEW] by [GLM] CHB
    @JsonSerialize(using = ToStringSerializer.class)
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long datasetId;

    /**
     * 规则执行用户 ID：数据集 SQL 的系统参数（如 CURRENT_USER_DEPT）依赖用户上下文，
     * 定时任务无登录会话，因此以创建人身份执行
     */
    //@AI-GEN:2026-10-22 [NEW] by [GLM] CHB
    @JsonSerialize(using = ToStringSerializer.class)
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long execUserId;

    /** 数据表名（数据集名称，仅用于展示与历史兼容；实际取数以 datasetId 为准） */
    private String datasetTableName;

    /**
     * 指标字段配置 JSON
     * 格式：[{"field":"count(*)","operator":">","threshold":100,"metricName":"订单总量"}]
     */
    private String metricFields;

    /** 告警类型：DATASET=自定义数据集指标，SYSTEM=系统预置告警（需求 5.9 三大类） */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private String alertType;

    /** 告警方式 JSON 数组：SITE_POPUP=站内弹窗，SITE_GLOBAL=全局提示，EMAIL=邮箱（需求 5.9 基础信息必填项） */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private String alertMethods;

    /** 站内展示位置：TOP/TOP_RIGHT/BOTTOM_RIGHT/CENTER（需求 5.9 告警位置） */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private String alertPosition;

    /** 告警等级：LOW=一般，MEDIUM=重要，HIGH=紧急 */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private String alertLevel;
    
    /** Cron 表达式，定义定时执行周期 */
    private String cronExpression;
    
    /** 是否启用：0=禁用，1=启用 */
    private Integer enabled;
    
    /** 运行状态：0=空闲，1=执行中 */
    private Integer status;
    
    /** 上次执行时间 */
    private LocalDateTime lastRunTime;
    
    /** 下次预计执行时间 */
    private LocalDateTime nextRunTime;
    
    /** 规则绑定的通知渠道 ID 列表 JSON，例如 [1,2] */
    private String channelIds;

    /** 通知总次数上限，0 表示不限制 */
    private Integer notificationLimit;

    /** 已通知次数 */
    private Integer notificationCount;

    /** 错误次数 */
    private Integer errorCount;
    
    /** 创建人 */
    private String createBy;
    
    /** 更新人 */
    private String updateBy;
    
    /** 创建时间 */
    private LocalDateTime createTime;
    
    /** 更新时间 */
    private LocalDateTime updateTime;
    
    /** 逻辑删除标记：0=未删除，1=已删除 */
    private Integer deleted;
}
