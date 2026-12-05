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

    @NotBlank(message = "{validation-agent-code-required}")
    private String code;

    @NotBlank(message = "{validation-agent-name-required}")
    private String name;

    private String roleType = "SPECIALIST";

    @NotBlank(message = "{validation-agent-description-required}")
    private String description;

    @NotBlank(message = "{validation-system-prompt-required}")
    private String systemPrompt;

    private String modelAlias = "chat-default";
    private String routerModelAlias = "intent-fast";

    private List<Long> kbIds;

    @Min(value = 1, message = "{validation-max-steps-min}")
    @Max(value = 20, message = "{validation-max-steps-max}")
    private Integer maxSteps = 12;

    private Integer tokenBudget = 32000;

    private Boolean enabled = true;

    private List<Long> skillIds;

    private List<String> toolCodes;
}
