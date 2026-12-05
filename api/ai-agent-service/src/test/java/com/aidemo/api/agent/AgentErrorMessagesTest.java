package com.aidemo.api.agent;

import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.service.AgentErrorMessages;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 接口层错误文案：错误码由调用点固定，措辞全部来自 {@code ai-agent.error-messages.*}。
 */
class AgentErrorMessagesTest {

    @Test
    void rendersConfiguredTemplateWithRuntimeFacts() {
        AiAgentProperties props = new AiAgentProperties();
        props.getErrorMessages().setToolNotPermitted("无权使用工具 {tool}");
        AgentErrorMessages errors = new AgentErrorMessages(props);

        BusinessException ex = errors.error(403, AiAgentProperties.ErrorMessages.TOOL_NOT_PERMITTED,
                "tool", "dw_dataset_query");

        assertEquals(403, ex.getCode());
        assertEquals("无权使用工具 dw_dataset_query", ex.getMessage());
    }

    @Test
    void changingTemplateChangesMessageButKeepsCode() {
        AiAgentProperties props = new AiAgentProperties();
        props.getErrorMessages().setRunNotFound("找不到这次运行");
        AgentErrorMessages errors = new AgentErrorMessages(props);

        BusinessException ex = errors.error(404, AiAgentProperties.ErrorMessages.RUN_NOT_FOUND);

        assertEquals(404, ex.getCode());
        assertEquals("找不到这次运行", ex.getMessage());
    }

    @Test
    void missingKeyFallsBackToKeyNameInsteadOfFailing() {
        AiAgentProperties props = new AiAgentProperties();
        props.getErrorMessages().setRunNotFound("  ");
        AgentErrorMessages errors = new AgentErrorMessages(props);

        assertEquals(AiAgentProperties.ErrorMessages.RUN_NOT_FOUND,
                errors.message(AiAgentProperties.ErrorMessages.RUN_NOT_FOUND));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> {
                    throw errors.error(404, AiAgentProperties.ErrorMessages.RUN_NOT_FOUND);
                });
        assertFalse(ex.getMessage().isBlank());
    }

    @Test
    void rendersMultiplePlaceholdersIndependently() {
        AiAgentProperties props = new AiAgentProperties();
        props.getErrorMessages().setDownstreamToolFailed("{tool} 调用失败：{reason}");
        AgentErrorMessages errors = new AgentErrorMessages(props);

        assertEquals("dw_dataset_query 调用失败：超时",
                errors.message(AiAgentProperties.ErrorMessages.DOWNSTREAM_TOOL_FAILED,
                        "tool", "dw_dataset_query", "reason", "超时"));
    }
}
