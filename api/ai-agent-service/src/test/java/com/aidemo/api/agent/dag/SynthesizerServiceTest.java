package com.aidemo.api.agent.dag;

import com.aidemo.api.agent.client.AiGatewayClient;
import com.aidemo.api.agent.config.AiAgentProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SynthesizerServiceTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Mock
    private AiGatewayClient aiGatewayClient;

    @Test
    void synthesizerPromptShouldEnforceThreeRulesAndOmitRawEntityIds() {
        AiAgentProperties props = new AiAgentProperties();
        props.getDag().setSynthesizerSystemPrompt(
                "1. 以数仓实时事实为准并提示文档可能已过期；2. 若 truncated=true 必须说明上限；3. 保留 [KB-1]/[DW-1] 角标。");
        SynthesizerService service = new SynthesizerService(aiGatewayClient, new EvidenceAligner(), props, JSON);

        when(aiGatewayClient.chat(anyLong(), anyString(), anyString(), any(), anyString(), anyString(), any()))
                .thenReturn(new AiGatewayClient.ChatResult("m1", "结论[KB-1][DW-1]", 50, 20));

        ObjectNode dwPayload = JSON.createObjectNode();
        dwPayload.putArray("rows").addObject().put("sku_id", "SECRET-SKU-999").put("stock", 10);

        List<AgentEvidence> evidences = List.of(
                new AgentEvidence("step1", AgentEvidence.SourceType.KNOWLEDGE_BASE,
                        "召回 1 个商品主键（已触发上限截断）", JSON.createObjectNode(),
                        List.of(new AgentEvidence.CitationRef("WIKI", "11", "Wi-Fi 手机指南", List.of())),
                        new AgentEvidence.ExtractedEntities("Product", "PRIMARY_KEY",
                                List.of("SECRET-SKU-999"), true, true, 1)),
                new AgentEvidence("step2", AgentEvidence.SourceType.DATA_WAREHOUSE,
                        "命中 1 行库存合计 10", dwPayload,
                        List.of(new AgentEvidence.CitationRef("DATASET", "ds:10", "Product", List.of())),
                        null)
        );

        SynthesizerService.SynthesizedAnswer answer = service.synthesize(1L, "trace-1", "带 Wi-Fi 手机库存", evidences);

        ArgumentCaptor<String> sysCap = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> userCap = ArgumentCaptor.forClass(String.class);
        verify(aiGatewayClient).chat(anyLong(), anyString(), anyString(), any(), sysCap.capture(), userCap.capture(), any());

        String sysPrompt = sysCap.getValue();
        String userPrompt = userCap.getValue();
        assertTrue(sysPrompt.contains("以数仓实时事实为准"));
        assertTrue(sysPrompt.contains("truncated=true"));
        assertTrue(sysPrompt.contains("[KB-1]"));
        assertTrue(userPrompt.contains("truncated=true"));
        assertFalse(userPrompt.contains("SECRET-SKU-999"), "大批量 entity_ids 严禁拼接进 LLM prompt");
        assertFalse(userPrompt.contains("ds:10"), "内部数据集 ID 严禁拼接进 LLM prompt");

        assertEquals(2, answer.citations().size());
        assertEquals("[KB-1]", answer.citations().get(0).badge());
        assertEquals("", answer.citations().get(0).refId());
        assertEquals("Wi-Fi 手机指南", answer.citations().get(0).title());
        assertEquals("[DW-1]", answer.citations().get(1).badge());
        assertEquals("", answer.citations().get(1).refId());
        assertEquals("Product", answer.citations().get(1).title());
        assertEquals(1, answer.rawPayloadsByTrack().get("KNOWLEDGE_BASE").size());
        assertEquals(1, answer.rawPayloadsByTrack().get("DATA_WAREHOUSE").size());
        assertTrue(answer.alignedView().chained());
        assertEquals(1, answer.alignedView().alignedCount());
    }

    @Test
    void synthesizerPromptShouldForbidKbExpiredNoticeWhenNoKbEvidence() {
        AiAgentProperties props = new AiAgentProperties();
        props.getDag().setSynthesizerSystemPrompt("1. 以数仓为准。");
        SynthesizerService service = new SynthesizerService(aiGatewayClient, new EvidenceAligner(), props, JSON);

        when(aiGatewayClient.chat(anyLong(), anyString(), anyString(), any(), anyString(), anyString(), any()))
                .thenReturn(new AiGatewayClient.ChatResult("m1", "结论[DW-1]", 30, 10));

        ObjectNode dwPayload = JSON.createObjectNode();
        dwPayload.putArray("rows").addObject().put("op_fail_rate", 1.83);
        List<AgentEvidence> dwOnly = List.of(
                new AgentEvidence("step1", AgentEvidence.SourceType.DATA_WAREHOUSE,
                        "rows=1, data=[{\"op_fail_rate\":1.83}]", dwPayload,
                        List.of(new AgentEvidence.CitationRef("SEMANTIC", "mql", "Semantic MQL", List.of())),
                        null)
        );
        service.synthesize(1L, "trace-2", "今日操作日志失败比例", dwOnly);

        ArgumentCaptor<String> sysCap = ArgumentCaptor.forClass(String.class);
        verify(aiGatewayClient).chat(anyLong(), anyString(), anyString(), any(), sysCap.capture(), anyString(), any());
        assertTrue(sysCap.getValue().contains("严禁在回复中提及或提醒“知识库文档可能已过期”"));
    }
}
