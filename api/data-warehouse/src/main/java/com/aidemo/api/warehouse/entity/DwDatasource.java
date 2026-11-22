package com.aidemo.api.warehouse.entity;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 数据源配置实体类，对应表 dw_datasource。
 * <p>用于管理数据仓库的数据源连接配置，支持多种数据源类型（MySQL、Doris、API等），
 * 存储连接信息、状态监控和版本管理等，是数据集定义的基础依赖。</p>
 * <p><b>type 取值说明：</b></p>
 * <ul>
 *   <li>mysql - MySQL 数据库</li>
 *   <li>doris - Apache Doris 数据库</li>
 *   <li>api - HTTP API 接口</li>
 * </ul>
 * <p><b>status 取值说明：</b></p>
 * <ul>
 *   <li>success - 连接成功</li>
 *   <li>error - 连接失败</li>
 *   <li>unknown - 状态未知</li>
 * </ul>
 *
 * @see DwDatasetTable
 */
@Data
public class DwDatasource implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键ID（雪花ID） */
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    /** 数据源名称 */
    private String name;

    /** 描述 */
    private String description;

    /** 类型: mysql / api */
    private String type;

    /** 连接配置(JSON) */
    private String configuration;

    /** 状态: success / error / unknown */
    private String status;

    /** 数据库版本 */
    private String version;

    /** 创建人 */
    private String createBy;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;

    /** 删除标记 0=正常 1=已删除 */
    private Integer deleted;
}
