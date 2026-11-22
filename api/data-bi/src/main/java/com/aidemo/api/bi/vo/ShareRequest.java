package com.aidemo.api.bi.vo;

import lombok.Data;
import java.util.List;

@Data
public class ShareRequest {
    private Long panelId;
    private String targetType;
    private List<Long> targetIds;
}
