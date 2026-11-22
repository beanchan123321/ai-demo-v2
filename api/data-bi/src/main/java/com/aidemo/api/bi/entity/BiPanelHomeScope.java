//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
package com.aidemo.api.bi.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 驾驶舱首页作用域绑定实体
 * <p>支持三级首页解析：个人(USER) &gt; 角色组(ROLE_GROUP) &gt; 全局(bi_panel_group.is_home)。
 * GLOBAL 不落本表，仍复用 bi_panel_group.is_home。</p>
 */
@Data
public class BiPanelHomeScope {

    /** 主键 ID（雪花），以字符串返回避免前端精度丢失 */
    @JsonSerialize(using = ToStringSerializer.class)
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long id;

    /** 作用域类型：ROLE_GROUP=角色组，USER=个人 */
    private String scopeType;

    /** 作用域 ID：ROLE_GROUP=角色组ID，USER=用户ID */
    @JsonSerialize(using = ToStringSerializer.class)
    private Long scopeId;

    /** 首页大屏 ID（bi_panel_group.id） */
    @JsonSerialize(using = ToStringSerializer.class)
    private Long panelId;

    /** 创建人 */
    private String createBy;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新人 */
    private String updateBy;

    /** 更新时间 */
    private LocalDateTime updateTime;
}
