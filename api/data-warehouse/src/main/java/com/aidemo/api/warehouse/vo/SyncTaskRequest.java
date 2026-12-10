package com.aidemo.api.warehouse.vo;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import java.util.List;
// S9438 局部抑制：@Data 生成 setter 供 Jackson 反序列化请求体赋值，字段加 final 会破坏绑定；
// Sonar 未识别 Lombok 生成方法。
@SuppressWarnings("java:S9438")
@Data
public class SyncTaskRequest {
    /** 任务ID（编辑接口由请求体传递，创建时为空） */
    private Long id;
    @NotBlank(message = "任务名称不能为空")
    private String name;
    @NotNull(message = "源数据源ID不能为空")
    private Long sourceDatasourceId;
    @NotBlank(message = "源表名不能为空")
    private String sourceTable;
    @NotBlank(message = "目标表名不能为空")
    private String targetTable;
    private String syncMode = "cdc";
    private String cronExpression;
    /** 排除同步列名（可选，用于过滤密码/TOTP 等敏感凭据列） */
    private List<String> excludeColumns;
    /** 字段级同步与脱敏策略（可选，优先于 excludeColumns） */
    private List<ColumnPolicyDTO> columnPolicies;
    /** 源表新增列策略：WHITELIST(默认忽略新增列) / BLACKLIST(自动同步新增列) */
    private String schemaChangePolicy = "WHITELIST";
}
