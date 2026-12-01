package com.aidemo.api.kb.wiki.service;

import com.aidemo.api.kb.base.entity.KbApprovalRecord;
import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.entity.KbWikiPage;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.mapper.KbWikiPageMapper;
import com.aidemo.api.kb.base.service.ApprovalService;
import com.aidemo.api.kb.base.service.KbBaseService;
import com.aidemo.api.kb.common.approval.BizType;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ingestion.store.WikiEsWriter;
import com.aidemo.api.kb.wiki.dto.WikiPageUpdateReq;
import com.aidemo.api.kb.wiki.vo.KbWikiDetailVO;
import com.aidemo.api.kb.wiki.vo.KbWikiPageVO;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.PageResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KbWikiServiceTest {

    private static final long TENANT = 1L;
    private static final long USER = 100L;

    @Mock
    private KbWikiPageMapper wikiPageMapper;
    @Mock
    private KbDocumentMapper documentMapper;
    @Mock
    private KbBaseService kbBaseService;
    @Mock
    private ApprovalService approvalService;
    @Mock
    private WikiEsWriter wikiEsWriter;
    @Mock
    private KbWikiAsyncTrigger asyncTrigger;

    private KbWikiService service;

    @BeforeEach
    void setUp() {
        service = new KbWikiService(
                wikiPageMapper, documentMapper, kbBaseService, approvalService, wikiEsWriter, asyncTrigger, new ObjectMapper());
        TenantContext.set(new TenantContext.Ctx(TENANT, USER, Set.of()));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void pageAndDetail_shouldReturnScopedWikiWithSourceDocs() {
        KbBase base = base(10L, "研发知识库");
        when(kbBaseService.visibleBases(TENANT)).thenReturn(List.of(base));
        when(kbBaseService.get(10L)).thenReturn(base);

        KbWikiPage page = wiki(500L, 10L, "Spring AI 规范", "[1001]", "APPROVED", 1);
        when(wikiPageMapper.selectScopedPage(TENANT, List.of(10L), null, null, 0, 10)).thenReturn(List.of(page));
        when(wikiPageMapper.countScoped(TENANT, List.of(10L), null, null)).thenReturn(1L);

        PageResult<KbWikiPageVO> pr = service.page(null, null, null, 1, 10);
        assertEquals(1L, pr.getTotal());
        assertEquals("研发知识库", pr.getRecords().getFirst().kbName());
        assertEquals(1, pr.getRecords().getFirst().sourceDocCount());

        KbDocument doc = new KbDocument();
        doc.setId(1001L);
        doc.setKbId(10L);
        doc.setTitle("Spring AI 接入说明");
        doc.setFileType("md");
        doc.setApprovalStatus("APPROVED");
        doc.setSyncStatus("SYNCED");

        when(wikiPageMapper.selectById(TENANT, 500L)).thenReturn(page);
        when(documentMapper.selectByIds(TENANT, List.of(1001L))).thenReturn(List.of(doc));

        KbWikiDetailVO detail = service.detail(500L);
        assertEquals(1, detail.sourceDocs().size());
        assertEquals("Spring AI 接入说明", detail.sourceDocs().getFirst().title());
    }

    @Test
    void update_shouldRespectOptimisticLockAndSyncEsWhenApproved() {
        KbBase base = base(10L, "研发知识库");
        KbWikiPage page = wiki(500L, 10L, "旧标题", "[1001]", "APPROVED", 2);
        when(wikiPageMapper.selectById(TENANT, 500L)).thenReturn(page);
        when(kbBaseService.get(10L)).thenReturn(base);
        when(wikiPageMapper.updateWithVersion(any())).thenReturn(1);
        when(documentMapper.selectByIds(TENANT, List.of(1001L))).thenReturn(List.of());

        WikiPageUpdateReq req = new WikiPageUpdateReq();
        req.setTitle("新标题");
        req.setAliases(List.of("别名1"));
        req.setSummary("# 新内容");
        req.setLastChangeLog("修订");
        req.setVersion(2);

        KbWikiDetailVO updated = service.update(500L, req);
        assertEquals("新标题", updated.title());
        verify(wikiEsWriter).indexWikiPage(page);
    }

    @Test
    void update_shouldThrow409OnVersionConflict() {
        KbBase base = base(10L, "研发知识库");
        KbWikiPage page = wiki(500L, 10L, "标题", "[]", "DRAFT", 2);
        when(wikiPageMapper.selectById(TENANT, 500L)).thenReturn(page);
        when(kbBaseService.get(10L)).thenReturn(base);
        when(wikiPageMapper.updateWithVersion(any())).thenReturn(0);

        WikiPageUpdateReq req = new WikiPageUpdateReq();
        req.setTitle("标题");
        req.setSummary("# 内容");
        req.setVersion(1);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.update(500L, req));
        assertEquals(409, ex.getCode());
    }

    @Test
    void resynthesizeAndSubmitApproval_shouldAuthorizeAndTrigger() {
        KbBase base = base(10L, "研发知识库");
        KbWikiPage page = wiki(500L, 10L, "词条", "[1001]", "DRAFT", 1);
        when(wikiPageMapper.selectById(TENANT, 500L)).thenReturn(page);
        when(kbBaseService.get(10L)).thenReturn(base);

        KbDocument doc = new KbDocument();
        doc.setId(1001L);
        doc.setKbId(10L);
        doc.setTitle("来源文档");
        when(documentMapper.selectByIds(TENANT, List.of(1001L))).thenReturn(List.of(doc));

        Map<String, Object> res = service.resynthesize(500L);
        assertEquals(true, res.get("accepted"));
        verify(wikiPageMapper).updateNeedReview(TENANT, 500L, true, USER);
        verify(asyncTrigger).triggerResynthesize(TENANT, 500L, USER, List.of(doc));

        KbApprovalRecord rec = new KbApprovalRecord();
        rec.setId(900L);
        when(approvalService.submit(BizType.WIKI, 500L, "请审核")).thenReturn(rec);
        assertEquals(900L, service.submitApproval(500L, "请审核").getId());
    }

    @Test
    void detail_shouldRejectForbiddenSpace() {
        KbWikiPage page = wiki(500L, 999L, "机密词条", "[]", "APPROVED", 1);
        when(wikiPageMapper.selectById(TENANT, 500L)).thenReturn(page);
        when(kbBaseService.get(999L)).thenThrow(new BusinessException(403, "无权访问该知识库空间"));

        assertThrows(BusinessException.class, () -> service.detail(500L));
    }

    private KbBase base(long id, String name) {
        KbBase b = new KbBase();
        b.setId(id);
        b.setTenantId(TENANT);
        b.setName(name);
        return b;
    }

    private KbWikiPage wiki(long id, long kbId, String title, String sourceDocIds, String status, int version) {
        KbWikiPage w = new KbWikiPage();
        w.setId(id);
        w.setTenantId(TENANT);
        w.setKbId(kbId);
        w.setTitle(title);
        w.setAliases("[\"alias\"]");
        w.setSummary("# 正文");
        w.setSourceDocIds(sourceDocIds);
        w.setApprovalStatus(status);
        w.setVersion(version);
        w.setNeedReview(false);
        w.setCreatedAt(LocalDateTime.now());
        w.setUpdatedAt(LocalDateTime.now());
        return w;
    }
}
