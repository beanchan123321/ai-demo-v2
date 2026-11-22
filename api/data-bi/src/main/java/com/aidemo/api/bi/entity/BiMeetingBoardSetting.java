//@AI-GEN:2026-10-23 [MOD] by [GLM] CHB - 补充实体类缺失注释
package com.aidemo.api.bi.entity;

import lombok.Data;
import java.time.LocalDateTime;

/**
 * 会议数据看板配置实体
 * 管理会议月度/日度看板的数据集绑定、展示模式与字段配置
 */
@Data
public class BiMeetingBoardSetting {
    /** 主键ID */
    private Long id;
    /** 配置键 */
    private String settingKey;
    /** 月度数据集ID */
    private Long monthDatasetId;
    /** 日度数据集ID */
    private Long dayDatasetId;
    /** 展示模式 */
    private String displayMode;
    /** 分辨率宽度（像素） */
    private Integer resolutionWidth;
    /** 分辨率高度（像素） */
    private Integer resolutionHeight;
    /** 月度字段配置（JSON） */
    private String monthFieldsJson;
    /** 日度字段配置（JSON） */
    private String dayFieldsJson;
    /** 基础版月度字段配置（JSON） */
    private String basicMonthFieldsJson;
    /** 基础版日度字段配置（JSON） */
    private String basicDayFieldsJson;
    /** 大屏版月度字段配置（JSON） */
    private String largeMonthFieldsJson;
    /** 大屏版日度字段配置（JSON） */
    private String largeDayFieldsJson;
    /** 是否自适应高度 */
    private Boolean autoHeight;
    /** 创建时间 */
    private LocalDateTime createTime;
    /** 更新时间 */
    private LocalDateTime updateTime;
}
