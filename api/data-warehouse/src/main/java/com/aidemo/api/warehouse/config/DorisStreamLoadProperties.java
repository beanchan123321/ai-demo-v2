// by [GLM] CHB（P2 配置校验：@Validated + 超时/批量上限字段 @Min/@Max，绑定越界 fail-fast）
// by [GLM] CHB - SEC-022（COD-SEC 凭据外置）：Doris Stream Load 凭据与超时改配置注入，
// 替换 ExcelImportService 原硬编码 root 空口令 Basic 认证头；env 映射 AIDEMO_DORIS_STREAMLOAD_USERNAME/PASSWORD
// （relaxed binding：前缀 aidemo.doris.streamload，streamload 连写以与该 env 名精确对应）。
package com.aidemo.api.warehouse.config;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.validation.annotation.Validated;
/**
 * Doris Stream Load 凭据与超时配置（Excel 导入链路专用）。
 * <p>凭据不再硬编码（原 Basic cm9vdDo= 即 root 空口令），由部署环境注入；
 * username/password 任一为空时导入入口 fail-fast（见 ExcelImportService#ensureStreamLoadCredentials）。</p>
 * <p>env 映射（Spring relaxed binding，属性名连写段 streamload）：</p>
 * <ul>
 *   <li>{@code AIDEMO_DORIS_STREAMLOAD_USERNAME} → username</li>
 *   <li>{@code AIDEMO_DORIS_STREAMLOAD_PASSWORD} → password</li>
 *   <li>{@code AIDEMO_DORIS_STREAMLOAD_MAXROWS} → max-rows（连字符在 env 名中去除）</li>
 *   <li>{@code AIDEMO_DORIS_STREAMLOAD_CONNECTTIMEOUTMS} / {@code AIDEMO_DORIS_STREAMLOAD_READTIMEOUTMS} → 超时</li>
 * </ul>
 * <p>注意：@ConfigurationProperties 在 Nacos 动态刷新下不可靠（AGENTS 9.3），改动后需重启服务。</p>
 */
// by [GLM] CHB
// S9438 局部抑制：@Data 生成 setter 供 Spring 属性绑定，字段构造后仍会被赋值，加 final 会破坏绑定；
// Sonar 未识别 Lombok 生成方法。
@SuppressWarnings("java:S9438")
@Data
@Validated
@Configuration
@ConfigurationProperties(prefix = "aidemo.doris.streamload")
public class DorisStreamLoadProperties {
    /** Stream Load 用户名（默认空 = 未配置，导入时拒绝执行） */
    private String username = "";
    /** Stream Load 密码（默认空 = 未配置，导入时拒绝执行） */
    private String password = "";
    /** HttpClient 连接超时（毫秒），默认 5000 */
    @Min(1)
    private int connectTimeoutMs = 5000;
    /** 单次 Stream Load 请求读超时（毫秒），默认 120000 */
    @Min(1)
    private int readTimeoutMs = 120000;
    /** Excel 导入单文件数据行数上限（超限拒绝导入），默认 50000 */
    @Min(1)
    @Max(100000)
    private int maxRows = 50000;
}
