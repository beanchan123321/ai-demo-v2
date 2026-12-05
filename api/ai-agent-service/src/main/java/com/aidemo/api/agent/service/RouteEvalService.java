package com.aidemo.api.agent.service;

import com.aidemo.api.agent.client.AiGatewayClient;
import com.aidemo.api.agent.config.AiAgentProperties;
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
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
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

    private static final String AGENTS_PLACEHOLDER = "{agents}";
    private static final String SKILLS_PLACEHOLDER = "{skills}";
    /** 输出契约与线上意图判定共用资源目录，避免 schema 正文散落在 Java 里。 */
    private static final String SCHEMA_RESOURCE = "/agent/route-eval-schema.json";
    private static final String ROUTE_EVAL_SCHEMA = readClasspathResource(SCHEMA_RESOURCE);

    private final AiRouteEvalMapper evalMapper;
    private final AiAgentMapper agentMapper;
    private final AiSkillMapper skillMapper;
    private final AiGatewayClient aiGatewayClient;
    private final SnowflakeIdGenerator idGenerator;
    private final ObjectMapper objectMapper;
    private final AgentErrorMessages errors;
    private final AiAgentProperties properties;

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

        String systemPrompt = renderSystemPrompt(specialists, skills);
        String bizScene = properties.resolveRouteEvalBizScene();
        String modelAlias = properties.resolveRouteEvalModelAlias();

        int agentHits = 0;
        int skillHits = 0;
        int skillTotal = 0;
        long totalLatency = 0;
        List<Map<String, Object>> details = new ArrayList<>();

        for (AiRouteEvalCase c : cases) {
            long t0 = System.currentTimeMillis();
            AiGatewayClient.ChatResult res = aiGatewayClient.chat(
                    tenantId, UUID.randomUUID().toString(), bizScene,
                    modelAlias, systemPrompt, c.getQuestion(), ROUTE_EVAL_SCHEMA);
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

    /**
     * 渲染评测提示词：模板正文来自配置，这里只负责把两个目录塞进占位符。
     *
     * <p>目录由「当前租户已启用的 Agent / 已发布的 Skill」实时生成，换专家或改描述不需要改代码；
     * 模板缺占位符属于结构性错误，已在启动期被 {@code AiAgentConfigValidator} 拦截。
     */
    private String renderSystemPrompt(List<AiAgent> specialists, List<AiSkill> skills) {
        String template = properties.resolveRouteEvalSystemPromptTemplate();
        if (template.isEmpty()) {
            throw new IllegalStateException(
                    "缺少 ai-agent.route-eval.system-prompt-template：评测提示词只允许来自配置中心");
        }
        StringBuilder agents = new StringBuilder();
        specialists.forEach(agent -> agents.append("- ").append(agent.getCode()).append(": ")
                .append(nullToEmpty(agent.getDescription())).append('\n'));
        StringBuilder skillCatalog = new StringBuilder();
        skills.forEach(skill -> skillCatalog.append("- ").append(skill.getCode()).append(": ")
                .append(nullToEmpty(skill.getDescription())).append('\n'));
        return template.replace(AGENTS_PLACEHOLDER, agents.toString().stripTrailing())
                .replace(SKILLS_PLACEHOLDER, skillCatalog.toString().stripTrailing());
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String readClasspathResource(String path) {
        try (InputStream in = RouteEvalService.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("Missing classpath resource: " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).trim();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read classpath resource: " + path, ex);
        }
    }
}
