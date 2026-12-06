package com.aidemo.api.agent;

import com.aidemo.api.agent.service.SkillManageService;
import com.aidemo.api.agent.service.AgentErrorMessages;
import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SkillManageServiceTest {

    private final SkillManageService service =
            new SkillManageService(null, null, new AgentErrorMessages(new AiAgentProperties()), null);

    @Test
    void shouldParseStandardSkillMdSuccessfully() {
        String md = """
                ---
                code: incident-triage
                name: 故障排查指南
                description: 排查线上告警时触发
                tools: [monitor_alert_query, ontology_class_list]
                ---
                # 操作步骤
                1. 先查告警
                2. 再核对本体
                """;
        SkillManageService.ParsedSkillMd parsed = service.parseSkillMd(md);
        assertEquals("incident-triage", parsed.code());
        assertEquals("故障排查指南", parsed.name());
        assertEquals("排查线上告警时触发", parsed.description());
        assertEquals(List.of("monitor_alert_query", "ontology_class_list"), parsed.tools());
    }

    @Test
    void shouldRejectInvalidSkillMdWithoutFrontmatter() {
        assertThrows(BusinessException.class, () -> service.parseSkillMd("# No frontmatter"));
        assertThrows(BusinessException.class, () -> service.parseSkillMd("---\nname: only-name\n---\nbody"));
    }
}
