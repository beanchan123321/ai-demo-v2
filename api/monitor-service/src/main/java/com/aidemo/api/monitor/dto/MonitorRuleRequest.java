//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S2160：补显式 equals/hashCode（Lombok 生成实现分析器不可见）
package com.aidemo.api.monitor.dto;

import com.aidemo.common.result.BasePageQuery;

import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 监控规则请求对象
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class MonitorRuleRequest extends BasePageQuery {

    /** 序列化版本号（父类 BasePageQuery 实现 Serializable） */
    @Serial
    private static final long serialVersionUID = 1L;
    
    /** 规则 ID (更新时使用) */
    private Long id;

    /** 规则名称 */
    @NotBlank(message = "规则名称不能为空")
    private String name;

    /** 任务描述/规则描述（需求 5.9 基础信息必填项） */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    @NotBlank(message = "任务描述不能为空")
    private String description;

    /** 关联的数据集数据源 ID（SYSTEM 类规则不需要，校验在 Service 层按类型执行） */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（放宽为条件校验以支持系统类告警）
    private Long datasourceId;

    /** 关联的数据集 ID（data-warehouse 的 dw_dataset_table.id） */
    //@AI-GEN:2026-10-22 [NEW] by [GLM] CHB
    private Long datasetId;

    /** 规则执行用户 ID：数据集 SQL 系统参数依赖用户上下文，定时任务以该用户身份取数 */
    //@AI-GEN:2026-10-22 [NEW] by [GLM] CHB
    private Long execUserId;

    /** 数据集名称（仅展示与历史兼容） */
    private String datasetTableName;

    /** 指标字段配置 JSON */
    private String metricFields;

    /** 告警类型：DATASET=自定义数据集指标，SYSTEM=系统预置（需求 5.9） */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private String alertType;

    /** 告警方式 JSON 数组：SITE_POPUP/SITE_GLOBAL/EMAIL（需求 5.9 基础信息必填项） */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    @NotBlank(message = "告警方式不能为空")
    private String alertMethods;

    /** 站内展示位置：TOP/TOP_RIGHT/BOTTOM_RIGHT/CENTER（需求 5.9 告警位置） */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private String alertPosition;

    /** 告警等级：LOW=一般，MEDIUM=重要，HIGH=紧急 */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    @NotBlank(message = "告警等级不能为空")
    private String alertLevel;

    /** 通知渠道 ID 列表 JSON */
    private String channelIds;

    /** 搜索关键词（匹配名称或描述，需求 5.9 告警列表-搜索） */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private String keyword;

    /** 通知总次数上限，0 表示不限制 */
    private Integer notificationLimit;

    /** 已通知次数（仅用于重置） */
    private Integer notificationCount;
    
    /** Cron 表达式（数据集类规则必填，由服务层校验；系统预置规则为事件驱动无需 Cron） */
    //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB（去掉 @NotBlank：DLQ 等系统预置规则按 rule_code 事件驱动，
    // 无 Cron；必填校验移到 MonitorRuleServiceImpl.validateByAlertType 按 alertType 区分）
    private String cronExpression;
    
    /** 是否启用：0=禁用，1=启用 */
    private Integer enabled;
    
    /** 同步状态：syncing/success/failed */
    private String status;

    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S2160：显式 equals/hashCode（语义与 Lombok @EqualsAndHashCode(callSuper=true) 一致；显式定义后 Lombok 跳过生成，行为不变）
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof MonitorRuleRequest other)) {
            return false;
        }
        return super.equals(o)
                && Objects.equals(id, other.id)
                && Objects.equals(name, other.name)
                && Objects.equals(description, other.description)
                && Objects.equals(datasourceId, other.datasourceId)
                && Objects.equals(datasetId, other.datasetId)
                && Objects.equals(execUserId, other.execUserId)
                && Objects.equals(datasetTableName, other.datasetTableName)
                && Objects.equals(metricFields, other.metricFields)
                && Objects.equals(alertType, other.alertType)
                && Objects.equals(alertMethods, other.alertMethods)
                && Objects.equals(alertPosition, other.alertPosition)
                && Objects.equals(alertLevel, other.alertLevel)
                && Objects.equals(channelIds, other.channelIds)
                && Objects.equals(keyword, other.keyword)
                && Objects.equals(notificationLimit, other.notificationLimit)
                && Objects.equals(notificationCount, other.notificationCount)
                && Objects.equals(cronExpression, other.cronExpression)
                && Objects.equals(enabled, other.enabled)
                && Objects.equals(status, other.status);
    }

    @Override
    public int hashCode() {
        int result = super.hashCode();
        result = 59 * result + Objects.hashCode(id);
        result = 59 * result + Objects.hashCode(name);
        result = 59 * result + Objects.hashCode(description);
        result = 59 * result + Objects.hashCode(datasourceId);
        result = 59 * result + Objects.hashCode(datasetId);
        result = 59 * result + Objects.hashCode(execUserId);
        result = 59 * result + Objects.hashCode(datasetTableName);
        result = 59 * result + Objects.hashCode(metricFields);
        result = 59 * result + Objects.hashCode(alertType);
        result = 59 * result + Objects.hashCode(alertMethods);
        result = 59 * result + Objects.hashCode(alertPosition);
        result = 59 * result + Objects.hashCode(alertLevel);
        result = 59 * result + Objects.hashCode(channelIds);
        result = 59 * result + Objects.hashCode(keyword);
        result = 59 * result + Objects.hashCode(notificationLimit);
        result = 59 * result + Objects.hashCode(notificationCount);
        result = 59 * result + Objects.hashCode(cronExpression);
        result = 59 * result + Objects.hashCode(enabled);
        result = 59 * result + Objects.hashCode(status);
        return result;
    }
}
