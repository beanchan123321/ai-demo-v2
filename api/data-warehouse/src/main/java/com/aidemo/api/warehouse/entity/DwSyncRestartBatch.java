// by [GLM] CHB - 补充实体类缺失注释
package com.aidemo.api.warehouse.entity;
import lombok.Data;
import java.time.LocalDateTime;
/**
 * CDC 批量重启批次进度（多实例共享，存 DB）。
 * update_time 由 MySQL ON UPDATE 维护，作为执行实例存活的心跳：
 * RUNNING 状态且 update_time 长时间未变可判定执行实例已中断。
 */
// S9438 局部抑制：@Data 生成 setter 供 MyBatis 结果映射/进度更新赋值，字段构造后仍会被赋值，
// 加 final 会破坏映射；Sonar 未识别 Lombok 生成方法。
@SuppressWarnings("java:S9438")
@Data
public class DwSyncRestartBatch {
    /** 批次ID */
    private String batchId;
    /** QUEUED / RUNNING / SUCCEEDED / COMPLETED_WITH_ERRORS / FAILED / INTERRUPTED */
    private String status;
    /** 总任务数 */
    private Integer total = 0;
    /** 已处理数 */
    private Integer processed = 0;
    /** 已启动数 */
    private Integer started = 0;
    /** 失败数 */
    private Integer failed = 0;
    /** 当前执行任务ID */
    private Long activeTaskId;
    /** 当前处理表名 */
    private String activeTable;
    /** 失败明细（JSON 数组字符串） */
    private String errors;
    /** 提交时间 */
    private LocalDateTime submittedAt;
    /** 完成时间 */
    private LocalDateTime finishedAt;
    /** 创建时间 */
    private LocalDateTime createTime;
    /** 更新时间 */
    private LocalDateTime updateTime;
}
