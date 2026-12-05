package com.aidemo.api.agent.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;

@Data
@SuppressWarnings("java:S9438")
public class SkillSaveReq {
    private Long id;

    @NotBlank(message = "{validation-skill-code-required}")
    private String code;

    @NotBlank(message = "{validation-skill-name-required}")
    private String name;

    @NotBlank(message = "{validation-skill-description-required}")
    private String description;

    @NotBlank(message = "{validation-instructions-md-required}")
    private String instructionsMd;

    private String visibility = "TENANT";

    private List<String> toolCodes;
}
