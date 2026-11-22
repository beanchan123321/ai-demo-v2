//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB（P2 配置校验：@Validated + 超时字段 @Min(1)，绑定越界 fail-fast）
package com.aidemo.api.warehouse.config;

import jakarta.validation.constraints.Min;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.validation.annotation.Validated;

/**
 * Apache SeaTunnel 数据集成集群配置
 * 通过 REST API 管理 SeaTunnel Job
 */
@Data
@Validated
@Configuration
@ConfigurationProperties(prefix = "warehouse.seatunnel")
public class SeaTunnelConfig {

    /** SeaTunnel REST API 地址 */
    private String restUrl = "http://seatunnel-master:5801";

    /** 连接超时（秒） */
    @Min(1)
    private int connectTimeout = 10;

    /** 读取超时（秒），CDC 连接器初始化较慢需要更长等待 */
    @Min(1)
    private int readTimeout = 120;
}
