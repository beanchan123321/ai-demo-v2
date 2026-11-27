package com.aidemo.api.kb.common.org;

import com.aidemo.api.kb.base.dto.DocumentQuery;
import com.aidemo.api.kb.base.dto.DocumentReq;
import com.aidemo.api.kb.base.dto.KbBaseQuery;
import com.aidemo.api.kb.base.dto.KbBaseReq;
import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbCategory;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbBaseMapper;
import com.aidemo.api.kb.base.mapper.KbCategoryMapper;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.service.KbBaseService;
import com.aidemo.api.kb.base.service.KbCategoryService;
import com.aidemo.api.kb.base.service.KbDocumentService;
import com.aidemo.api.kb.base.vo.VisibleSpaceTreeNode;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class OrgScopeAndAclTest {

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private static List<AdminApiClient.DeptDto> sampleDepts() {
        AdminApiClient.DeptDto root = new AdminApiClient.DeptDto();
        root.setId(1L);
        root.setParentId(0L);
        root.setName("集团总部");

        AdminApiClient.DeptDto tech = new AdminApiClient.DeptDto();
        tech.setId(10L);
        tech.setParentId(1L);
        tech.setName("技术中心");

        AdminApiClient.DeptDto aiGroup = new AdminApiClient.DeptDto();
        aiGroup.setId(11L);
        aiGroup.setParentId(10L);
        aiGroup.setName("AI平台组");

        AdminApiClient.DeptDto sales = new AdminApiClient.DeptDto();
        sales.setId(20L);
        sales.setParentId(1L);
        sales.setName("销售部");

        return List.of(root, tech, aiGroup, sales);
    }

    @Test
    void buildScopeShouldComputeAncestorsAndSubtree() {
        OrgScopeService.UserOrgScope scope = OrgScopeService.buildScope(
                100L, 10L, "技术中心", sampleDepts(), Set.of());

        assertEquals(Set.of(10L, 1L), scope.ancestorDeptIds());
        assertEquals(Set.of(10L, 11L), scope.subtreeDeptIds());
    }

    @Test
    void baseServiceShouldFilterVisibleSpacesAndBlockUnauthorizedGet() {
        TenantContext.set(new TenantContext.Ctx(1L, 200L, "alice", Set.of()));

        AdminApiClient adminClient = mock(AdminApiClient.class);
        AdminApiClient.UserProfileDto profile = new AdminApiClient.UserProfileDto();
        profile.setId(200L);
        profile.setDepartmentId(11L); // AI平台组 (child of 10L 技术中心)
        when(adminClient.getUserProfile(200L)).thenReturn(profile);
        when(adminClient.listEnabledDepts()).thenReturn(sampleDepts());
        OrgScopeService scopeService = new OrgScopeService(adminClient);

        KbBase orgSpace = new KbBase();
        orgSpace.setId(1001L);
        orgSpace.setName("技术研发空间");
        orgSpace.setAclDeptIds("10"); // 授权给技术中心，下级 AI平台组 11L 也可见
        orgSpace.setCreatedBy(999L);

        KbBase userSpace = new KbBase();
        userSpace.setId(1002L);
        userSpace.setName("个人共享空间");
        userSpace.setAclUserIds("200");
        userSpace.setCreatedBy(999L);

        KbBase salesSpace = new KbBase();
        salesSpace.setId(1003L);
        salesSpace.setName("销售机密空间");
        salesSpace.setAclDeptIds("20");
        salesSpace.setCreatedBy(999L);

        KbBaseMapper baseMapper = mock(KbBaseMapper.class);
        KbCategoryMapper categoryMapper = mock(KbCategoryMapper.class);
        KbDocumentMapper docMapper = mock(KbDocumentMapper.class);
        when(baseMapper.selectAllByTenant(1L, null)).thenReturn(List.of(orgSpace, userSpace, salesSpace));
        when(baseMapper.selectById(1L, 1003L)).thenReturn(salesSpace);

        KbCategory cat = new KbCategory();
        cat.setId(501L);
        cat.setKbId(1001L);
        cat.setParentId(0L);
        cat.setAncestors("0");
        cat.setName("架构文档");
        when(categoryMapper.selectByKb(1L, 1001L)).thenReturn(List.of(cat));
        when(categoryMapper.selectByKb(1L, 1002L)).thenReturn(List.of());

        KbBaseService baseService = new KbBaseService(baseMapper, categoryMapper, docMapper, new SnowflakeIdGenerator(1, 1));
        baseService.setOrgScopeService(scopeService);

        var page = baseService.page(new KbBaseQuery());
        assertEquals(2, page.getTotal());
        assertEquals(List.of(1001L, 1002L), page.getRecords().stream().map(KbBase::getId).toList());

        List<VisibleSpaceTreeNode> tree = baseService.visibleTree();
        assertEquals(2, tree.size());
        assertEquals("架构文档", tree.getFirst().categories().getFirst().name());

        BusinessException ex = assertThrows(BusinessException.class, () -> baseService.get(1003L));
        assertEquals(403, ex.getCode());
    }

    @Test
    void documentServiceShouldBindDeptAndEnforceSubtreeIsolation() {
        TenantContext.set(new TenantContext.Ctx(1L, 200L, "alice", Set.of()));

        AdminApiClient adminClient = mock(AdminApiClient.class);
        AdminApiClient.UserProfileDto profile = new AdminApiClient.UserProfileDto();
        profile.setId(200L);
        profile.setDepartmentId(10L); // 技术中心，下级为 11L
        when(adminClient.getUserProfile(200L)).thenReturn(profile);
        when(adminClient.listEnabledDepts()).thenReturn(sampleDepts());
        OrgScopeService scopeService = new OrgScopeService(adminClient);

        KbBase publicSpace = new KbBase();
        publicSpace.setId(1001L);
        publicSpace.setCreatedBy(200L);

        KbBaseService baseService = mock(KbBaseService.class);
        when(baseService.get(1001L)).thenReturn(publicSpace);
        when(baseService.visibleBaseIds(1L)).thenReturn(List.of(1001L));

        KbDocumentMapper docMapper = mock(KbDocumentMapper.class);
        KbChunkMapper chunkMapper = mock(KbChunkMapper.class);
        KbCategoryService categoryService = mock(KbCategoryService.class);

        KbDocumentService docService = new KbDocumentService(
                docMapper, chunkMapper, baseService, categoryService, new SnowflakeIdGenerator(1, 1));
        docService.setOrgScopeService(scopeService);

        // 1. 创建文档自动绑定当前用户所属组织 10L
        KbDocument created = docService.create(new DocumentReq(1001L, null, "技术规范", "a.md", "md"));
        assertEquals(10L, created.getDeptId());

        // 2. 查看下级组织 (11L) 文档允许，但修改/删除下级组织文档被拒绝 (403)
        KbDocument childDeptDoc = new KbDocument();
        childDeptDoc.setId(3001L);
        childDeptDoc.setKbId(1001L);
        childDeptDoc.setDeptId(11L);
        childDeptDoc.setApprovalStatus("DRAFT");
        childDeptDoc.setCreatedBy(888L);
        when(docMapper.selectById(1L, 3001L)).thenReturn(childDeptDoc);
        KbDocument loaded = docService.get(3001L);
        assertEquals("AI平台组", loaded.getDeptName());
        assertFalse(Boolean.TRUE.equals(loaded.getWritable()));

        BusinessException updateChildEx = assertThrows(BusinessException.class, () ->
                docService.update(3001L, new DocumentReq(1001L, null, "越权修改", "a.md", "md")));
        assertEquals(403, updateChildEx.getCode());
        BusinessException deleteChildEx = assertThrows(BusinessException.class, () ->
                docService.delete(3001L));
        assertEquals(403, deleteChildEx.getCode());

        // 2b. 同单位 (10L) 文档允许修改和删除
        KbDocument sameDeptDoc = new KbDocument();
        sameDeptDoc.setId(3003L);
        sameDeptDoc.setKbId(1001L);
        sameDeptDoc.setDeptId(10L);
        sameDeptDoc.setApprovalStatus("DRAFT");
        sameDeptDoc.setCreatedBy(888L);
        when(docMapper.selectById(1L, 3003L)).thenReturn(sameDeptDoc);
        KbDocument updatedSameDept = docService.update(3003L, new DocumentReq(1001L, null, "同单位修改", "a.md", "md"));
        assertEquals("同单位修改", updatedSameDept.getTitle());
        docService.delete(3003L);
        verify(docMapper).softDelete(1L, 3003L, 200L);

        // 3. 查看同级其他组织 (20L 销售部) 文档被拒绝 (403)
        KbDocument salesDoc = new KbDocument();
        salesDoc.setId(3002L);
        salesDoc.setKbId(1001L);
        salesDoc.setDeptId(20L);
        salesDoc.setCreatedBy(888L);
        when(docMapper.selectById(1L, 3002L)).thenReturn(salesDoc);
        BusinessException ex = assertThrows(BusinessException.class, () -> docService.get(3002L));
        assertEquals(403, ex.getCode());

        // 4. 分页查询强制传入 currentUserId=200L 与 subtreeDeptIds=[10L, 11L]
        when(docMapper.selectScopedPage(eq(1L), eq(List.of(1001L)), anyList(), isNull(), isNull(),
                eq(200L), argThat(list -> list.containsAll(List.of(10L, 11L)) && !list.contains(20L)),
                eq(0), eq(10))).thenReturn(List.of(childDeptDoc));
        when(docMapper.countScoped(eq(1L), eq(List.of(1001L)), anyList(), isNull(), isNull(),
                eq(200L), anyList())).thenReturn(1L);

        DocumentQuery q = new DocumentQuery();
        q.setKbId(1001L);
        var res = docService.page(q);
        assertEquals(1, res.getTotal());
    }
}
