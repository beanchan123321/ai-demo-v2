package com.aidemo.api.agent;

import com.aidemo.api.agent.client.OntologyActionCatalogClient;
import com.aidemo.api.agent.client.OntologyActionCatalogClient.ActionSnapshot;
import com.aidemo.api.agent.config.AgentPropertiesFixture;
import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.entity.AiToolRegistry;
import com.aidemo.api.agent.mapper.AiSkillMapper;
import com.aidemo.api.agent.mapper.AiToolRegistryMapper;
import com.aidemo.api.agent.service.ToolGovernanceConsistencyService;
import com.aidemo.api.agent.service.ToolGovernanceConsistencyService.AlignResult;
import com.aidemo.api.agent.service.ToolGovernanceConsistencyService.Finding;
import com.aidemo.api.agent.service.ToolGovernanceConsistencyService.GovernanceReport;
import com.aidemo.api.agent.service.ToolGovernanceConsistencyService.SkillSnapshot;
import com.aidemo.common.id.SnowflakeIdGenerator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 治理一致性比对与对齐的行为回归。
 *
 * <p>断言只依赖「动作事实 + 注册表事实 + 配置词表」，不引用任何业务动作编码，
 * 这样新增业务动作时规则不需要跟着改测试。
 */
@ExtendWith(MockitoExtension.class)
class ToolGovernanceConsistencyServiceTest {

    @Mock
    private AiToolRegistryMapper toolMapper;

    @Mock
    private AiSkillMapper skillMapper;

    @Mock
    private OntologyActionCatalogClient actionCatalogClient;

    private AiAgentProperties properties;
    private ToolGovernanceConsistencyService service;

    @BeforeEach
    void setUp() {
        // 风险等价词表与允许等级属于配置事实：按真实 application.yaml 装配
        properties = AgentPropertiesFixture.fromApplicationYaml();
        service = new ToolGovernanceConsistencyService(toolMapper, skillMapper, actionCatalogClient,
                new SnowflakeIdGenerator(1, 1), properties);
    }

    @Test
    @DisplayName("LOW 与 READ 按配置词表等价，不产生假差异")
    void compare_lowEqualsReadThroughConfiguredEquivalents() {
        GovernanceReport report = service.compare(
                List.of(action("T1", "TOOL", "tool_a", "LOW", "perm:a")),
                List.of(tool(1L, "tool_a", "READ", "perm:a")),
                List.of(),
                properties.getToolGovernance());

        assertTrue(report.consistent());
        assertTrue(report.findings().isEmpty());
        assertEquals(1, report.comparedActions());
    }

    @Test
    @DisplayName("换一份等价词表，同一个 LOW 动作会被判定为与 READ 不同")
    void compare_equivalentsComeFromConfiguration() {
        AiAgentProperties.Governance governance = new AiAgentProperties.Governance();
        governance.setRiskLevelEquivalents(Map.of());

        GovernanceReport report = service.compare(
                List.of(action("T1", "TOOL", "tool_a", "LOW", "perm:a")),
                List.of(tool(1L, "tool_a", "READ", "perm:a")),
                List.of(),
                governance);

        assertFalse(report.consistent());
        assertEquals(ToolGovernanceConsistencyService.FINDING_RISK_MISMATCH, report.findings().get(0).kind());
    }

    @Test
    @DisplayName("风险等级不一致被逐条列出")
    void compare_riskMismatchReported() {
        GovernanceReport report = service.compare(
                List.of(action("T1", "TOOL", "tool_a", "HIGH", "perm:a")),
                List.of(tool(1L, "tool_a", "MEDIUM", "perm:a")),
                List.of(),
                properties.getToolGovernance());

        assertFalse(report.consistent());
        Finding finding = report.findings().get(0);
        assertEquals(ToolGovernanceConsistencyService.FINDING_RISK_MISMATCH, finding.kind());
        assertEquals("HIGH", finding.actionValue());
        assertEquals("MEDIUM", finding.toolValue());
    }

    @Test
    @DisplayName("权限码不一致被逐条列出")
    void compare_permMismatchReported() {
        GovernanceReport report = service.compare(
                List.of(action("T1", "TOOL", "tool_a", "LOW", "perm:a")),
                List.of(tool(1L, "tool_a", "READ", null)),
                List.of(),
                properties.getToolGovernance());

        assertFalse(report.consistent());
        assertEquals(ToolGovernanceConsistencyService.FINDING_PERM_MISMATCH, report.findings().get(0).kind());
    }

    @Test
    @DisplayName("动作引用的工具没有注册行时报告缺失")
    void compare_missingRegistryRowReported() {
        GovernanceReport report = service.compare(
                List.of(action("T1", "TOOL", "tool_missing", "LOW", "perm:a")),
                List.of(),
                List.of(),
                properties.getToolGovernance());

        assertFalse(report.consistent());
        assertEquals(ToolGovernanceConsistencyService.FINDING_REGISTRY_MISSING, report.findings().get(0).kind());
    }

    @Test
    @DisplayName("工具侧风险等级不在允许词表内时报告非法，而不是当成差异")
    void compare_invalidToolRiskLevelReported() {
        GovernanceReport report = service.compare(
                List.of(action("T1", "TOOL", "tool_a", "LOW", "perm:a")),
                List.of(tool(1L, "tool_a", "LEGACY", "perm:a")),
                List.of(),
                properties.getToolGovernance());

        assertFalse(report.consistent());
        assertEquals(ToolGovernanceConsistencyService.FINDING_RISK_LEVEL_INVALID, report.findings().get(0).kind());
    }

    @Test
    @DisplayName("SKILL 动作：技能已发布且绑定分派工具时无发现")
    void compare_skillReadyPasses() {
        String dispatchTool = properties.getToolGovernance().getSkillDispatchTool();
        GovernanceReport report = service.compare(
                List.of(action("S1", "SKILL", "some-skill", "LOW", null)),
                List.of(),
                List.of(skill("some-skill", "PUBLISHED", List.of(dispatchTool))),
                properties.getToolGovernance());

        assertTrue(report.consistent(), report.findings().toString());
        assertEquals(1, report.comparedActions());
    }

    @Test
    @DisplayName("SKILL 动作：技能不存在时报告 SKILL_MISSING")
    void compare_skillMissingReported() {
        GovernanceReport report = service.compare(
                List.of(action("S1", "SKILL", "some-skill", "LOW", null)),
                List.of(),
                List.of(),
                properties.getToolGovernance());

        assertFalse(report.consistent());
        Finding finding = report.findings().get(0);
        assertEquals(ToolGovernanceConsistencyService.FINDING_SKILL_MISSING, finding.kind());
        assertEquals("some-skill", finding.code());
    }

    @Test
    @DisplayName("SKILL 动作：技能未发布时报告 SKILL_NOT_PUBLISHED，并短路后续检查")
    void compare_skillNotPublishedReported() {
        GovernanceReport report = service.compare(
                List.of(action("S1", "SKILL", "some-skill", "LOW", null)),
                List.of(),
                List.of(skill("some-skill", "DRAFT", List.of())),
                properties.getToolGovernance());

        assertFalse(report.consistent());
        assertEquals(1, report.findings().size());
        Finding finding = report.findings().get(0);
        assertEquals(ToolGovernanceConsistencyService.FINDING_SKILL_NOT_PUBLISHED, finding.kind());
        assertEquals("DRAFT", finding.toolValue());
    }

    @Test
    @DisplayName("SKILL 动作：技能未绑定分派工具时报告 SKILL_DISPATCH_MISSING")
    void compare_skillDispatchMissingReported() {
        String dispatchTool = properties.getToolGovernance().getSkillDispatchTool();
        GovernanceReport report = service.compare(
                List.of(action("S1", "SKILL", "some-skill", "LOW", null)),
                List.of(),
                List.of(skill("some-skill", "PUBLISHED", List.of("other_tool"))),
                properties.getToolGovernance());

        assertFalse(report.consistent());
        Finding finding = report.findings().get(0);
        assertEquals(ToolGovernanceConsistencyService.FINDING_SKILL_DISPATCH_MISSING, finding.kind());
        assertEquals(dispatchTool, finding.toolValue());
    }

    @Test
    @DisplayName("分派工具编码来自配置：换一份配置，判定随之改变")
    void compare_skillDispatchToolComesFromConfiguration() {
        AiAgentProperties.Governance governance = new AiAgentProperties.Governance();
        governance.setSkillDispatchTool("custom_dispatch");

        GovernanceReport report = service.compare(
                List.of(action("S1", "SKILL", "some-skill", "LOW", null)),
                List.of(),
                List.of(skill("some-skill", "PUBLISHED", List.of("custom_dispatch"))),
                governance);

        assertTrue(report.consistent(), report.findings().toString());
    }

    @Test
    @DisplayName("对齐把风险与权限写回本体口径，并对齐后报告一致")
    void align_updatesRiskAndPerm() {
        when(actionCatalogClient.listActions(any())).thenReturn(
                List.of(action("T1", "TOOL", "tool_a", "HIGH", "perm:a")));
        when(toolMapper.list(null, null, null)).thenReturn(
                List.of(tool(1L, "tool_a", "MEDIUM", null)),
                List.of(tool(1L, "tool_a", "HIGH", "perm:a")));

        AlignResult result = service.align(com.aidemo.api.agent.config.TenantContext.require());

        assertEquals(1, result.updated());
        assertEquals(0, result.inserted());
        assertEquals(2, result.changes().size());
        verify(toolMapper).updateGovernanceMetadata(1L, "HIGH", "perm:a");
        assertTrue(result.report().consistent());
    }

    @Test
    @DisplayName("缺失注册行按动作自带端点补停用占位行")
    void align_insertsDisabledPlaceholder() {
        when(actionCatalogClient.listActions(any())).thenReturn(
                List.of(action("T1", "TOOL", "tool_new", "LOW", "perm:a")));
        when(toolMapper.list(null, null, null)).thenReturn(
                List.of(),
                List.of(tool(9L, "tool_new", "READ", "perm:a")));

        AlignResult result = service.align(com.aidemo.api.agent.config.TenantContext.require());

        ArgumentCaptor<AiToolRegistry> captor = ArgumentCaptor.forClass(AiToolRegistry.class);
        verify(toolMapper).insertRestTool(captor.capture());
        AiToolRegistry inserted = captor.getValue();
        assertEquals("tool_new", inserted.getCode());
        assertEquals("READ", inserted.getRiskLevel());
        assertEquals("perm:a", inserted.getRequiredPerm());
        assertFalse(inserted.getEnabled());
        assertEquals(1, result.inserted());
        assertTrue(result.report().consistent());
    }

    @Test
    @DisplayName("动作缺少目标端点时不补行，差异保留在报告中")
    void align_skipsIncompleteTarget() {
        when(actionCatalogClient.listActions(any())).thenReturn(
                List.of(new ActionSnapshot("T1", "动作", "描述", "TOOL", "tool_x",
                        null, null, null, null, "LOW", "perm:a", true)));
        when(toolMapper.list(null, null, null)).thenReturn(List.of(), List.of());

        AlignResult result = service.align(com.aidemo.api.agent.config.TenantContext.require());

        verify(toolMapper, never()).insertRestTool(any());
        assertEquals(0, result.inserted());
        assertEquals("SKIPPED_INCOMPLETE_TARGET", result.changes().get(0).to());
        assertFalse(result.report().consistent());
    }

    @Test
    @DisplayName("动作风险无法映射到工具词表时不猜测，跳过并保留报告差异")
    void align_skipsUnmappedRisk() {
        when(actionCatalogClient.listActions(any())).thenReturn(
                List.of(action("T1", "TOOL", "tool_a", "EXTREME", "perm:a")));
        when(toolMapper.list(null, null, null)).thenReturn(
                List.of(tool(1L, "tool_a", "READ", "perm:a")));

        AlignResult result = service.align(com.aidemo.api.agent.config.TenantContext.require());

        verify(toolMapper, never()).updateGovernanceMetadata(anyLong(), any(), any());
        assertEquals("SKIPPED_UNMAPPED", result.changes().get(0).to());
        assertFalse(result.report().consistent());
    }

    @Test
    @DisplayName("动作目录不可达时不写入，并明确报告不可用")
    void align_catalogUnavailable_doesNotWrite() {
        when(actionCatalogClient.listActions(any())).thenReturn(null);
        when(toolMapper.list(null, null, null)).thenReturn(List.of(tool(1L, "tool_a", "READ", "perm:a")));

        AlignResult result = service.align(com.aidemo.api.agent.config.TenantContext.require());

        verify(toolMapper, never()).updateGovernanceMetadata(anyLong(), any(), any());
        verify(toolMapper, never()).insertRestTool(any());
        assertEquals(ToolGovernanceConsistencyService.UNAVAILABLE_ACTION_CATALOG,
                result.report().unavailableReason());
        assertTrue(result.report().findings().isEmpty());
        assertTrue(result.changes().isEmpty());
    }

    private static ActionSnapshot action(String actionCode, String targetType, String targetCode,
                                         String risk, String perm) {
        return new ActionSnapshot(actionCode, "动作" + actionCode, "描述", targetType, targetCode,
                "admin-api", "POST", "/api/admin/demo", "Demo", risk, perm, true);
    }

    private static AiToolRegistry tool(long id, String code, String risk, String perm) {
        AiToolRegistry tool = new AiToolRegistry();
        tool.setId(id);
        tool.setCode(code);
        tool.setRiskLevel(risk);
        tool.setRequiredPerm(perm);
        return tool;
    }

    private static SkillSnapshot skill(String code, String status, List<String> toolCodes) {
        return new SkillSnapshot(code, status, toolCodes);
    }
}
