// by [GLM] CHB
package com.aidemo.api.bi.vo;
import lombok.Data;
/**
 * PanelRequest：请求参数对象。
 */
@Data
public class PanelRequest {
    private Long id;
    private String name;
    private Long pid;
    private String nodeType;
    private String panelStyle;
    private String panelData;
    private String snapshot;
    private String status;
    private String keyword;
}
