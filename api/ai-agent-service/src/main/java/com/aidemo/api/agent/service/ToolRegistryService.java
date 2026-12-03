package com.aidemo.api.agent.service;

import com.aidemo.api.agent.dto.AgentDtos;
import com.aidemo.api.agent.entity.AiToolRegistry;
import com.aidemo.api.agent.mapper.AiToolRegistryMapper;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 平台工具注册表服务：支持查询、启停与受控 REST 工具注册/编辑。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ToolRegistryService {

    private static final Set<String> ALLOWED_SERVICES = Set.of(
            "admin-api", "kb-service", "monitor-service", "ontology-service",
            "data-warehouse", "data-bi", "ai-gateway-service", "ai-agent-service");
    private static final Set<String> ALLOWED_METHODS = Set.of("GET", "POST", "PUT", "DELETE");
    private static final Set<String> ALLOWED_RISK_LEVELS = Set.of("READ", "MEDIUM", "HIGH");
    private static final Set<String> BUILTIN_ONTOLOGY_CODES = Set.of(
            "ontology_resolve_context", "ontology_list_actions", "ontology_preview_objects",
            "ontology_action_dry_run", "ontology_action_dispatch");
    private static final String DEFAULT_SCHEMA = "{\"type\":\"object\",\"properties\":{}}";

    private final AiToolRegistryMapper toolMapper;
    private final SnowflakeIdGenerator idGenerator;
    private final ObjectMapper objectMapper;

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

    public AiToolRegistry save(AgentDtos.ToolSaveReq req) {
        String code = req.code().trim();
        if (BUILTIN_ONTOLOGY_CODES.contains(code)) {
            throw new BusinessException(400, "系统内置本体工具不支持页面修改: " + code);
        }
        String service = req.targetService().trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_SERVICES.contains(service)) {
            throw new BusinessException(400, "目标服务不在平台白名单内: " + service);
        }
        String method = req.httpMethod().trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_METHODS.contains(method)) {
            throw new BusinessException(400, "不支持的 HTTP 方法: " + method);
        }
        String path = req.endpointPath().trim();
        if (!path.startsWith("/api/") || path.contains("..") || path.contains("://") || path.matches(".*\\s+.*")) {
            throw new BusinessException(400, "接口路径必须以 /api/ 开头且不得包含非法字符");
        }
        String risk = req.riskLevel() == null || req.riskLevel().isBlank()
                ? "READ"
                : req.riskLevel().trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_RISK_LEVELS.contains(risk)) {
            throw new BusinessException(400, "风险等级仅支持 READ / MEDIUM / HIGH");
        }
        String schemaJson = validateSchemaJson(req.inputSchemaJson());

        if (req.id() == null) {
            if (toolMapper.findByCode(code) != null) {
                throw new BusinessException(400, "工具编码已存在: " + code);
            }
            AiToolRegistry entity = new AiToolRegistry();
            entity.setId(idGenerator.nextId());
            entity.setCode(code);
            entity.setName(req.name().trim());
            entity.setDescription(req.description().trim());
            entity.setTargetService(service);
            entity.setHttpMethod(method);
            entity.setEndpointPath(path);
            entity.setInputSchemaJson(schemaJson);
            entity.setRiskLevel(risk);
            entity.setRequiredPerm(trimToNull(req.requiredPerm()));
            entity.setOntologyClassCode(trimToNull(req.ontologyClassCode()));
            entity.setSourceType("REST");
            entity.setEnabled(req.enabled() != null ? req.enabled() : Boolean.TRUE);
            toolMapper.insertRestTool(entity);
            log.info("新增 REST 平台工具: code={}, service={}, path={}", code, service, path);
            return toolMapper.findById(entity.getId());
        }

        AiToolRegistry existing = toolMapper.findById(req.id());
        if (existing == null) {
            throw new BusinessException(404, "工具不存在");
        }
        if (BUILTIN_ONTOLOGY_CODES.contains(existing.getCode()) || !"REST".equalsIgnoreCase(existing.getSourceType())) {
            throw new BusinessException(400, "仅 REST 类型自定义/平台工具支持编辑配置");
        }
        if ("HIGH".equalsIgnoreCase(existing.getRiskLevel()) && !"HIGH".equals(risk)) {
            throw new BusinessException(400, "高危工具风险等级不允许降级，防止绕过人工确认");
        }
        existing.setName(req.name().trim());
        existing.setDescription(req.description().trim());
        existing.setTargetService(service);
        existing.setHttpMethod(method);
        existing.setEndpointPath(path);
        existing.setInputSchemaJson(schemaJson);
        existing.setRiskLevel(risk);
        existing.setRequiredPerm(trimToNull(req.requiredPerm()));
        existing.setOntologyClassCode(trimToNull(req.ontologyClassCode()));
        if (req.enabled() != null) {
            existing.setEnabled(req.enabled());
        }
        toolMapper.updateRestTool(existing);
        log.info("更新 REST 平台工具: id={}, code={}", existing.getId(), existing.getCode());
        return toolMapper.findById(existing.getId());
    }

    private String validateSchemaJson(String raw) {
        if (raw == null || raw.isBlank()) {
            return DEFAULT_SCHEMA;
        }
        try {
            JsonNode node = objectMapper.readTree(raw.trim());
            if (!node.isObject()) {
                throw new BusinessException(400, "inputSchemaJson 必须为合法 JSON 对象");
            }
            return objectMapper.writeValueAsString(node);
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(400, "inputSchemaJson JSON 解析失败: " + ex.getMessage());
        }
    }

    private static String trimToNull(String val) {
        if (val == null || val.isBlank()) {
            return null;
        }
        return val.trim();
    }
}
