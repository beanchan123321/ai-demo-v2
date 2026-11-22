package com.aidemo.api.warehouse.vo;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class SeaTunnelJobVO {
    private String jobId;
    private String jobName;
    private String jobType;
    private String status;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private Long readRowCount;
    private Long writeRowCount;
    private LocalDateTime createTime;
}
