package com.aidemo.api.kb.base.service;

import com.aidemo.api.kb.base.dto.CategoryReq;
import com.aidemo.api.kb.base.entity.KbCategory;
import com.aidemo.api.kb.base.mapper.KbCategoryMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.vo.CategoryNode;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KbCategoryServiceTest {

    private static final long T = 1L;
    private static final long U = 9L;
    private static final long KB = 5L;

    @Mock
    private KbCategoryMapper categoryMapper;
    @Mock
    private KbDocumentMapper documentMapper;
    @Mock
    private KbBaseService baseService;

    private KbCategoryService service;

    @BeforeEach
    void setUp() {
        service = new KbCategoryService(categoryMapper, documentMapper, baseService, new SnowflakeIdGenerator(0, 0));
        TenantContext.set(new TenantContext.Ctx(T, U, Set.of()));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private static KbCategory cat(long id, long kbId, long parentId, String ancestors, String name, int sort) {
        KbCategory c = new KbCategory();
        c.setId(id);
        c.setKbId(kbId);
        c.setParentId(parentId);
        c.setAncestors(ancestors);
        c.setName(name);
        c.setSortOrder(sort);
        return c;
    }

    @Test
    void buildTreeNestsChildrenUnderParents() {
        List<CategoryNode> roots = KbCategoryService.buildTree(List.of(
                cat(1, KB, 0, "0", "A", 1),
                cat(2, KB, 1, "0,1", "A1", 1),
                cat(3, KB, 2, "0,1,2", "A1a", 1),
                cat(4, KB, 0, "0", "B", 2)));

        assertEquals(2, roots.size());
        assertEquals("A", roots.get(0).name());
        assertEquals("A1", roots.get(0).children().get(0).name());
        assertEquals("A1a", roots.get(0).children().get(0).children().get(0).name());
        assertEquals(0, roots.get(1).children().size());
    }

    @Test
    void deleteRejectedWhenChildrenExist() {
        when(categoryMapper.selectById(T, 10)).thenReturn(cat(10, KB, 0, "0", "A", 0));
        when(categoryMapper.countChildren(T, 10)).thenReturn(1L);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.delete(10));

        assertEquals(409, ex.getCode());
        verify(categoryMapper, never()).softDelete(anyLong(), anyLong(), anyLong());
    }

    @Test
    void deleteRejectedWhenDocumentsExist() {
        when(categoryMapper.selectById(T, 10)).thenReturn(cat(10, KB, 0, "0", "A", 0));
        when(categoryMapper.countChildren(T, 10)).thenReturn(0L);
        when(documentMapper.countByCategory(T, 10)).thenReturn(2L);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.delete(10));

        assertEquals(409, ex.getCode());
        verify(categoryMapper, never()).softDelete(anyLong(), anyLong(), anyLong());
    }

    @Test
    void deleteSucceedsWhenLeafWithoutDocuments() {
        when(categoryMapper.selectById(T, 10)).thenReturn(cat(10, KB, 0, "0", "A", 0));
        when(categoryMapper.countChildren(T, 10)).thenReturn(0L);
        when(documentMapper.countByCategory(T, 10)).thenReturn(0L);

        service.delete(10);

        verify(categoryMapper).softDelete(T, 10, U);
    }

    @Test
    void deleteUnknownCategoryIs404() {
        BusinessException ex = assertThrows(BusinessException.class, () -> service.delete(404));
        assertEquals(404, ex.getCode());
    }

    @Test
    void createBuildsAncestorsFromParent() {
        when(categoryMapper.selectById(T, 10)).thenReturn(cat(10, KB, 0, "0", "A", 0));

        KbCategory created = service.create(new CategoryReq(KB, 10L, "A1", null));

        assertEquals("0,10", created.getAncestors());
        assertEquals(10L, created.getParentId());
        assertEquals(0, created.getSortOrder());
        assertEquals(T, created.getTenantId());
    }

    @Test
    void createRejectsParentFromAnotherKb() {
        when(categoryMapper.selectById(T, 10)).thenReturn(cat(10, 99, 0, "0", "A", 0));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.create(new CategoryReq(KB, 10L, "A1", null)));

        assertEquals(400, ex.getCode());
    }

    @Test
    void createRequiresKbId() {
        assertThrows(BusinessException.class, () -> service.create(new CategoryReq(null, null, "A", null)));
    }

    @Test
    void moveUnderOwnDescendantIsRejected() {
        when(categoryMapper.selectById(T, 10)).thenReturn(cat(10, KB, 0, "0", "A", 0));
        when(categoryMapper.selectById(T, 11)).thenReturn(cat(11, KB, 10, "0,10", "A1", 0));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.update(10, new CategoryReq(null, 11L, "A", 0)));

        assertEquals(400, ex.getCode());
        verify(categoryMapper, never()).update(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void moveCascadesAncestorsToAllDescendants() {
        KbCategory a = cat(10, KB, 0, "0", "A", 0);
        KbCategory b = cat(11, KB, 10, "0,10", "B", 0);
        KbCategory c = cat(12, KB, 11, "0,10,11", "C", 0);
        KbCategory p = cat(20, KB, 0, "0", "P", 0);
        when(categoryMapper.selectById(T, 10)).thenReturn(a);
        when(categoryMapper.selectById(T, 20)).thenReturn(p);
        when(categoryMapper.selectByKb(T, KB)).thenReturn(List.of(a, b, c, p));

        KbCategory moved = service.update(10, new CategoryReq(null, 20L, "A", 0));

        assertEquals("0,20", moved.getAncestors());
        ArgumentCaptor<String> anc = ArgumentCaptor.forClass(String.class);
        verify(categoryMapper).updateAncestors(org.mockito.ArgumentMatchers.eq(T), org.mockito.ArgumentMatchers.eq(11L),
                anc.capture(), org.mockito.ArgumentMatchers.eq(U));
        assertEquals("0,20,10", anc.getValue());
        verify(categoryMapper).updateAncestors(T, 12, "0,20,10,11", U);
        verify(categoryMapper, never()).updateAncestors(T, 20, "0,20,10", U);
    }
}
