package com.aidemo.api.warehouse.vo;
import lombok.Data;
import java.time.LocalDateTime;
import java.util.List;
@Data
public class SyncTaskVO {
    private Long id;
    private String name;
    private Long sourceDatasourceId;
    private String sourceDatasourceName;
    private String sourceTable;
    private String targetTable;
    private String syncMode;
    private String cronExpression;
    private String seatunnelJobId;
    private String status;
    private LocalDateTime lastSyncTime;
    private Long syncCount;
    private String errorMessage;
    private List<String> excludeColumns;
    private List<ColumnPolicyDTO> columnPolicies;
    private String schemaChangePolicy;
    private LocalDateTime createTime;
}
