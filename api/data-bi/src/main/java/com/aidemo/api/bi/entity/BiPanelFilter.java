package com.aidemo.api.bi.entity;

import lombok.Data;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 大屏过滤组件实体 — 对应表 bi_panel_filter。
 *
 * <p>定义大屏中的查询过滤条件，支持下拉框、日期选择器、输入框等多种过滤组件类型。
 * 过滤组件通过 datasetId + fieldName 绑定数据集字段，支持默认值与可选项配置。
 *
 * <p>状态说明:
 * <ul>
 *   <li>filterType: select=下拉选择 / date=日期选择 / input=文本输入 / cascade=级联选择</li>
 *   <li>required: 0=非必填, 1=必填</li>
 * </ul>
 *
 * @see bi_panel_filter
 * @see BiPanelGroup#id 所属大屏
 */
@Data
public class BiPanelFilter implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 ID */
    private Long id;

    /** 所属大屏 ID，关联 bi_panel_group.id */
    private Long panelId;

    /** 组件唯一标识，前端生成的 UUID，与 bi_panel_design.component_id 对应 */
    private String componentId;

    /** 过滤组件类型: select=下拉选择 / date=日期选择 / input=文本输入 / cascade=级联选择 */
    private String filterType;

    /** 绑定字段名，对应数据集中用于过滤的字段 */
    private String fieldName;

    /** 绑定数据集 ID，指定过滤组件关联的数据来源 */
    private Long datasetId;

    /** 过滤组件显示标签，展示在过滤控件前的文本说明 */
    private String label;

    /** 默认值，过滤组件的初始值（日期格式为 yyyy-MM-dd，多选时以逗号分隔） */
    private String defaultValue;

    /** 可选项配置，JSON 格式，定义下拉/级联组件的可选项列表（静态值或动态 SQL） */
    private String optionsJson;

    /** 样式配置，JSON 格式，定义过滤组件的外观样式（宽度、颜色、字体等） */
    private String styleJson;

    /** 是否必填: 0=非必填, 1=必填（查询时不允许为空） */
    private Integer required;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 最后更新时间 */
    private LocalDateTime updateTime;
}
