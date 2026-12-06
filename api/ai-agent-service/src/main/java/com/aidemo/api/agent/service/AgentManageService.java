package com.aidemo.api.agent.service;

import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.api.agent.config.AiAgentProperties.ErrorMessages;
import com.aidemo.api.agent.dto.AgentDetailVO;
import com.aidemo.api.agent.dto.AgentDtos;
import com.aidemo.api.agent.dto.AgentSaveReq;
import com.aidemo.api.agent.entity.AiAgent;
import com.aidemo.api.agent.mapper.AiAgentMapper;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class AgentManageService {

    private static final int DEFAULT_MAX_STEPS = 12;
    private static final int MAX_STEPS_UPPER = 20;

    private final AiAgentMapper agentMapper;
    private final SnowflakeIdGenerator idGenerator;
    private final ObjectMapper objectMapper;
    private final AgentErrorMessages errors;
    private final ContentVersionService contentVersionService;

    public List<AgentDetailVO> list(AgentDtos.AgentQueryReq req) {
        long tenantId = TenantContext.require().tenantId();
        String keyword = req != null ? req.keyword() : null;
        String roleType = req != null ? req.roleType() : null;
        Boolean enabled = req != null ? req.enabled() : null;
        return agentMapper.list(tenantId, keyword, roleType, enabled)
                .stream()
                .map(a -> toDetail(tenantId, a))
                .toList();
    }

    public AgentDetailVO detail(long id) {
        long tenantId = TenantContext.require().tenantId();
        AiAgent agent = agentMapper.findById(tenantId, id);
        if (agent == null) {
            throw errors.error(404, ErrorMessages.AGENT_NOT_FOUND);
        }
        return toDetail(tenantId, agent);
    }

    @Transactional(rollbackFor = Exception.class)
    public AgentDetailVO create(AgentSaveReq req) {
        long tenantId = TenantContext.require().tenantId();
        if (agentMapper.findByCode(tenantId, req.getCode().trim()) != null) {
            throw errors.error(400, ErrorMessages.AGENT_CODE_EXISTS, "code", req.getCode());
        }
        AiAgent entity = new AiAgent();
        entity.setId(idGenerator.nextId());
        entity.setTenantId(tenantId);
        entity.setCode(req.getCode().trim());
        applyFields(entity, req);
        agentMapper.insert(entity);
        syncRelations(tenantId, entity.getId(), req.getSkillIds(), req.getToolCodes());
        syncPrompt(tenantId, entity);
        log.info("创建智能体: tenantId={}, id={}, code={}, roleType={}",
                tenantId, entity.getId(), entity.getCode(), entity.getRoleType());
        return detail(entity.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public AgentDetailVO update(AgentSaveReq req) {
        if (req.getId() == null) {
            throw errors.error(400, ErrorMessages.ID_REQUIRED);
        }
        long tenantId = TenantContext.require().tenantId();
        AiAgent existing = agentMapper.findById(tenantId, req.getId());
        if (existing == null) {
            throw errors.error(404, ErrorMessages.AGENT_NOT_FOUND);
        }
        applyFields(existing, req);
        agentMapper.update(existing);
        syncRelations(tenantId, existing.getId(), req.getSkillIds(), req.getToolCodes());
        syncPrompt(tenantId, existing);
        log.info("更新智能体: tenantId={}, id={}, code={}", tenantId, existing.getId(), existing.getCode());
        return detail(existing.getId());
    }

    public void toggle(long id, boolean enabled) {
        long tenantId = TenantContext.require().tenantId();
        if (agentMapper.updateEnabled(tenantId, id, enabled) == 0) {
            throw errors.error(404, ErrorMessages.AGENT_NOT_FOUND);
        }
        log.info("切换智能体启停: tenantId={}, id={}, enabled={}", tenantId, id, enabled);
    }

    public void delete(long id) {
        long tenantId = TenantContext.require().tenantId();
        if (agentMapper.softDelete(tenantId, id) == 0) {
            throw errors.error(404, ErrorMessages.AGENT_NOT_FOUND);
        }
        log.info("删除智能体: tenantId={}, id={}", tenantId, id);
    }

    private void applyFields(AiAgent entity, AgentSaveReq req) {
        entity.setName(req.getName().trim());
        String role = "SUPERVISOR".equalsIgnoreCase(req.getRoleType()) ? "SUPERVISOR" : "SPECIALIST";
        entity.setRoleType(role);
        entity.setDescription(req.getDescription().trim());
        entity.setSystemPrompt(req.getSystemPrompt());
        entity.setModelAlias(req.getModelAlias() == null || req.getModelAlias().isBlank() ? "chat-default" : req.getModelAlias().trim());
        entity.setRouterModelAlias(req.getRouterModelAlias() == null || req.getRouterModelAlias().isBlank()
                ? "intent-fast" : req.getRouterModelAlias().trim());
        int steps = req.getMaxSteps() == null ? DEFAULT_MAX_STEPS : Math.min(Math.max(req.getMaxSteps(), 1), MAX_STEPS_UPPER);
        entity.setMaxSteps(steps);
        entity.setTokenBudget(req.getTokenBudget() != null && req.getTokenBudget() > 0 ? req.getTokenBudget() : 32000);
        entity.setEnabled(req.getEnabled() == null || req.getEnabled());
        try {
            entity.setKbIdsJson(objectMapper.writeValueAsString(req.getKbIds() == null ? Collections.emptyList() : req.getKbIds()));
        } catch (Exception e) {
            entity.setKbIdsJson("[]");
        }
    }

    private void syncRelations(long tenantId, long agentId, List<Long> skillIds, List<String> toolCodes) {
        agentMapper.deleteSkillRels(tenantId, agentId);
        if (skillIds != null) {
            for (Long skillId : skillIds.stream().distinct().toList()) {
                agentMapper.insertSkillRel(idGenerator.nextId(), tenantId, agentId, skillId);
            }
        }
        agentMapper.deleteToolRels(tenantId, agentId);
        if (toolCodes != null) {
            for (String toolCode : toolCodes.stream().map(String::trim).filter(s -> !s.isEmpty()).distinct().toList()) {
                agentMapper.insertToolRel(idGenerator.nextId(), tenantId, agentId, toolCode);
            }
        }
    }

    private AgentDetailVO toDetail(long tenantId, AiAgent agent) {
        AgentDetailVO vo = new AgentDetailVO();
        BeanUtils.copyProperties(agent, vo);
        if (contentVersionService != null) {
            vo.setSystemPrompt(contentVersionService.resolve(tenantId,
                    ContentVersionService.TYPE_AGENT_PROMPT, agent.getCode(), agent.getSystemPrompt()));
        }
        try {
            vo.setKbIds(objectMapper.readValue(
                    agent.getKbIdsJson() == null ? "[]" : agent.getKbIdsJson(),
                    new TypeReference<>() {}));
        } catch (Exception e) {
            vo.setKbIds(Collections.emptyList());
        }
        vo.setSkillIds(agentMapper.listSkillIds(tenantId, agent.getId()));
        vo.setToolCodes(agentMapper.listToolCodes(tenantId, agent.getId()));
        return vo;
    }

    private void syncPrompt(long tenantId, AiAgent agent) {
        if (contentVersionService == null) {
            return;
        }
        contentVersionService.syncPublishedBody(tenantId, ContentVersionService.TYPE_AGENT_PROMPT,
                agent.getCode(), agent.getSystemPrompt(), TenantContext.require().username());
    }
}
