package com.aidemo.api.agent.service;

import com.aidemo.api.agent.config.AiAgentProperties;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ContentTemplateProviderTest {

    private static final long TENANT = 1L;

    @Test
    void answerTemplatesShouldOverlayOnlyPublishedKeys() {
        AiAgentProperties properties = new AiAgentProperties();
        properties.getAnswerTemplates().setCountAnswer("yaml-count");
        properties.getAnswerTemplates().setUsersModuleRow("yaml-row");
        ContentVersionService versions = mock(ContentVersionService.class);
        when(versions.publishedMap(TENANT, ContentVersionService.TYPE_ANSWER_TEMPLATE))
                .thenReturn(Map.of("count-answer", "db-count"));

        AiAgentProperties.AnswerTemplates effective =
                new AnswerTemplateProvider(properties, versions).get(TENANT);

        assertEquals("db-count", effective.getCountAnswer());
        assertEquals("yaml-row", effective.getUsersModuleRow());
    }

    @Test
    void messagesShouldOverlayMessagesFeedbackAndErrorsIndependently() {
        AiAgentProperties properties = new AiAgentProperties();
        properties.getMessages().setCancelled("yaml-cancelled");
        properties.getMessages().setRunFailed("yaml-run-failed");
        properties.getFeedback().setRepeatDelegation("yaml-repeat");
        properties.getErrorMessages().setRunNotFound("yaml-error");
        ContentVersionService versions = mock(ContentVersionService.class);
        when(versions.publishedMap(TENANT, ContentVersionService.TYPE_MESSAGE)).thenReturn(Map.of(
                "messages.cancelled", "db-cancelled",
                "feedback.repeatDelegation", "db-repeat",
                "error.run-not-found", "db-error"));

        MessageTemplateProvider provider = new MessageTemplateProvider(properties, versions);

        assertEquals("db-cancelled", provider.messages(TENANT).getCancelled());
        assertEquals("yaml-run-failed", provider.messages(TENANT).getRunFailed());
        assertEquals("db-repeat", provider.feedback(TENANT).getRepeatDelegation());
        assertEquals("db-error", provider.errorMessages(TENANT).get("run-not-found"));
    }

    @Test
    void errorMessagesShouldUseProviderOverlay() {
        AiAgentProperties properties = new AiAgentProperties();
        properties.getErrorMessages().setRunNotFound("yaml-error");
        ContentVersionService versions = mock(ContentVersionService.class);
        when(versions.publishedMap(TENANT, ContentVersionService.TYPE_MESSAGE))
                .thenReturn(Map.of("error.run-not-found", "db-error"));
        MessageTemplateProvider provider = new MessageTemplateProvider(properties, versions);
        AgentErrorMessages errors = new AgentErrorMessages(properties, provider);

        assertEquals("db-error", errors.message("run-not-found"));
    }

    @Test
    void missingPublishedContentShouldKeepConfigurationBehavior() {
        AiAgentProperties properties = new AiAgentProperties();
        properties.getAnswerTemplates().setCountAnswer("yaml-count");
        ContentVersionService versions = mock(ContentVersionService.class);
        when(versions.publishedMap(TENANT, ContentVersionService.TYPE_ANSWER_TEMPLATE))
                .thenReturn(Map.of());

        AiAgentProperties.AnswerTemplates effective =
                new AnswerTemplateProvider(properties, versions).get(TENANT);

        assertEquals("yaml-count", effective.getCountAnswer());
    }
}
