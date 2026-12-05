package com.aidemo.api.agent.controller;

import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.config.AiAgentProperties.ErrorMessages;
import com.aidemo.api.agent.entity.AiSkill;
import com.aidemo.api.agent.entity.AiToolRegistry;
import com.aidemo.api.agent.mapper.AiSkillMapper;
import com.aidemo.api.agent.mapper.AiToolRegistryMapper;
import com.aidemo.api.agent.service.AgentErrorMessages;
import com.aidemo.common.auth.InternalAuthToken;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.Result;
import com.aidemo.common.util.ServletRequestUtil;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 内部 Agent 校验端点：供 ontology-service 漂移检测确认目标 Tool/Skill 是否启用。
 */
@Slf4j
@RestController
@RequestMapping("/internal/agent")
@RequiredArgsConstructor
public class InternalAgentController {

    private final AiToolRegistryMapper toolMapper;
    private final AiSkillMapper skillMapper;
    private final AiAgentProperties properties;
    private final AgentErrorMessages errors;

    @PostMapping("/target-enabled")
    public Result<Boolean> targetEnabled(HttpServletRequest request,
                                         @RequestBody(required = false) Map<String, Object> body) {
        if (!InternalAuthToken.isExplicitlyDisabled()
                && !InternalAuthToken.matches(request.getHeader("X-Internal-Token"))) {
            throw errors.error(403, ErrorMessages.INVALID_INTERNAL_TOKEN);
        }
        String targetType = body != null && body.get("targetType") != null
                ? String.valueOf(body.get("targetType")).trim().toUpperCase()
                : "";
        String targetCode = body != null && body.get("targetCode") != null
                ? String.valueOf(body.get("targetCode")).trim()
                : "";
        if (targetCode.isEmpty()) {
            return Result.success(false);
        }
        if ("TOOL".equals(targetType)) {
            AiToolRegistry tool = toolMapper.findByCode(targetCode);
            return Result.success(tool != null && Boolean.TRUE.equals(tool.getEnabled()));
        }
        if ("SKILL".equals(targetType)) {
            long tenantId = ServletRequestUtil.getTrustedTenantId(request, properties.getDefaultTenantId());
            AiSkill skill = skillMapper.findByCode(tenantId, targetCode);
            return Result.success(skill != null && "PUBLISHED".equalsIgnoreCase(skill.getStatus()));
        }
        return Result.success(false);
    }
}
