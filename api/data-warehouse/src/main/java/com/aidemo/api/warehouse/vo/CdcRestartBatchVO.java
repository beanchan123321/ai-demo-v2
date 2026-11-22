//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3077：VO 由 toBatchVO 逐次新建后直接响应序列化，无跨线程共享面，去掉 volatile（volatile 不能保证复合操作线程安全，也不对应实际并发）
//@AI-GEN:2026-10-16 [NEW] by [GLM] CHB
package com.aidemo.api.warehouse.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/** CDC 批量重启状态视图：每次查询/提交时由实体转换新建，仅用于 HTTP 响应序列化（非共享可变状态） */
@Data
public class CdcRestartBatchVO {
    private String batchId;
    private String status;
    private int total;
    private int processed;
    private int started;
    private int failed;
    private Long activeTaskId;
    private String activeTable;
    private List<String> errors;
    private LocalDateTime submittedAt;
    private LocalDateTime finishedAt;
}
