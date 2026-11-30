// by [GLM] CHB（P2 配置校验：@Validated + 超时字段 @Min(1)，绑定越界 fail-fast）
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
// S9438 局部抑制：@Data 生成 setter 供 Spring 属性绑定，字段构造后仍会被赋值，加 final 会破坏绑定；
// Sonar 未识别 Lombok 生成方法。
@SuppressWarnings("java:S9438")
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
