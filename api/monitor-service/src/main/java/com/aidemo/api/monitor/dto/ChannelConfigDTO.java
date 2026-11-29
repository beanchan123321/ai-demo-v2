//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S2160：补显式 equals/hashCode（Lombok 生成实现分析器不可见）
package com.aidemo.api.monitor.dto;

import com.aidemo.common.result.BasePageQuery;

import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 通知渠道配置 DTO
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ChannelConfigDTO extends BasePageQuery {

    /** 序列化版本号（父类 BasePageQuery 实现 Serializable） */
    @Serial
    private static final long serialVersionUID = 1L;
    
    /** 渠道 ID (更新时使用) */
    private Long id;
    
    /** 渠道名称 */
    @NotBlank(message = "渠道名称不能为空")
    private String name;
    
    /** 渠道类型：EMAIL、SMS、DINGTALK、WECHAT */
    @NotBlank(message = "渠道类型不能为空")
    private String type;
    
    /** 配置参数 JSON */
    @NotBlank(message = "配置参数不能为空")
    private String config;
    
    /** 是否启用 */
    private Integer enabled;
    
    /** 优先级（数字越小优先级越高） */
    private Integer priority;

    //@AI-GEN:2026-10-30 [NEW] by [GLM] ZR（Tab 渠道角色过滤，替代前端过滤当前页）
    private String channelRole;

    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S2160：显式 equals/hashCode（语义与 Lombok @EqualsAndHashCode(callSuper=true) 一致；显式定义后 Lombok 跳过生成，行为不变）
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ChannelConfigDTO other)) {
            return false;
        }
        return super.equals(o)
                && Objects.equals(id, other.id)
                && Objects.equals(name, other.name)
                && Objects.equals(type, other.type)
                && Objects.equals(config, other.config)
                && Objects.equals(enabled, other.enabled)
                && Objects.equals(priority, other.priority)
                && Objects.equals(channelRole, other.channelRole);
    }

    @Override
    public int hashCode() {
        int result = super.hashCode();
        result = 59 * result + Objects.hashCode(id);
        result = 59 * result + Objects.hashCode(name);
        result = 59 * result + Objects.hashCode(type);
        result = 59 * result + Objects.hashCode(config);
        result = 59 * result + Objects.hashCode(enabled);
        result = 59 * result + Objects.hashCode(priority);
        result = 59 * result + Objects.hashCode(channelRole);
        return result;
    }
}
