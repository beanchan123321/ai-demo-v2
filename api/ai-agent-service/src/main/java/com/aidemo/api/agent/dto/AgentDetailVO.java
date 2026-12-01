package com.aidemo.api.agent.dto;

import com.aidemo.api.agent.entity.AiAgent;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

@Data
@EqualsAndHashCode(callSuper = true)
public class AgentDetailVO extends AiAgent {
    private List<Long> kbIds;
    private List<Long> skillIds;
    private List<String> toolCodes;
}
