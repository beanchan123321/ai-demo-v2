package com.aidemo.api.bi.vo;

import lombok.Data;

@Data
public class TemplateRequest {
    private Long id;
    private String name;
    private String templateType;
    /** 模板分类: ops=运营看板 / overview=数据概览 / monitor=监控大屏，空=未分类 //@AI-GEN:2026-11-13 [NEW] by [GLM] CHB */
    private String category;
    private String panelStyle;
    private String panelData;
    /** 模板图表配置（JSON 数组） */
    //@AI-GEN:2026-10-12 [NEW] by [GLM] ZR 
    private String charts;
    private String snapshot;
    private String createBy;
    private Long sourcePanelId;
}
