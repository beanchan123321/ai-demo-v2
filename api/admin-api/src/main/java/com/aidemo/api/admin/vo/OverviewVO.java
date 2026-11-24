// 首页概览聚合响应：KPI 与已发布驾驶舱列表（字段与 shell Home.vue 对齐）
package com.aidemo.api.admin.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 首页概览数据。
 */
@Data
@Schema(description = "首页概览数据")
public class OverviewVO implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "已发布驾驶舱（最多 6 个）")
    private List<DashboardVO> dashboards = new ArrayList<>();

    @Schema(description = "核心 KPI")
    private List<KpiVO> kpis = new ArrayList<>();

    /** 驾驶舱条目 */
    @Data
    @Schema(description = "驾驶舱条目")
    public static class DashboardVO implements Serializable {

        private static final long serialVersionUID = 1L;

        @Schema(description = "驾驶舱 ID（字符串，避免 JS 精度丢失）")
        private String id;

        @Schema(description = "驾驶舱名称")
        private String name;
    }

    /** KPI 条目 */
    @Data
    @Schema(description = "KPI 条目")
    public static class KpiVO implements Serializable {

        private static final long serialVersionUID = 1L;

        @Schema(description = "KPI 标识", example = "users")
        private String key;

        @Schema(description = "展示名称", example = "平台用户")
        private String label;

        @Schema(description = "数值", example = "1286")
        private Long value;

        @Schema(description = "单位", example = "人")
        private String suffix;
    }
}
