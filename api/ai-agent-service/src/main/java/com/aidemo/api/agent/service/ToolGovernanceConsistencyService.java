package com.aidemo.api.agent.service;

import com.aidemo.api.agent.client.OntologyActionCatalogClient;
import com.aidemo.api.agent.client.OntologyActionCatalogClient.ActionSnapshot;
import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.api.agent.entity.AiToolRegistry;
import com.aidemo.api.agent.mapper.AiToolRegistryMapper;
import com.aidemo.common.id.SnowflakeIdGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 工具注册表与本体动作的治理元数据一致性比对。
 *
 * <p>比对口径全部由数据与配置决定：
 * <ul>
 *   <li>被比对的动作来自本体中枢的动作目录；</li>
 *   <li>被比对的工具来自 {@code ai_tool_registry}；</li>
 *   <li>风险词表的等价关系来自 {@code ai-agent.tool-governance.risk-level-equivalents}。</li>
 * </ul>
 * 这里不出现任何业务动作编码、权限码或数据集名称，新增业务只影响数据。
 *
 * <p>只比对 {@code targetType=TOOL} 的动作：SKILL 动作的目标是技能编码，不在工具注册表内。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ToolGovernanceConsistencyService {

    /** 动作引用的工具在注册表中不存在。 */
    public static final String FINDING_REGISTRY_MISSING = "REGISTRY_MISSING";
    /** 两侧风险等级（按等价词表归一后）不一致。 */
    public static final String FINDING_RISK_MISMATCH = "RISK_MISMATCH";
    /** 两侧权限码不一致。 */
    public static final String FINDING_PERM_MISMATCH = "PERM_MISMATCH";
    /** 工具侧风险等级不在允许词表内（数据非法，无法参与比对）。 */
    public static final String FINDING_RISK_LEVEL_INVALID = "RISK_LEVEL_INVALID";

    /** 动作目录不可用：无法得出「一致」的结论。 */
    public static final String UNAVAILABLE_ACTION_CATALOG = "ACTION_CATALOG_UNAVAILABLE";

    private final AiToolRegistryMapper toolMapper;
    private final OntologyActionCatalogClient actionCatalogClient;
    private final SnowflakeIdGenerator idGenerator;
    private final AiAgentProperties properties;

    public record Finding(String code, String kind, String actionValue, String toolValue) {
    }

    /** 一次对齐中的单字段变更；{@code from} 为空表示新增。 */
    public record Change(String code, String field, String from, String to) {
    }

    /** 对齐结果：变更明细 + 对齐后重新比对得到的报告。 */
    public record AlignResult(int updated, int inserted, List<Change> changes, GovernanceReport report) {
    }

    public record GovernanceReport(int actionCount,
                                   int toolCount,
                                   int comparedActions,
                                   boolean consistent,
                                   List<Finding> findings,
                                   String unavailableReason) {
    }

    /** 运行时报告：拉取两侧数据后比对；动作目录不可达时给出明确原因而不是「一致」。 */
    public GovernanceReport report(TenantContext.Ctx ctx) {
        List<AiToolRegistry> tools = toolMapper.list(null, null, null);
        List<ActionSnapshot> actions = actionCatalogClient.listActions(ctx);
        if (actions == null) {
            return unavailableReport(tools);
        }
        return compare(actions, tools, properties.getToolGovernance());
    }

    /**
     * 以本体动作目录为准，把工具注册行的风险等级与权限码对齐到动作事实。
     *
     * <p>只改治理元数据：端点、请求模板与启停状态保持注册表原值；缺失的注册行按动作自带的
     * 目标服务/方法/路径补一条停用占位行（{@code enabled=0}），用于追溯而不重新启用直连。
     * 动作目录不可达时不做任何写入。
     */
    @Transactional
    public AlignResult align(TenantContext.Ctx ctx) {
        List<AiToolRegistry> tools = toolMapper.list(null, null, null);
        List<ActionSnapshot> actions = actionCatalogClient.listActions(ctx);
        if (actions == null) {
            return new AlignResult(0, 0, List.of(), unavailableReport(tools));
        }
        AiAgentProperties.Governance governance = properties.getToolGovernance();
        Map<String, AiToolRegistry> toolByCode = new HashMap<>();
        for (AiToolRegistry tool : safeList(tools)) {
            if (tool != null && trim(tool.getCode()) != null) {
                toolByCode.put(trim(tool.getCode()), tool);
            }
        }
        List<Change> changes = new ArrayList<>();
        int updated = 0;
        int inserted = 0;
        for (ActionSnapshot action : safeList(actions)) {
            if (action == null || !"TOOL".equalsIgnoreCase(trim(action.targetType()))) {
                continue;
            }
            String code = trim(action.targetCode());
            if (code == null) {
                continue;
            }
            String desiredRisk = normalize(action.riskLevel(), governance);
            if (!isAllowedToolRisk(desiredRisk, governance)) {
                // 动作侧取值不在工具词表内：不猜测映射，交给报告暴露
                log.warn("动作风险等级不在工具词表内，跳过对齐: code={}, risk={}", code, action.riskLevel());
                changes.add(new Change(code, "riskLevel", trim(action.riskLevel()), "SKIPPED_UNMAPPED"));
                continue;
            }
            String desiredPerm = trim(action.requiredPerm());
            AiToolRegistry tool = toolByCode.get(code);
            if (tool == null) {
                if (insertPlaceholder(action, code, desiredRisk, desiredPerm)) {
                    inserted++;
                    changes.add(new Change(code, "registryRow", null, "INSERTED_DISABLED"));
                } else {
                    changes.add(new Change(code, "registryRow", null, "SKIPPED_INCOMPLETE_TARGET"));
                }
                continue;
            }
            String currentRisk = trim(tool.getRiskLevel());
            String currentPerm = trim(tool.getRequiredPerm());
            boolean riskChanged = !desiredRisk.equalsIgnoreCase(nullSafe(currentRisk));
            boolean permChanged = !nullSafe(desiredPerm).equals(nullSafe(currentPerm));
            if (!riskChanged && !permChanged) {
                continue;
            }
            toolMapper.updateGovernanceMetadata(tool.getId(), desiredRisk, desiredPerm);
            updated++;
            if (riskChanged) {
                changes.add(new Change(code, "riskLevel", currentRisk, desiredRisk));
            }
            if (permChanged) {
                changes.add(new Change(code, "requiredPerm", currentPerm, desiredPerm));
            }
        }
        List<AiToolRegistry> refreshed = toolMapper.list(null, null, null);
        return new AlignResult(updated, inserted, List.copyOf(changes), compare(actions, refreshed, governance));
    }

    /** 纯比对：不访问数据库或网络，便于按任意数据组合验证规则。 */
    public GovernanceReport compare(List<ActionSnapshot> actions,
                                    List<AiToolRegistry> tools,
                                    AiAgentProperties.Governance governance) {
        List<ActionSnapshot> safeActions = actions == null ? List.of() : actions;
        List<AiToolRegistry> safeTools = tools == null ? List.of() : tools;
        Map<String, AiToolRegistry> toolByCode = new HashMap<>();
        for (AiToolRegistry tool : safeTools) {
            if (tool != null && tool.getCode() != null) {
                toolByCode.put(tool.getCode().trim(), tool);
            }
        }
        List<Finding> findings = new ArrayList<>();
        int compared = 0;
        for (ActionSnapshot action : safeActions) {
            if (action == null || !"TOOL".equalsIgnoreCase(trim(action.targetType()))) {
                continue;
            }
            compared++;
            String code = trim(action.targetCode());
            AiToolRegistry tool = code == null ? null : toolByCode.get(code);
            if (tool == null) {
                findings.add(new Finding(code, FINDING_REGISTRY_MISSING, trim(action.riskLevel()), null));
                continue;
            }
            String toolRisk = trim(tool.getRiskLevel());
            if (!isAllowedToolRisk(toolRisk, governance)) {
                findings.add(new Finding(code, FINDING_RISK_LEVEL_INVALID, null, toolRisk));
            } else if (!normalize(action.riskLevel(), governance).equals(normalize(toolRisk, governance))) {
                findings.add(new Finding(code, FINDING_RISK_MISMATCH,
                        normalize(action.riskLevel(), governance), normalize(toolRisk, governance)));
            }
            String actionPerm = trim(action.requiredPerm());
            String toolPerm = trim(tool.getRequiredPerm());
            if (actionPerm != null && !actionPerm.equals(toolPerm)) {
                findings.add(new Finding(code, FINDING_PERM_MISMATCH, actionPerm, toolPerm));
            }
        }
        return new GovernanceReport(safeActions.size(), safeTools.size(), compared,
                findings.isEmpty(), List.copyOf(findings), null);
    }

    private GovernanceReport unavailableReport(List<AiToolRegistry> tools) {
        return new GovernanceReport(0, tools == null ? 0 : tools.size(), 0, false,
                List.of(), UNAVAILABLE_ACTION_CATALOG);
    }

    /**
     * 补齐缺失的注册行。动作缺少目标服务/方法/路径时无法形成有效注册行，返回 {@code false}；
     * 该动作会在随后的报告中以 {@link #FINDING_REGISTRY_MISSING} 暴露。
     */
    private boolean insertPlaceholder(ActionSnapshot action, String code, String risk, String perm) {
        String service = trim(action.targetService());
        String method = trim(action.httpMethod());
        String path = trim(action.endpointPath());
        if (service == null || method == null || path == null) {
            log.warn("动作缺少目标端点，无法补注册行: code={}, service={}, method={}, path={}",
                    code, service, method, path);
            return false;
        }
        AiToolRegistry entity = new AiToolRegistry();
        entity.setId(idGenerator.nextId());
        entity.setCode(code);
        entity.setName(trim(action.actionName()) == null ? code : trim(action.actionName()));
        entity.setDescription(trim(action.description()) == null ? "" : trim(action.description()));
        entity.setTargetService(service);
        entity.setHttpMethod(method.toUpperCase(Locale.ROOT));
        entity.setEndpointPath(path);
        entity.setInputSchemaJson("{\"type\":\"object\",\"properties\":{}}");
        entity.setRequestBodyTemplate(null);
        entity.setRiskLevel(risk);
        entity.setRequiredPerm(perm);
        entity.setOntologyClassCode(trim(action.classCode()));
        entity.setSourceType("REST");
        entity.setEnabled(false);
        toolMapper.insertRestTool(entity);
        log.info("补齐工具注册占位行（停用）: code={}, service={}, path={}", code, service, path);
        return true;
    }

    private static <T> List<T> safeList(List<T> values) {
        return values == null ? List.of() : values;
    }

    private static String nullSafe(String value) {
        return value == null ? "" : value;
    }

    private boolean isAllowedToolRisk(String riskLevel, AiAgentProperties.Governance governance) {
        List<String> allowed = governance == null ? null : governance.getAllowedToolRiskLevels();
        if (allowed == null || allowed.isEmpty()) {
            return riskLevel != null;
        }
        return allowed.stream().anyMatch(level -> level != null && level.trim().equalsIgnoreCase(riskLevel));
    }

    /** 按配置的等价词表把风险等级归一；未配置映射时只做大小写与空白归一。 */
    static String normalize(String riskLevel, AiAgentProperties.Governance governance) {
        String value = trim(riskLevel);
        if (value == null) {
            return "";
        }
        String upper = value.toUpperCase(Locale.ROOT);
        Map<String, String> equivalents = governance == null ? null : governance.getRiskLevelEquivalents();
        if (equivalents == null || equivalents.isEmpty()) {
            return upper;
        }
        for (Map.Entry<String, String> entry : equivalents.entrySet()) {
            if (entry.getKey() != null && entry.getKey().trim().equalsIgnoreCase(upper)) {
                String mapped = trim(entry.getValue());
                return mapped == null ? upper : mapped.toUpperCase(Locale.ROOT);
            }
        }
        return upper;
    }

    private static String trim(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
