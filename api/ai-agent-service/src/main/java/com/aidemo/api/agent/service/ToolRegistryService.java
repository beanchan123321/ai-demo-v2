package com.aidemo.api.agent.service;

import com.aidemo.api.agent.dto.AgentDtos;
import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.config.AiAgentProperties.ErrorMessages;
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

    private static final Set<String> ALLOWED_METHODS = Set.of("GET", "POST", "PUT", "PATCH", "DELETE");
    private static final String DEFAULT_SCHEMA = "{\"type\":\"object\",\"properties\":{}}";

    private final AiToolRegistryMapper toolMapper;
    private final SnowflakeIdGenerator idGenerator;
    private final ObjectMapper objectMapper;
    private final AgentErrorMessages errors;
    private final AiAgentProperties properties;
    private final ContentVersionService contentVersionService;

    public List<AiToolRegistry> list(AgentDtos.ToolQueryReq req) {
        String targetService = req != null ? req.targetService() : null;
        String riskLevel = req != null ? req.riskLevel() : null;
        Boolean enabled = req != null ? req.enabled() : null;
        long tenantId = TenantContext.require().tenantId();
        return toolMapper.list(targetService, riskLevel, enabled).stream()
                .map(tool -> overlayDescription(tool, tenantId))
                .toList();
    }

    public void toggle(long id, boolean enabled) {
        if (toolMapper.updateEnabled(id, enabled) == 0) {
            throw errors.error(404, ErrorMessages.TOOL_NOT_FOUND);
        }
        log.info("切换平台工具启停: id={}, enabled={}", id, enabled);
    }

    public AiToolRegistry save(AgentDtos.ToolSaveReq req) {
        String code = req.code().trim();
        if (properties.isBuiltinToolCode(code)) {
            throw errors.error(400, ErrorMessages.BUILTIN_TOOL_IMMUTABLE, "tool", code);
        }
        String service = req.targetService().trim().toLowerCase(Locale.ROOT);
        if (!properties.isAllowedToolService(service)) {
            throw errors.error(400, ErrorMessages.TOOL_SERVICE_NOT_ALLOWED, "service", service);
        }
        String method = req.httpMethod().trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_METHODS.contains(method)) {
            throw errors.error(400, ErrorMessages.TOOL_HTTP_METHOD_UNSUPPORTED, "method", method);
        }
        String path = req.endpointPath().trim();
        if (!path.startsWith("/api/") || path.contains("..") || path.contains("://") || path.matches(".*\\s+.*")) {
            throw errors.error(400, ErrorMessages.TOOL_PATH_INVALID);
        }
        String risk = req.riskLevel() == null || req.riskLevel().isBlank()
                ? "READ"
                : req.riskLevel().trim().toUpperCase(Locale.ROOT);
        if (!isAllowedRisk(risk)) {
            throw errors.error(400, ErrorMessages.TOOL_RISK_LEVEL_INVALID);
        }
        String schemaJson = validateSchemaJson(req.inputSchemaJson());
        String templateJson = validateTemplateJson(req.requestBodyTemplate());

        if (req.id() == null) {
            if (toolMapper.findByCode(code) != null) {
                throw errors.error(400, ErrorMessages.TOOL_CODE_EXISTS, "code", code);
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
            entity.setRequestBodyTemplate(templateJson);
            entity.setRiskLevel(risk);
            entity.setRequiredPerm(trimToNull(req.requiredPerm()));
            entity.setOntologyClassCode(trimToNull(req.ontologyClassCode()));
            entity.setSourceType("REST");
            entity.setEnabled(req.enabled() != null ? req.enabled() : Boolean.TRUE);
            toolMapper.insertRestTool(entity);
            syncDescription(TenantContext.require().tenantId(), entity);
            log.info("新增 REST 平台工具: code={}, service={}, path={}", code, service, path);
            return overlayDescription(toolMapper.findById(entity.getId()),
                    TenantContext.require().tenantId());
        }

        AiToolRegistry existing = toolMapper.findById(req.id());
        if (existing == null) {
            throw errors.error(404, ErrorMessages.TOOL_NOT_FOUND);
        }
        if (properties.isBuiltinToolCode(existing.getCode())
                || !"REST".equalsIgnoreCase(existing.getSourceType())) {
            throw errors.error(400, ErrorMessages.TOOL_EDIT_UNSUPPORTED);
        }
        if ("HIGH".equalsIgnoreCase(existing.getRiskLevel()) && !"HIGH".equals(risk)) {
            throw errors.error(400, ErrorMessages.TOOL_RISK_DOWNGRADE_BLOCKED);
        }
        existing.setName(req.name().trim());
        existing.setDescription(req.description().trim());
        existing.setTargetService(service);
        existing.setHttpMethod(method);
        existing.setEndpointPath(path);
        existing.setInputSchemaJson(schemaJson);
        existing.setRequestBodyTemplate(templateJson);
        existing.setRiskLevel(risk);
        existing.setRequiredPerm(trimToNull(req.requiredPerm()));
        existing.setOntologyClassCode(trimToNull(req.ontologyClassCode()));
        if (req.enabled() != null) {
            existing.setEnabled(req.enabled());
        }
        toolMapper.updateRestTool(existing);
        syncDescription(TenantContext.require().tenantId(), existing);
        log.info("更新 REST 平台工具: id={}, code={}", existing.getId(), existing.getCode());
        return overlayDescription(toolMapper.findById(existing.getId()),
                TenantContext.require().tenantId());
    }

    private String validateSchemaJson(String raw) {
        if (raw == null || raw.isBlank()) {
            return DEFAULT_SCHEMA;
        }
        try {
            JsonNode node = objectMapper.readTree(raw.trim());
            if (!node.isObject()) {
                throw errors.error(400, ErrorMessages.TOOL_SCHEMA_NOT_OBJECT);
            }
            return objectMapper.writeValueAsString(node);
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw errors.error(400, ErrorMessages.TOOL_SCHEMA_PARSE_FAILED, "reason", ex.getMessage());
        }
    }

    /**
     * 校验请求体模板。
     *
     * <p>模板本身含 {@code {{name}}} 占位符，不是合法 JSON 字面量，因此先把占位符替换成
     * {@code null} 再做结构校验：只要求「整体是一个 JSON 对象」，具体字段由注册表声明。
     */
    private String validateTemplateJson(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String template = raw.trim();
        String probe = template.replaceAll("\\{\\{[A-Za-z0-9_]+}}", "null");
        try {
            JsonNode node = objectMapper.readTree(probe);
            if (!node.isObject()) {
                throw errors.error(400, ErrorMessages.TOOL_TEMPLATE_NOT_OBJECT);
            }
            return template;
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw errors.error(400, ErrorMessages.TOOL_TEMPLATE_PARSE_FAILED, "reason", ex.getMessage());
        }
    }

    private static String trimToNull(String val) {
        if (val == null || val.isBlank()) {
            return null;
        }
        return val.trim();
    }

    /**
     * 风险等级白名单来自 {@code ai-agent.tool-governance.allowed-tool-risk-levels}，
     * 与一致性检查共用同一份配置，避免写入校验与审计口径各说各话。
     */
    private boolean isAllowedRisk(String risk) {
        List<String> allowed = properties.getToolGovernance() == null
                ? null : properties.getToolGovernance().getAllowedToolRiskLevels();
        if (allowed == null || allowed.isEmpty()) {
            return true;
        }
        return allowed.stream().anyMatch(level -> level != null && level.trim().equalsIgnoreCase(risk));
    }

    private AiToolRegistry overlayDescription(AiToolRegistry tool, long tenantId) {
        if (tool == null || contentVersionService == null) {
            return tool;
        }
        tool.setDescription(contentVersionService.resolve(tenantId,
                ContentVersionService.TYPE_TOOL_DESCRIPTION, tool.getCode(), tool.getDescription()));
        return tool;
    }

    private void syncDescription(long tenantId, AiToolRegistry tool) {
        if (contentVersionService == null) {
            return;
        }
        contentVersionService.syncPublishedBody(tenantId, ContentVersionService.TYPE_TOOL_DESCRIPTION,
                tool.getCode(), tool.getDescription(), TenantContext.require().username());
    }
}
