package com.aidemo.api.bi.vo;
import lombok.Data;
/**
 * ChartSaveRequest：请求参数对象。
 */
@Data
public class ChartSaveRequest {
    private Long id;
    /** 所属大屏ID（原路径参数 /save/{panelId}，改为请求体传递） */
    private Long panelId;
    private String name;
    private String title;
    private Long tableId;
    private String type;
    private String render;
    private String xAxis;
    private String xAxisExt;
    private String yAxis;
    private String yAxisExt;
    private String customAttr;
    private String customStyle;
    private String customFilter;
    private Integer resultCount;
    private Integer refreshEnable;
    private Integer refreshTime;
    private String linkageConfig;
    private String jumpConfig;
    private String drillConfig;
    private String advancedConfig;
}
