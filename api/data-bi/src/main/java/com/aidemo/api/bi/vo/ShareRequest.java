package com.aidemo.api.bi.vo;
import lombok.Data;
import java.util.List;
/**
 * ShareRequest：请求参数对象。
 */
@Data
public class ShareRequest {
    private Long panelId;
    private String targetType;
    private List<Long> targetIds;
}
