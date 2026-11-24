// 微应用注册中心实体：对应 sys_micro_app（DDL 见 ops/mysql/init/06-micro-app.sql，主控写域）
package com.aidemo.api.admin.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 微应用注册记录。
 *
 * <p>appCode 与前端 vite base 一致，是微应用唯一标识；删除采用逻辑删除（deleted=1），
 * 但 app_code 唯一索引仍覆盖已删记录，故唯一性校验必须包含已删行。</p>
 */
@Data
public class SysMicroApp implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 主键（雪花 ID，前端按字符串处理避免 JS 精度丢失） */
    @JsonSerialize(using = ToStringSerializer.class)
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long id;

    /** 微应用唯一标识（与 vite base 一致） */
    private String appCode;

    /** 应用名称 */
    private String appName;

    /** 远程入口 /micro/&lt;appCode&gt;/remoteEntry.js */
    private String entryUrl;

    /** 路由前缀，如 /bi */
    private String routePrefix;

    /** 语义化版本 */
    private String version;

    /** 能力描述 */
    private String description;

    /** 排序，越小越前 */
    private Integer sortOrder;

    /** 状态 1 启用 0 停用 */
    private Integer status;

    /** 逻辑删除 0 正常 1 已删 */
    private Integer deleted;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    private Long createBy;

    private Long updateBy;
}
