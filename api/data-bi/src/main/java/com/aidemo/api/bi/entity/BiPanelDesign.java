package com.aidemo.api.bi.entity;

import lombok.Data;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 大屏组件布局实体 — 对应表 bi_panel_design。
 *
 * <p>描述大屏中单个组件的布局信息，包括组件类型、位置、尺寸、样式及详细配置。
 * 每个大屏（bi_panel_group）可包含多个组件，通过 panel_id 关联。
 *
 * <p>组件类型说明:
 * <ul>
 *   <li>componentType: chart=图表组件 / text=文本组件 / image=图片组件 / filter=过滤组件 / iframe=外部链接组件</li>
 * </ul>
 *
 * @see bi_panel_design
 * @see BiPanelGroup#id 所属大屏
 */
@Data
public class BiPanelDesign implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 ID */
    private Long id;

    /** 所属大屏 ID，关联 bi_panel_group.id */
    private Long panelId;

    /** 组件唯一标识，前端生成的 UUID，用于拖拽布局时的唯一引用 */
    private String componentId;

    /** 组件类型: chart=图表组件 / text=文本组件 / image=图片组件 / filter=过滤组件 / iframe=外部链接组件 */
    private String componentType;

    /** 组件样式，JSON 格式，包含宽高、背景色、边框、透明度等视觉样式 */
    private String componentStyle;

    /** 组件位置，JSON 格式，包含 x、y 坐标及宽 width、高 height，用于绝对定位布局 */
    private String componentPosition;

    /** 组件详细配置，JSON 格式，存储各组件类型的专有配置（如文本内容、图片地址、图表引用等） */
    private String componentDetails;

    /** 最后更新时间 */
    private LocalDateTime updateTime;
}
