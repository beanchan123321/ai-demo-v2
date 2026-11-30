package com.aidemo.api.aigateway.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 新增/更新模型配置请求。
 */
// S9438 局部抑制：@Data 生成 setter 供 Jackson 反序列化请求体赋值，字段加 final 会破坏绑定；
// Sonar 未识别 Lombok 生成方法。
@SuppressWarnings("java:S9438")
@Data
public class ModelConfigReq {

    /**
     * 默认调用超时时间（毫秒）。
     */
    public static final Integer DEFAULT_TIMEOUT_MS = 30000;

    @NotBlank(message = "逻辑模型编码不能为空")
    @Pattern(regexp = "^[a-zA-Z0-9._-]{2,64}$", message = "逻辑模型编码仅支持字母、数字及 ._-")
    private String logicCode;

    @NotBlank(message = "模型类型不能为空")
    @Pattern(regexp = "^(CHAT|EMBEDDING|RERANK)$", message = "模型类型仅支持 CHAT/EMBEDDING/RERANK")
    private String modelType;

    @NotBlank(message = "厂商协议不能为空")
    @Pattern(regexp = "^(OPENAI_COMPATIBLE|OLLAMA)$", message = "厂商协议仅支持 OPENAI_COMPATIBLE/OLLAMA")
    private String provider;

    @NotBlank(message = "基础地址不能为空")
    private String baseUrl;

    /**
     * 明文 API Key；更新时若为空则保留原密钥。
     */
    private String apiKey;

    @NotBlank(message = "实际模型名不能为空")
    private String actualModelName;

    @Min(value = 1000, message = "超时不能小于 1000ms")
    @Max(value = 300_000, message = "超时不能超过 300000ms")
    private Integer timeoutMs = DEFAULT_TIMEOUT_MS;

    private Integer isEnabled = 1;
}
