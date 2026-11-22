//@AI-GEN:2026-10-14 [NEW] by [GLM] CHB
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S1450：service 字段仅单用例使用，改方法内局部变量
package com.aidemo.api.warehouse.service.impl;

import com.aidemo.api.warehouse.config.DorisConfig;
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetTableMapper;
import com.aidemo.api.warehouse.service.DataIntelligenceService;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class AiConfigGenerationServiceImplTest {

    @Mock
    private ChatClient chatClient;
    @Mock
    private DwDatasetTableMapper tableMapper;
    @Mock
    private DwDatasetFieldMapper fieldMapper;
    @Mock
    private DataIntelligenceService dataIntelligenceService;
    @Mock
    private DatasetFieldSyncService datasetFieldSyncService;
    @Mock
    private DorisConfig dorisConfig;

    @Test
    void shouldFailAiGenerationClearlyBeforeAccessingDatasetWhenCredentialMissing() {
        AiConfigGenerationServiceImpl service = new AiConfigGenerationServiceImpl(chatClient, tableMapper, fieldMapper,
                dataIntelligenceService, datasetFieldSyncService, dorisConfig,
                new ObjectMapper());
        ReflectionTestUtils.setField(service, "openAiApiKey", "disabled");

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.generateConfig(1L, ""));

        assertTrue(exception.getMessage().contains("SPRING_AI_OPENAI_API_KEY"));
        verifyNoInteractions(tableMapper, fieldMapper, datasetFieldSyncService, chatClient);
    }
}
