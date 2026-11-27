package com.aidemo.api.kb.ontology.service;

import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ontology.dto.ClassReq;
import com.aidemo.api.kb.ontology.dto.PropertyReq;
import com.aidemo.api.kb.ontology.dto.RelationReq;
import com.aidemo.api.kb.ontology.entity.OntClass;
import com.aidemo.api.kb.ontology.mapper.OntClassMapper;
import com.aidemo.api.kb.ontology.mapper.OntPropertyMapper;
import com.aidemo.api.kb.ontology.mapper.OntRelationMapper;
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
class OntologyServiceTest {

    private static final long T = 1L;
    private static final long U = 9L;

    @Mock
    private OntClassMapper classMapper;
    @Mock
    private OntPropertyMapper propertyMapper;
    @Mock
    private OntRelationMapper relationMapper;

    private OntClassService classService;
    private OntPropertyService propertyService;
    private OntRelationService relationService;

    @BeforeEach
    void setUp() {
        SnowflakeIdGenerator ids = new SnowflakeIdGenerator(0, 0);
        classService = new OntClassService(classMapper, propertyMapper, relationMapper, ids);
        propertyService = new OntPropertyService(propertyMapper, classService, ids);
        relationService = new OntRelationService(relationMapper, classService, ids);
        TenantContext.set(new TenantContext.Ctx(T, U, Set.of()));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private static OntClass cls(long id, long parentId, String status) {
        OntClass c = new OntClass();
        c.setId(id);
        c.setParentId(parentId);
        c.setCode("C" + id);
        c.setName("class" + id);
        c.setVersion(1);
        c.setApprovalStatus(status);
        return c;
    }

    @Test
    void createStartsAsDraftVersionOne() {
        OntClass created = classService.create(new ClassReq(null, "Person", "人物"));

        assertEquals("DRAFT", created.getApprovalStatus());
        assertEquals(1, created.getVersion());
        assertEquals(0L, created.getParentId());
        assertEquals(T, created.getTenantId());
    }

    @Test
    void createWithMissingParentIs404() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> classService.create(new ClassReq(77L, "Person", "人物")));
        assertEquals(404, ex.getCode());
    }

    @Test
    void updateBumpsVersionWhenEditable() {
        when(classMapper.selectById(T, 1)).thenReturn(cls(1, 0, "REJECTED"));

        OntClass updated = classService.update(1, new ClassReq(null, null, "新名称"));

        assertEquals(2, updated.getVersion());
        assertEquals("新名称", updated.getName());
        verify(classMapper).update(any());
    }

    @Test
    void updateRejectedWhenPendingOrApproved() {
        when(classMapper.selectById(T, 1)).thenReturn(cls(1, 0, "APPROVED"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> classService.update(1, new ClassReq(null, null, "x")));

        assertEquals(409, ex.getCode());
        verify(classMapper, never()).update(any());
    }

    @Test
    void moveUnderDescendantIsRejected() {
        when(classMapper.selectById(T, 1)).thenReturn(cls(1, 0, "DRAFT"));
        when(classMapper.selectById(T, 2)).thenReturn(cls(2, 1, "DRAFT"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> classService.update(1, new ClassReq(2L, null, "x")));

        assertEquals(400, ex.getCode());
    }

    @Test
    void deleteRejectedWhenChildrenOrRelationsExist() {
        when(classMapper.selectById(T, 1)).thenReturn(cls(1, 0, "DRAFT"));
        when(classMapper.countChildren(T, 1)).thenReturn(1L);
        assertEquals(409, assertThrows(BusinessException.class, () -> classService.delete(1)).getCode());

        when(classMapper.countChildren(T, 1)).thenReturn(0L);
        when(relationMapper.countByClass(T, 1)).thenReturn(1L);
        assertEquals(409, assertThrows(BusinessException.class, () -> classService.delete(1)).getCode());
        verify(classMapper, never()).softDelete(anyLong(), anyLong(), anyLong());
    }

    @Test
    void deleteCascadesPropertiesWhenFree() {
        when(classMapper.selectById(T, 1)).thenReturn(cls(1, 0, "DRAFT"));

        classService.delete(1);

        verify(propertyMapper).softDeleteByClass(T, 1, U);
        verify(classMapper).softDelete(T, 1, U);
    }

    @Test
    void propertyRejectsUnknownDataType() {
        when(classMapper.selectById(T, 1)).thenReturn(cls(1, 0, "DRAFT"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> propertyService.create(1, new PropertyReq("age", "年龄", "BLOB", true)));

        assertEquals(400, ex.getCode());
        verify(propertyMapper, never()).insert(any());
    }

    @Test
    void propertyCreateNormalizesTypeAndRequiredFlag() {
        when(classMapper.selectById(T, 1)).thenReturn(cls(1, 0, "DRAFT"));

        var created = propertyService.create(1, new PropertyReq("age", "年龄", "int", null));

        assertEquals("INT", created.getDataType());
        assertEquals(false, created.getIsRequired());
    }

    @Test
    void propertyChangeBlockedWhenClassPending() {
        when(classMapper.selectById(T, 1)).thenReturn(cls(1, 0, "PENDING"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> propertyService.create(1, new PropertyReq("age", "年龄", "INT", true)));

        assertEquals(409, ex.getCode());
        verify(propertyMapper, never()).insert(any());
    }

    @Test
    void relationRequiresExistingTargetAndEditableSource() {
        when(classMapper.selectById(T, 1)).thenReturn(cls(1, 0, "DRAFT"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> relationService.create(new RelationReq(1L, 2L, "knows", "认识")));

        assertEquals(404, ex.getCode());
        verify(relationMapper, never()).insert(any());
    }

    @Test
    void relationCreatedWhenBothClassesExist() {
        when(classMapper.selectById(T, 1)).thenReturn(cls(1, 0, "DRAFT"));
        when(classMapper.selectById(T, 2)).thenReturn(cls(2, 0, "APPROVED"));

        var created = relationService.create(new RelationReq(1L, 2L, "knows", "认识"));

        assertEquals(1L, created.getSourceClassId());
        assertEquals(2L, created.getTargetClassId());
        verify(relationMapper).insert(any());
    }

    @Test
    void treeNestsByParent() {
        var roots = OntClassService.buildTree(java.util.List.of(cls(1, 0, "DRAFT"), cls(2, 1, "DRAFT"), cls(3, 0, "DRAFT")));

        assertEquals(2, roots.size());
        assertEquals(1, roots.get(0).children().size());
    }
}
