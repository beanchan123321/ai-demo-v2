// @AI-GEN:2026-11-12 [NEW] by [GLM] ZR（系统配置：维护系统名称/版本/版权等展示类定制信息）
package com.aidemo.api.admin.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 系统配置实体（键值模式，仅"展示类/定制类"信息）。
 *
 * <p>边界：运行参数类配置（密码策略/会话超时/加解密开关等）由 Nacos 配置中心管理，
 * 禁止入库造成两处真相源。</p>
 */
@Data
public class SysConfig implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 主键 ID */
    @JsonSerialize(using = ToStringSerializer.class)
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long id;

    /** 配置键（唯一），如 system.name / system.version / system.copyright */
    private String configKey;

    /** 配置值 */
    private String configValue;

    /** 值类型：text / textarea */
    private String valueType;

    /** 说明 */
    private String description;

    /** 是否公开（1=登录前可经 /config/public 免鉴权读取，0=仅管理端） */
    private Integer isPublic;

    /** 更新人 */
    @JsonSerialize(using = ToStringSerializer.class)
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long updateBy;

    /** 更新时间 */
    private LocalDateTime updateTime;
}
