//@AI-GEN:2026-10-10 [MOD] by [GLM] CHB
package com.aidemo.api.bi.entity;

import lombok.Data;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 大屏定义实体 — 对应表 bi_panel_group。
 *
 * <p>采用树形结构管理大屏与目录，通过 pid 实现父子层级关系。
 * node_type 区分目录节点与大屏节点，大屏节点存储完整的样式与数据配置。
 * 支持逻辑删除（deleted 字段）及版本控制。
 *
 * <p>状态说明:
 * <ul>
 *   <li>nodeType: folder=目录节点 / panel=大屏节点</li>
 *   <li>status: draft=草稿 / published=已发布 / archived=已归档</li>
 *   <li>deleted: 0=未删除, 1=已删除（逻辑删除）</li>
 * </ul>
 *
 * @see bi_panel_group
 * @see BiChartView 大屏下的图表
 * @see BiPanelDesign 大屏组件布局
 * @see BiPanelFilter 大屏过滤组件
 */
@Data
public class BiPanelGroup implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 ID */
    private Long id;

    /** 名称，目录节点为目录名，大屏节点为大屏标题 */
    private String name;

    /** 父节点 ID，0 表示根节点；通过此字段构建树形目录结构 */
    private Long pid;

    /** 层级深度，根节点为 0，子节点依次递增 */
    private Integer level;

    /** 节点类型: folder=目录节点 / panel=大屏节点 */
    private String nodeType;

    /** 大屏样式配置，JSON 格式，包含背景色、背景图、分辨率、缩攸比例等全局样式 */
    private String panelStyle;

    /** 大屏数据配置，JSON 格式，包含组件列表、数据源绑定、联动规则等完整大屏定义 */
    private String panelData;

    /** 预览快照，data URL 格式的压缩 JPEG */
    private String snapshot;

    /** 状态: draft=草稿 / published=已发布 / archived=已归档 */
    private String status;

    /** 发布范围: ALL=全部登录用户 / SELECTED=指定用户 */
    private String publishScope;

    /** 是否系统首页驾驶舱: 1=首页（全局唯一），由 set-home 接口维护 */
    //@AI-GEN:2026-10-12 [NEW] by [GLM] ZR 
    private Integer isHome;

    /** 默认驾驶舱标记（1=系统内置默认驾驶舱，全表唯一，不可删除，首页解析最终兜底） */
    //@AI-GEN:2026-10-20 [NEW] by [GLM] ZR
    private Integer isDefault;


    /** 创建人账号 */
    private String createBy;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 最后修改人账号 */
    private String updateBy;

    /** 最后更新时间 */
    private LocalDateTime updateTime;

    /** 逻辑删除标识: 0=未删除, 1=已删除 */
    private Integer deleted;
}
