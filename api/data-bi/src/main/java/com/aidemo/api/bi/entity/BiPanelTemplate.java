package com.aidemo.api.bi.entity;

import lombok.Data;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 大屏模板实体 — 对应表 bi_panel_template。
 *
 * <p>存储可复用的大屏模板，用户创建新大屏时可基于模板快速生成。
 * 模板包含完整的样式配置、组件布局及缩略图快照。
 *
 * <p>状态说明:
 * <ul>
 *   <li>templateType: system=系统内置模板 / self=用户自定义模板</li>
 *   <li>category: ops=运营看板 / overview=数据概览 / monitor=监控大屏 / null=未分类</li>
 * </ul>
 *
 * @see bi_panel_template
 * @see BiPanelGroup 基于模板创建的大屏
 */
@Data
public class BiPanelTemplate implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 ID */
    private Long id;

    /** 模板名称 */
    private String name;

    /** 模板类型: system=系统内置模板 / self=用户自定义模板 */
    private String templateType;

    /** 模板分类: ops=运营看板 / overview=数据概览 / monitor=监控大屏 / null=未分类 */
    //@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 模板市场分类页签数据源（原先仅前端展示、无落库字段）
    private String category;

    /** 大屏样式配置，JSON 格式，包含背景色、分辨率、全局主题等样式定义 */
    private String panelStyle;

    /** 大屏数据配置，JSON 格式，包含组件布局、图表配置、数据源绑定等完整模板内容 */
    private String panelData;

    /** 模板图表配置快照（JSON 数组），用于使用模板时重建图表 */
    //@AI-GEN:2026-10-12 [NEW] by [GLM] ZR 
    private String charts;

    /** 模板缩略图，Base64 编码的图片数据或图片存储 URL */
    private String snapshot;

    /** 创建人账号 */
    private String createBy;

    /** 创建时间 */
    private LocalDateTime createTime;
}
