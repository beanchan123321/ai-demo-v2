package com.aidemo.api.warehouse.entity;
import lombok.Data;
import java.time.LocalDateTime;
/**
 * 数据同步任务实体类，对应表 dw_sync_task。
 * <p>用于管理数据仓库的数据同步任务，支持 CDC 实时同步和定时批量同步两种模式，
 * 记录任务配置、执行状态、同步统计和错误信息等，是数据集成的核心调度实体。</p>
 * <p><b>status 取值说明：</b></p>
 * <ul>
 *   <li>created - 任务已创建</li>
 *   <li>running - 任务运行中</li>
 *   <li>success - 任务成功</li>
 *   <li>failed - 任务失败</li>
 *   <li>stopped - 任务已停止</li>
 * </ul>
 *
 * @see DwSeaTunnelJob
 * @see DwDatasource
 */
@Data
public class DwSyncTask {
    /** 主键ID */
    private Long id;
    
    /** 任务名称 */
    private String name;
    
    /** 源数据源ID，对应 dw_datasource.id */
    private Long sourceDatasourceId;
    
    /** 源表名称 */
    private String sourceTable;
    
    /** 目标表名称 */
    private String targetTable;
    
    /** 同步模式: cdc=实时CDC, batch=定时批量 */
    private String syncMode;
    
    /** Cron表达式，用于定时批量同步任务 */
    private String cronExpression;
    
    /** 关联的 SeaTunnel 作业ID，对应 dw_sea_tunnel_job.jobId */
    private String seatunnelJobId;
    
    /** 任务状态: created / running / success / failed / stopped */
    private String status;
    
    /** 上次同步时间 */
    private LocalDateTime lastSyncTime;
    
    /** 已同步数据行数 */
    private Long syncCount;
    
    /** 错误信息，任务失败时记录 */
    private String errorMessage;
    
    /** 增量同步依据列名，如 update_time、create_time、id */
    private String incrementalColumn;
    
    /** 上次同步水位线，时间戳或最大ID值 */
    private String lastWatermark;

    /** 排除同步列名（逗号分隔，空表示全列同步） */
    private String excludeColumns;

    /** 字段级同步与脱敏策略（JSON数组，空表示兼容旧 excludeColumns 或全列原值同步） */
    private String columnPolicies;

    /** 源表新增列策略: WHITELIST=忽略新增列(默认), BLACKLIST=自动同步新增列 */
    private String schemaChangePolicy;
    
    /** 创建人 */
    private Long createBy;
    
    /** 创建时间 */
    private LocalDateTime createTime;
    
    /** 更新时间 */
    private LocalDateTime updateTime;
    
    /** 删除标记: 0=正常, 1=已删除 */
    private Integer deleted;
}
