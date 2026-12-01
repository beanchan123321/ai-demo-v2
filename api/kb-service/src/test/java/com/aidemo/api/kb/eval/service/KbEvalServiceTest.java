package com.aidemo.api.kb.eval.service;

import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.service.KbBaseService;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.eval.entity.KbEvalCase;
import com.aidemo.api.kb.eval.entity.KbEvalRun;
import com.aidemo.api.kb.eval.mapper.KbEvalMapper;
import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import com.aidemo.api.kb.retrieval.pipeline.KbRetrievalService;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KbEvalServiceTest {

    @Mock private KbEvalMapper evalMapper;
    @Mock private KbBaseService baseService;
    @Mock private KbRetrievalService retrievalService;
    @Mock private SnowflakeIdGenerator idGenerator;

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void runEvalComputesHitRateAndKeywordRateAndComparesRuns() {
        TenantContext.set(new TenantContext.Ctx(1L, 10L, Set.of("USER")));
        KbBase base = new KbBase();
        base.setId(20L);
        base.setRagTopK(5);
        when(baseService.get(20L)).thenReturn(base);

        KbEvalCase c1 = new KbEvalCase();
        c1.setId(1L);
        c1.setKbId(20L);
        c1.setQuestion("报销标准是什么");
        c1.setExpectedDocIds("[101]");
        c1.setExpectedKeywords("[\"差旅\"]");
        c1.setEnabled(true);

        KbEvalCase c2 = new KbEvalCase();
        c2.setId(2L);
        c2.setKbId(20L);
        c2.setQuestion("年假有几天");
        c2.setExpectedDocIds("[202]");
        c2.setExpectedKeywords("[\"15天\"]");
        c2.setEnabled(true);

        when(evalMapper.selectEnabledCasesByKb(1L, 20L)).thenReturn(List.of(c1, c2));
        when(idGenerator.nextId()).thenReturn(9001L);

        RetrievalDtos.MergedPassage p1 = new RetrievalDtos.MergedPassage(
                101L, List.of(1L), 0, 10, "差旅报销标准如下");
        RetrievalDtos.RetrievalContext ctx1 = new RetrievalDtos.RetrievalContext();
        ctx1.setMergedPassages(List.of(p1));

        RetrievalDtos.RetrievalContext ctx2 = new RetrievalDtos.RetrievalContext();
        ctx2.setMergedPassages(List.of());

        when(retrievalService.retrieve(eq(1L), any(), eq(20L), any(), eq("报销标准是什么"))).thenReturn(ctx1);
        when(retrievalService.retrieve(eq(1L), any(), eq(20L), any(), eq("年假有几天"))).thenReturn(ctx2);

        KbEvalService service = new KbEvalService(evalMapper, baseService, retrievalService, idGenerator);
        KbEvalRun run = service.runEval(20L);

        assertEquals(2, run.getTotalCases());
        assertEquals(new BigDecimal("0.5000"), run.getHitRateAt5());
        assertEquals(new BigDecimal("0.5000"), run.getKeywordHitRate());
        verify(evalMapper).insertRun(any());

        KbEvalRun oldRun = new KbEvalRun();
        oldRun.setId(9000L);
        oldRun.setKbId(20L);
        oldRun.setHitRateAt5(new BigDecimal("0.2500"));
        oldRun.setKeywordHitRate(new BigDecimal("0.2500"));
        oldRun.setAvgLatencyMs(180L);
        run.setAvgLatencyMs(120L);

        when(evalMapper.selectRunById(1L, 9000L)).thenReturn(oldRun);
        when(evalMapper.selectRunById(1L, 9001L)).thenReturn(run);

        Map<String, Object> cmp = service.compareRuns(9000L, 9001L);
        assertEquals(new BigDecimal("0.2500"), cmp.get("hitRateDelta"));
        assertEquals(-60L, cmp.get("latencyDeltaMs"));
    }

    @Test
    void rejectsCrossTenantAccessOnEvalCases() {
        TenantContext.set(new TenantContext.Ctx(2L, 20L, Set.of("USER")));
        when(baseService.get(99L)).thenThrow(new BusinessException(404, "知识库不存在"));

        KbEvalService service = new KbEvalService(evalMapper, baseService, retrievalService, idGenerator);
        assertThrows(BusinessException.class, () -> service.listCases(99L));
    }
}
