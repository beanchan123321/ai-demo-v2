package com.aidemo.api.warehouse.vo;
import com.aidemo.common.result.BasePageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;
@Data
@EqualsAndHashCode(callSuper = true)
@SuppressWarnings("java:S2160") // Lombok @EqualsAndHashCode(callSuper=true) 已生成 equals/hashCode（含父类字段），Sonar 未识别生成方法
@Schema(description = "数据源请求")
public class DatasourceRequest extends BasePageQuery {

    private static final long serialVersionUID = 1L;

    @Schema(description = "数据源ID（编辑时传入，用于脱敏字段还原）")
    private Long id;
    @NotBlank(message = "数据源名称不能为空")
    @Size(max = 100, message = "数据源名称长度不能超过100") // by [GLM] CHB 128→100 对齐 DDL dw_datasource.name varchar(100)
    @Schema(description = "数据源名称")
    private String name;
    @Schema(description = "描述")
    private String description;
    @NotBlank(message = "数据源类型不能为空")
    @Schema(description = "类型: mysql / api")
    private String type;
    @NotBlank(message = "连接配置不能为空")
    @Schema(description = "连接配置(JSON)")
    private String configuration;
}
