package com.aidemo.api.agent.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;

@Data
@SuppressWarnings("java:S9438")
public class AgentSaveReq {
    private Long id;

    @NotBlank(message = "code 不能为空")
    private String code;

    @NotBlank(message = "name 不能为空")
    private String name;

    private String roleType = "SPECIALIST";

    @NotBlank(message = "description 不能为空")
    private String description;

    @NotBlank(message = "systemPrompt 不能为空")
    private String systemPrompt;

    private String modelAlias = "chat-default";
    private String routerModelAlias = "intent-fast";

    private List<Long> kbIds;

    @Min(value = 1, message = "maxSteps 最小为 1")
    @Max(value = 20, message = "maxSteps 最大为 20")
    private Integer maxSteps = 12;

    private Integer tokenBudget = 32000;

    private Boolean enabled = true;

    private List<Long> skillIds;

    private List<String> toolCodes;
}
