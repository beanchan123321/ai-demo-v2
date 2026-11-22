//@AI-GEN:2026-11-09 [NEW] by [GLM] ZR 大屏草稿/发布分离：发布冻结内容（保存只改草稿，查看端读冻结版）
package com.aidemo.api.bi.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 大屏发布冻结内容。
 * <p>publish 时把草稿（panel_data/panel_style/snapshot + 全部图表配置）序列化为 content JSON 冻结入本表；
 * 查看端（发布查看/首页驾驶舱/公开链接）读冻结版，保存草稿不影响外部访问状态。</p>
 */
@Data
public class BiPanelPublished {

    /** 大屏 ID（bi_panel_group.id，主键） */
    private Long panelId;

    /** 冻结内容 JSON：{panelStyle,panelData,snapshot,charts[](bi_chart_view 行)} */
    private String content;

    /** 发布范围 ALL/SELECTED/ROLE/ROLE_GROUP */
    private String publishScope;

    /** 发布人 */
    private String publishedBy;

    /** 发布时间 */
    private LocalDateTime publishedTime;
}
