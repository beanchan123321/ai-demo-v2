package com.aidemo.api.agent.dto;

import com.aidemo.api.agent.entity.AiSkill;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

@Data
@EqualsAndHashCode(callSuper = true)
public class SkillDetailVO extends AiSkill {
    private List<String> toolCodes;
}
