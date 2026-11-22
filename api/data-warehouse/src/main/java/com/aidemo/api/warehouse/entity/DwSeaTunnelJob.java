package com.aidemo.api.warehouse.entity;

import lombok.Data;
import java.time.LocalDateTime;

/**
 * SeaTunnel作业状态记录实体类，对应表 dw_sea_tunnel_job。
 * <p>用于跟踪和管理 SeaTunnel 数据集成作业的执行状态，包括作业配置、执行时间、
 * 读写行数和状态监控等，支持 CDC 同步和 ETL 转换两种作业类型。</p>
 * <p><b>status 取值说明：</b></p>
 * <ul>
 *   <li>CREATED - 作业已创建</li>
 *   <li>RUNNING - 作业运行中</li>
 *   <li>FINISHED - 作业完成</li>
 *   <li>FAILED - 作业失败</li>
 *   <li>CANCELLED - 作业已取消</li>
 * </ul>
 *
 * @see DwSyncTask
 */
@Data
public class DwSeaTunnelJob {
    /** 主键ID */
    private Long id;
    
    /** SeaTunnel 作业ID（外部系统ID） */
    private String jobId;
    
    /** 作业名称 */
    private String jobName;
    
    /** 作业类型: cdc_sync=CDC实时同步, etl_transform=ETL转换 */
    private String jobType;
    
    /** 作业状态: CREATED / RUNNING / FINISHED / FAILED / CANCELLED */
    private String status;
    
    /** 作业开始时间 */
    private LocalDateTime startTime;
    
    /** 作业结束时间 */
    private LocalDateTime endTime;
    
    /** 读取行数 */
    private Long readRowCount;
    
    /** 写入行数 */
    private Long writeRowCount;
    
    /** SeaTunnel Job 配置，HOCON格式（以JSON字符串存储） */
    private String config;
    
    /** 创建时间 */
    private LocalDateTime createTime;
    
    /** 更新时间 */
    private LocalDateTime updateTime;
}
