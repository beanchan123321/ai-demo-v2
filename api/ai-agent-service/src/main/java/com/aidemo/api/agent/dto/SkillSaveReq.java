package com.aidemo.api.agent.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;

@Data
@SuppressWarnings("java:S9438")
public class SkillSaveReq {
    private Long id;

    @NotBlank(message = "code 不能为空")
    private String code;

    @NotBlank(message = "name 不能为空")
    private String name;

    @NotBlank(message = "description 不能为空")
    private String description;

    @NotBlank(message = "instructionsMd 不能为空")
    private String instructionsMd;

    private String visibility = "TENANT";

    private List<String> toolCodes;
}
