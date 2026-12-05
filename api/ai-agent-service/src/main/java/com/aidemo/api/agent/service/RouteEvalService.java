package com.aidemo.api.agent.service;

import com.aidemo.api.agent.client.AiGatewayClient;
import com.aidemo.api.agent.config.AiAgentProperties.ErrorMessages;
import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.api.agent.entity.AiAgent;
import com.aidemo.api.agent.entity.AiRouteEvalCase;
import com.aidemo.api.agent.entity.AiRouteEvalRun;
import com.aidemo.api.agent.entity.AiSkill;
import com.aidemo.api.agent.mapper.AiAgentMapper;
import com.aidemo.api.agent.mapper.AiRouteEvalMapper;
import com.aidemo.api.agent.mapper.AiSkillMapper;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Agent / Skill 路由回归评测服务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RouteEvalService {

    private static final String ROUTE_EVAL_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "agentCode": {"type": "string"},
                "skillCode": {"type": "string"}
              },
              "required": ["agentCode"]
            }
            """;

    private final AiRouteEvalMapper evalMapper;
    private final AiAgentMapper agentMapper;
    private final AiSkillMapper skillMapper;
    private final AiGatewayClient aiGatewayClient;
    private final SnowflakeIdGenerator idGenerator;
    private final ObjectMapper objectMapper;
    private final AgentErrorMessages errors;

    public record CaseSaveReq(String question, String expectedAgentCode, String expectedSkillCode, String expectedToolCode) {}

    public List<AiRouteEvalCase> listCases() {
        return evalMapper.listCases(TenantContext.require().tenantId(), null);
    }

    public AiRouteEvalCase createCase(CaseSaveReq req) {
        if (req.question() == null || req.question().isBlank() || req.expectedAgentCode() == null || req.expectedAgentCode().isBlank()) {
            throw errors.error(400, ErrorMessages.EVAL_QUESTION_AGENT_REQUIRED);
        }
        long tenantId = TenantContext.require().tenantId();
        AiRouteEvalCase item = new AiRouteEvalCase();
        item.setId(idGenerator.nextId());
        item.setTenantId(tenantId);
        item.setQuestion(req.question().trim());
        item.setExpectedAgentCode(req.expectedAgentCode().trim());
        item.setExpectedSkillCode(req.expectedSkillCode());
        item.setExpectedToolCode(req.expectedToolCode());
        item.setEnabled(true);
        evalMapper.insertCase(item);
        return item;
    }

    public void deleteCase(long id) {
        if (evalMapper.deleteCase(TenantContext.require().tenantId(), id) == 0) {
            throw errors.error(404, ErrorMessages.EVAL_CASE_NOT_FOUND);
        }
    }

    public List<AiRouteEvalRun> listRuns() {
        return evalMapper.listRuns(TenantContext.require().tenantId(), 20);
    }

    public AiRouteEvalRun runEval() {
        long tenantId = TenantContext.require().tenantId();
        List<AiRouteEvalCase> cases = evalMapper.listCases(tenantId, true);
        if (cases.isEmpty()) {
            throw errors.error(400, ErrorMessages.EVAL_NO_ENABLED_CASE);
        }
        List<AiAgent> specialists = agentMapper.listEnabledSpecialists(tenantId);
        List<AiSkill> skills = skillMapper.list(tenantId, null, "PUBLISHED");

        StringBuilder sys = new StringBuilder("你是企业智能中枢路由评测器，请根据候选 Agent 与 Skill 目录，选择最匹配的 agentCode 和 skillCode（JSON输出）。\nAgents:\n");
        specialists.forEach(a -> sys.append("- ").append(a.getCode()).append(": ").append(a.getDescription()).append('\n'));
        sys.append("Skills:\n");
        skills.forEach(s -> sys.append("- ").append(s.getCode()).append(": ").append(s.getDescription()).append('\n'));

        int agentHits = 0;
        int skillHits = 0;
        int skillTotal = 0;
        long totalLatency = 0;
        List<Map<String, Object>> details = new ArrayList<>();

        for (AiRouteEvalCase c : cases) {
            long t0 = System.currentTimeMillis();
            AiGatewayClient.ChatResult res = aiGatewayClient.chat(
                    tenantId, UUID.randomUUID().toString(), "route-eval",
                    "intent-fast", sys.toString(), c.getQuestion(), ROUTE_EVAL_SCHEMA);
            long cost = System.currentTimeMillis() - t0;
            totalLatency += cost;

            String actualAgent = "";
            String actualSkill = "";
            try {
                JsonNode node = objectMapper.readTree(res.content());
                actualAgent = node.path("agentCode").asText("");
                actualSkill = node.path("skillCode").asText("");
            } catch (Exception ex) {
                log.debug("解析路由评测结果失败，按空值统计: {}", ex.getMessage());
            }

            boolean agentMatch = c.getExpectedAgentCode().equals(actualAgent);
            if (agentMatch) {
                agentHits++;
            }
            boolean skillMatch = true;
            if (c.getExpectedSkillCode() != null && !c.getExpectedSkillCode().isBlank()) {
                skillTotal++;
                skillMatch = c.getExpectedSkillCode().equals(actualSkill);
                if (skillMatch) {
                    skillHits++;
                }
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("caseId", c.getId());
            row.put("question", c.getQuestion());
            row.put("expectedAgent", c.getExpectedAgentCode());
            row.put("actualAgent", actualAgent);
            row.put("agentMatch", agentMatch);
            row.put("expectedSkill", c.getExpectedSkillCode());
            row.put("actualSkill", actualSkill);
            row.put("skillMatch", skillMatch);
            row.put("latencyMs", cost);
            details.add(row);
        }

        AiRouteEvalRun run = new AiRouteEvalRun();
        run.setId(idGenerator.nextId());
        run.setTenantId(tenantId);
        run.setTotalCases(cases.size());
        run.setAgentAccuracy(BigDecimal.valueOf(agentHits).divide(BigDecimal.valueOf(cases.size()), 4, RoundingMode.HALF_UP));
        run.setSkillAccuracy(skillTotal == 0 ? BigDecimal.ONE
                : BigDecimal.valueOf(skillHits).divide(BigDecimal.valueOf(skillTotal), 4, RoundingMode.HALF_UP));
        run.setAvgLatencyMs(totalLatency / cases.size());
        try {
            run.setDetailJson(objectMapper.writeValueAsString(details));
        } catch (Exception e) {
            run.setDetailJson("[]");
        }
        evalMapper.insertRun(run);
        log.info("路由回归评测完成: tenantId={}, total={}, agentAcc={}, skillAcc={}",
                tenantId, run.getTotalCases(), run.getAgentAccuracy(), run.getSkillAccuracy());
        return run;
    }
}
