package com.aidemo.api.agent;

import com.aidemo.api.agent.dto.QueryRewriteResult;
import com.aidemo.api.agent.dto.QueryRewriteResult.DomainIntent;
import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.service.AgentQueryRewriteService;
import com.aidemo.api.agent.service.IntentEvalService;
import com.aidemo.api.agent.service.IntentEvalService.CaseResult;
import com.aidemo.api.agent.service.IntentEvalService.ConfusionRow;
import com.aidemo.api.agent.service.IntentEvalService.EvalCase;
import com.aidemo.api.agent.service.IntentEvalService.EvalRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IntentEvalServiceTest {

    @Mock
    private AgentQueryRewriteService rewriteService;

    private IntentEvalService evalService;

    @BeforeEach
    void setUp() {
        AiAgentProperties properties = new AiAgentProperties();
        properties.getIntent().setRewriteModelAliases(new ArrayList<>(List.of("configured-model")));
        evalService = new IntentEvalService(rewriteService, properties);
    }

    @Test
    @DisplayName("全部命中的用例产出 100% 准确率，且没有失败明细")
    void allMatchingCasesProduceFullAccuracy() {
        when(rewriteService.rewriteWithAliases(anyString(), anyList(), anyString(), anyLong(), anyString(), anyList()))
                .thenReturn(result("ADMIN_OPS", 0.91, false, List.of()));

        IntentEvalService.EvalReport report = evalService.run(new EvalRequest(
                List.of("m1"), List.of(
                new EvalCase("c1", "停用张三的账号", List.of(), "ADMIN_OPS", false, null),
                new EvalCase("c2", "把李四的权限收回", List.of(), "ADMIN_OPS", null, null))), 1L);

        assertEquals(2, report.total());
        assertEquals(2, report.passed());
        assertEquals(100.0, report.accuracy());
        assertTrue(report.failures().isEmpty());
    }

    @Test
    @DisplayName("意图不符进入失败明细与混淆矩阵")
    void intentMismatchShowsInConfusionAndFailures() {
        when(rewriteService.rewriteWithAliases(anyString(), anyList(), anyString(), anyLong(), anyString(), anyList()))
                .thenReturn(result("AMBIGUOUS", 0.4, true, List.of("A", "B")));

        IntentEvalService.EvalReport report = evalService.run(new EvalRequest(
                List.of("m1"), List.of(
                new EvalCase("c1", "帮我弄一下这个用户", List.of(), "ADMIN_OPS", null, null))), 1L);

        assertEquals(0, report.passed());
        assertEquals(1, report.failures().size());
        CaseResult failure = report.failures().get(0);
        assertEquals("ADMIN_OPS", failure.expectedIntent());
        assertEquals("AMBIGUOUS", failure.actualIntent());
        assertTrue(failure.reasons().contains("INTENT_MISMATCH"));

        List<ConfusionRow> rows = report.confusion();
        assertEquals(1, rows.size());
        assertEquals("ADMIN_OPS", rows.get(0).expected());
        assertEquals("AMBIGUOUS", rows.get(0).actual());
    }

    @Test
    @DisplayName("声明了 ambiguous 与重写片段时按声明逐项判定")
    void declaredAmbiguousAndRewriteTokensAreChecked() {
        when(rewriteService.rewriteWithAliases(anyString(), anyList(), anyString(), anyLong(), anyString(), anyList()))
                .thenReturn(result("KB_QA", 0.8, false, List.of()));

        IntentEvalService.EvalReport report = evalService.run(new EvalRequest(
                List.of("m1"), List.of(
                new EvalCase("c1", "他的审批规范", List.of("张三是研发"), "KB_QA", true,
                        List.of("张三", "审批")))), 1L);

        CaseResult failure = report.failures().get(0);
        assertTrue(failure.reasons().contains("AMBIGUOUS_MISMATCH"));
        assertTrue(failure.reasons().contains("REWRITE_MISSING:张三"));
        assertTrue(failure.reasons().contains("REWRITE_MISSING:审批"));
    }

    @Test
    @DisplayName("模型异常记录为失败用例而不是整批中断")
    void exceptionBecomesFailedCase() {
        when(rewriteService.rewriteWithAliases(anyString(), anyList(), eq("bad"), anyLong(), anyString(), anyList()))
                .thenThrow(new IllegalStateException("gateway down"));
        when(rewriteService.rewriteWithAliases(anyString(), anyList(), eq("ok"), anyLong(), anyString(), anyList()))
                .thenReturn(result("KB_QA", 0.9, false, List.of()));

        IntentEvalService.EvalReport report = evalService.run(new EvalRequest(
                List.of("m1"), List.of(
                new EvalCase("c1", "bad", List.of(), "KB_QA", null, null),
                new EvalCase("c2", "ok", List.of(), "KB_QA", null, null))), 1L);

        assertEquals(2, report.total());
        assertEquals(1, report.passed());
        assertFalse(report.failures().isEmpty());
        assertTrue(report.failures().get(0).reasons().get(0).startsWith("EXCEPTION:"));
    }

    @Test
    @DisplayName("空用例与超上限用例被拒绝，避免空跑和打爆网关")
    void emptyAndOversizedRequestsAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> evalService.run(new EvalRequest(List.of("m1"), List.of()), 1L));

        List<EvalCase> tooMany = new ArrayList<>();
        for (int i = 0; i <= IntentEvalService.MAX_CASES; i++) {
            tooMany.add(new EvalCase("c" + i, "q", List.of(), null, null, null));
        }
        assertThrows(IllegalArgumentException.class,
                () -> evalService.run(new EvalRequest(List.of("m1"), tooMany), 1L));
    }

    @Test
    @DisplayName("别名去空去重并保持顺序；未指定时回落到服务端配置的降级链")
    void aliasesAreNormalized() {
        when(rewriteService.rewriteWithAliases(anyString(), anyList(), any(), anyLong(), anyString(), anyList()))
                .thenReturn(result("CHITCHAT", 0.9, false, List.of()));

        IntentEvalService.EvalReport report = evalService.run(new EvalRequest(
                Arrays.asList(" a ", "", "a", null, "b"), List.of(
                new EvalCase("c1", "q", List.of(), "CHITCHAT", null, null))), 1L);

        assertEquals(List.of("a", "b"), report.modelAliases());

        IntentEvalService.EvalReport fallback = evalService.run(new EvalRequest(
                List.of(), List.of(
                new EvalCase("c2", "q", List.of(), "CHITCHAT", null, null))), 1L);
        assertEquals(List.of("configured-model"), fallback.modelAliases(),
                "未指定别名时必须回落到 ai-agent.intent.rewrite-model-aliases，评测才与线上同源");
    }

    private static QueryRewriteResult result(String intent, double confidence, boolean ambiguous,
                                             List<String> candidates) {
        return new QueryRewriteResult("rewritten", DomainIntent.valueOf(intent), confidence, ambiguous, candidates);
    }
}
