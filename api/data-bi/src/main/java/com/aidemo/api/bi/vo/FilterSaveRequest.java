package com.aidemo.api.bi.vo;
import lombok.Data;
/**
 * FilterSaveRequest：请求参数对象。
 */
@Data
public class FilterSaveRequest {
    private Long id;
    /** 所属大屏ID（原路径参数 /save/{panelId}，改为请求体传递） */
    private Long panelId;
    private String componentId;
    private String filterType;
    private String fieldName;
    private Long datasetId;
    private String label;
    private String defaultValue;
    private String optionsJson;
    private String styleJson;
    private Integer required;
}
