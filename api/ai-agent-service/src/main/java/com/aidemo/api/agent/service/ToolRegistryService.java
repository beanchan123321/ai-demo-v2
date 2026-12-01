package com.aidemo.api.agent.service;

import com.aidemo.api.agent.dto.AgentDtos;
import com.aidemo.api.agent.entity.AiToolRegistry;
import com.aidemo.api.agent.mapper.AiToolRegistryMapper;
import com.aidemo.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ToolRegistryService {

    private final AiToolRegistryMapper toolMapper;

    public List<AiToolRegistry> list(AgentDtos.ToolQueryReq req) {
        String targetService = req != null ? req.targetService() : null;
        String riskLevel = req != null ? req.riskLevel() : null;
        Boolean enabled = req != null ? req.enabled() : null;
        return toolMapper.list(targetService, riskLevel, enabled);
    }

    public void toggle(long id, boolean enabled) {
        if (toolMapper.updateEnabled(id, enabled) == 0) {
            throw new BusinessException(404, "工具不存在");
        }
        log.info("切换平台工具启停: id={}, enabled={}", id, enabled);
    }
}
