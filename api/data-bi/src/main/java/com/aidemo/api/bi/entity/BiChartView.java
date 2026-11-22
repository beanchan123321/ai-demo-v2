package com.aidemo.api.bi.entity;

import lombok.Data;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 图表视图实体 — 对应表 bi_chart_view。
 *
 * <p>存储大屏中的单个图表配置，包含轴定义、样式、过滤、交互配置等。
 * 支持多种图表类型（折线/柱状/饼图/表格等），渲染引擎默认 ECharts。
 *
 * <p>状态说明:
 * <ul>
 *   <li>render: echarts(默认) / antv(预留)</li>
 *   <li>type: bar / line / pie / table-normal / gauge / map / radar / funnel 等图表类型标识</li>
 *   <li>refreshEnable: 0=禁用自动刷新, 1=启用自动刷新</li>
 * </ul>
 *
 * @see bi_chart_view
 * @see BiPanelGroup#id 所属大屏
 */
@Data
public class BiChartView implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 ID */
    private Long id;

    /** 图表名称（内部标识，用于代码引用） */
    private String name;

    /** 图表标题（展示在大屏上的标题文本） */
    private String title;

    /** 所属大屏 ID，关联 bi_panel_group.id */
    private Long panelId;

    /** 关联数据集/表 ID，指向数据来源 */
    private Long tableId;

    /** 图表类型: bar / line / pie / table-normal / gauge / map / radar / funnel 等 */
    private String type;

    /** 渲染引擎: echarts(默认) / antv(预留) */
    private String render;

    /** X 轴配置，JSON 格式，包含字段绑定、轴标签、刻度等 */
    private String xAxis;

    /** X 轴扩展配置，JSON 格式，用于多维度场景下的附加轴定义 */
    private String xAxisExt;

    /** Y 轴配置，JSON 格式，包含度量字段绑定、轴范围、格式化等 */
    private String yAxis;

    /** Y 轴扩展配置，JSON 格式，用于双 Y 轴等多度量场景 */
    private String yAxisExt;

    /** 自定义属性，JSON 格式，存储图表特有配置（如饼图半径、仪表盘指针等） */
    private String customAttr;

    /** 自定义样式，JSON 格式，存储颜色主题、字体、边距等视觉样式 */
    private String customStyle;

    /** 自定义过滤条件，JSON 格式，定义图表级别的数据过滤规则 */
    private String customFilter;

    /** 查询结果条数限制，默认不限制；设置后只返回前 N 条数据 */
    private Integer resultCount;

    /** 是否启用自动刷新: 0=禁用, 1=启用 */
    private Integer refreshEnable;

    /** 自动刷新间隔（秒），仅在 refreshEnable=1 时生效 */
    private Integer refreshTime;

    /** 联动配置，JSON 格式，定义图表间的数据联动交互规则 */
    private String linkageConfig;

    /** 跳转配置，JSON 格式，定义点击图表后的外部链接/页面跳转规则 */
    private String jumpConfig;

    /** 下钻配置，JSON 格式，定义数据层级下钻的维度与路径 */
    private String drillConfig;

    /** 高级配置，JSON 格式，存储阈值告警、自定义计算等扩展功能 */
    private String advancedConfig;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 最后更新时间 */
    private LocalDateTime updateTime;
}
