package com.aidemo.api.kb.base.service;

import com.aidemo.api.kb.base.dto.DocumentReq;
import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbCategory;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KbDocumentServiceTest {

    private static final long T = 1L;
    private static final long U = 9L;

    @Mock
    private KbDocumentMapper documentMapper;
    @Mock
    private KbChunkMapper chunkMapper;
    @Mock
    private KbBaseService baseService;
    @Mock
    private KbCategoryService categoryService;

    private KbDocumentService service;

    @BeforeEach
    void setUp() {
        service = new KbDocumentService(documentMapper, chunkMapper, baseService, categoryService,
                new SnowflakeIdGenerator(0, 0));
        TenantContext.set(new TenantContext.Ctx(T, U, Set.of()));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private static KbDocument doc(long id, String status) {
        KbDocument d = new KbDocument();
        d.setId(id);
        d.setKbId(5L);
        d.setTitle("t");
        d.setApprovalStatus(status);
        return d;
    }

    @Test
    void createForcesDraftAndTenantFromContext() {
        when(baseService.get(5L)).thenReturn(new KbBase());
        KbCategory cat = new KbCategory();
        cat.setId(10L);
        cat.setKbId(5L);
        when(categoryService.get(10L)).thenReturn(cat);

        KbDocument created = service.create(new DocumentReq(5L, 10L, "标题", "http://f", "pdf"));

        assertEquals("DRAFT", created.getApprovalStatus());
        assertEquals("NONE", created.getSyncStatus());
        assertEquals(T, created.getTenantId());
        verify(documentMapper).insert(any());
    }

    @Test
    void createRejectsCategoryOfOtherKb() {
        KbCategory other = new KbCategory();
        other.setKbId(99L);
        when(categoryService.get(3L)).thenReturn(other);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.create(new DocumentReq(5L, 3L, "标题", null, null)));

        assertEquals(400, ex.getCode());
        verify(documentMapper, never()).insert(any());
    }

    @Test
    void updateAllowedForDraftRejectedAndApprovedResetsToDraft() {
        when(baseService.get(5L)).thenReturn(new KbBase());
        KbCategory cat = new KbCategory();
        cat.setId(10L);
        cat.setKbId(5L);
        when(categoryService.get(10L)).thenReturn(cat);

        when(documentMapper.selectById(T, 1)).thenReturn(doc(1, "REJECTED"));
        KbDocument updated = service.update(1, new DocumentReq(null, 10L, "新标题", null, null));
        assertEquals("新标题", updated.getTitle());
        assertEquals("REJECTED", updated.getApprovalStatus());

        when(documentMapper.selectById(T, 2)).thenReturn(doc(2, "APPROVED"));
        KbDocument reset = service.update(2, new DocumentReq(null, 10L, "再编辑", null, null));
        assertEquals("DRAFT", reset.getApprovalStatus());
        verify(documentMapper, org.mockito.Mockito.times(2)).update(any());
    }

    @Test
    void updateAndDeleteBlockedOnlyWhenPendingAndApprovedCanDelete() {
        when(documentMapper.selectById(T, 1)).thenReturn(doc(1, "PENDING"));
        when(documentMapper.selectById(T, 2)).thenReturn(doc(2, "APPROVED"));

        assertEquals(409, assertThrows(BusinessException.class,
                () -> service.update(1, new DocumentReq(null, null, "x", null, null))).getCode());
        assertEquals(409, assertThrows(BusinessException.class, () -> service.delete(1)).getCode());
        verify(documentMapper, never()).update(any());

        service.delete(2);
        verify(chunkMapper).softDeleteByDoc(T, 2, U);
        verify(documentMapper).softDelete(T, 2, U);
    }

    @Test
    void deleteCascadesChunks() {
        when(documentMapper.selectById(T, 1)).thenReturn(doc(1, "DRAFT"));

        service.delete(1);

        verify(chunkMapper).softDeleteByDoc(T, 1, U);
        verify(documentMapper).softDelete(T, 1, U);
    }

    @Test
    void getUnknownDocumentIs404() {
        assertEquals(404, assertThrows(BusinessException.class, () -> service.get(404)).getCode());
    }
}
