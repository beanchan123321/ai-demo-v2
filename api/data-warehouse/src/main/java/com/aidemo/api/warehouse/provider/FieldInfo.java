package com.aidemo.api.warehouse.provider;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
/**
 * 数据库字段信息
 */
// S9438 局部抑制：@Data 生成 setter 供 Provider 构建与 Jackson 序列化契约使用，字段构造后仍会被赋值，
// 加 final 会破坏既有 4 参/全参构造与 setter 用法；Sonar 未识别 Lombok 生成方法。
@SuppressWarnings("java:S9438")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class FieldInfo {
    private String name;
    private String type;
    private String comment;
    private int columnIndex;
    /** 字段长度（API 字段映射产物，超长截断），可为 null // by [GLM] ZR */
    private Integer length;
    /** 是否主键标记（API 字段映射产物），可为 null // by [GLM] ZR */
    private Boolean primaryKey;
    // by [GLM] ZR（问题49：图表查询链路识别数据集扩展字段——0=物理列/1=计算字段/2=引用(复制)字段，null 视为 0；
    //仅 ChartDataServiceImpl 内部构建数据集字段视图时填充，Provider 产物均为 null，序列化时忽略避免响应契约变化）
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Integer extField;
    // by [GLM] ZR（问题49：数据集字段 ID，计算/引用字段查询别名 c_{id} 的来源）
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Long fieldId;
    // by [GLM] ZR（问题49：计算字段表达式文本，extField=1 时等于 origin_name）
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String expression;
    /** 兼容既有 4 参构造（数据库类 Provider 使用） */
    // by [GLM] ZR
    public FieldInfo(String name, String type, String comment, int columnIndex) {
        this.name = name;
        this.type = type;
        this.comment = comment;
        this.columnIndex = columnIndex;
    }
}
