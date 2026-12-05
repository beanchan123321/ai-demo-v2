package com.aidemo.api.ontology;

import com.aidemo.api.ontology.config.OntologyProperties;
import com.aidemo.api.ontology.config.TenantContext;
import com.aidemo.api.ontology.dto.OntologyDtos;
import com.aidemo.api.ontology.entity.OntAction;
import com.aidemo.api.ontology.entity.OntClass;
import com.aidemo.api.ontology.entity.OntDataBinding;
import com.aidemo.api.ontology.entity.OntKnowledgeBinding;
import com.aidemo.api.ontology.mapper.OntBindingMapper;
import com.aidemo.api.ontology.mapper.OntClassMapper;
import com.aidemo.api.ontology.mapper.OntPropertyMapper;
import com.aidemo.api.ontology.mapper.OntRelationMapper;
import com.aidemo.api.ontology.service.OntBindingService;
import com.aidemo.api.ontology.service.OntModelService;
import com.aidemo.api.ontology.service.OntologyCacheService;
import com.aidemo.api.ontology.vo.ClassNode;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OntologyHubServiceTest {

    @Mock
    private OntClassMapper classMapper;
    @Mock
    private OntPropertyMapper propertyMapper;
    @Mock
    private OntRelationMapper relationMapper;
    @Mock
    private OntBindingMapper bindingMapper;

    private OntModelService modelService;
    private OntBindingService bindingService;
    private OntologyProperties properties;
    private OntologyCacheService cacheService;

    @BeforeEach
    void setUp() {
        SnowflakeIdGenerator idGen = new SnowflakeIdGenerator(1, 1);
        properties = new OntologyProperties();
        properties.getApproval().setInitialStatus("DRAFT");
        properties.getApproval().setStatuses(List.of("DRAFT", "PENDING", "APPROVED", "REJECTED"));
        properties.getApproval().setAllowedStatuses(List.of("APPROVED"));
        properties.getMessages().put(OntologyProperties.MSG_APPROVAL_STATUS_INVALID, "审批状态不受支持: {status}");
        properties.getMessages().put(OntologyProperties.MSG_APPROVAL_INITIAL_STATUS_MISSING,
                "本体审批初始状态未配置: {status}");
        cacheService = spy(new OntologyCacheService(properties, new ObjectMapper()));
        modelService = new OntModelService(classMapper, propertyMapper, relationMapper, idGen, properties, cacheService);
        bindingService = new OntBindingService(bindingMapper, classMapper, idGen, properties);
        TenantContext.set(new TenantContext.Ctx(1L, 100L));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void shouldBuildClassTreeWithTenantIsolation() {
        OntClass root = new OntClass();
        root.setId(1L);
        root.setParentId(0L);
        root.setCode("Customer");
        root.setName("客户");
        root.setVersion(1);
        root.setApprovalStatus("APPROVED");

        OntClass child = new OntClass();
        child.setId(2L);
        child.setParentId(1L);
        child.setCode("VipCustomer");
        child.setName("VIP客户");
        child.setVersion(1);
        child.setApprovalStatus("DRAFT");

        when(classMapper.selectAll(1L)).thenReturn(List.of(root, child));
        List<ClassNode> tree = modelService.classTree();
        assertEquals(1, tree.size());
        assertEquals(1, tree.get(0).children().size());
        assertEquals("VipCustomer", tree.get(0).children().get(0).code());
    }

    @Test
    void shouldCreateThreeBindingsAndRejectCrossTenantClass() {
        OntClass cls = new OntClass();
        cls.setId(10L);
        cls.setTenantId(1L);
        when(classMapper.selectById(1L, 10L)).thenReturn(cls);

        when(bindingMapper.insertDataBinding(any())).thenReturn(1);
        when(bindingMapper.findDataBinding(any(Long.class), any(Long.class))).thenAnswer(inv -> {
            OntDataBinding b = new OntDataBinding();
            b.setId(inv.getArgument(1));
            b.setDatasetOrTable("dwd_customer");
            return b;
        });
        OntDataBinding db = bindingService.saveDataBinding(new OntologyDtos.DataBindingReq(
                null, 10L, "data-warehouse", "dwd_customer", "id", "name",
                "{}", "tenant_id", "[]", true));
        assertEquals("dwd_customer", db.getDatasetOrTable());
        verify(bindingMapper).insertDataBinding(any());

        when(bindingMapper.insertKnowledgeBinding(any())).thenReturn(1);
        when(bindingMapper.findKnowledgeBinding(any(Long.class), any(Long.class))).thenAnswer(inv -> {
            OntKnowledgeBinding kb = new OntKnowledgeBinding();
            kb.setTargetType("KB_SPACE");
            return kb;
        });
        OntKnowledgeBinding kb = bindingService.saveKnowledgeBinding(new OntologyDtos.KnowledgeBindingReq(
                null, 10L, "KB_SPACE", 99L, BigDecimal.ONE, true));
        assertEquals("KB_SPACE", kb.getTargetType());

        when(bindingMapper.insertAction(any())).thenReturn(1);
        when(bindingMapper.findAction(any(Long.class), any(Long.class))).thenAnswer(inv -> {
            OntAction act = new OntAction();
            act.setActionCode("query_customer");
            act.setRiskLevel("LOW");
            act.setRequiresConfirmation(false);
            return act;
        });
        OntAction act = bindingService.saveAction(new OntologyDtos.ActionReq(
                null, 10L, "query_customer", "查询客户", "[]", "查询客户详情",
                "TOOL", "kb_hybrid_search", "{}", "kb:doc:view", false,
                null, null, null, null, true));
        assertEquals("query_customer", act.getActionCode());
        assertEquals("LOW", act.getRiskLevel());
        assertEquals(Boolean.FALSE, act.getRequiresConfirmation());

        OntAction existingHigh = new OntAction();
        existingHigh.setId(88L);
        existingHigh.setTenantId(1L);
        existingHigh.setClassId(10L);
        existingHigh.setActionCode("admin_user_toggle_status");
        when(bindingMapper.findAction(1L, 88L)).thenReturn(existingHigh);
        when(bindingMapper.updateAction(any())).thenReturn(1);
        OntAction updatedHigh = bindingService.saveAction(new OntologyDtos.ActionReq(
                88L, 10L, "admin_user_toggle_status", "停用账号", "[\"禁用账号\"]", "停用指定用户账号",
                "TOOL", "admin_user_toggle_status", "{}", "user:status", true,
                "high", true, "[\"user_offboarding\"]", "[\"userId\",\"status\"]", true));
        assertEquals("HIGH", updatedHigh.getRiskLevel());
        assertEquals(Boolean.TRUE, updatedHigh.getRequiresConfirmation());
        assertEquals("[\"user_offboarding\"]", updatedHigh.getConfusableWith());
        assertEquals("[\"userId\",\"status\"]", updatedHigh.getRequiredSlots());

        // 跨租户拦截
        TenantContext.set(new TenantContext.Ctx(2L, 200L));
        when(classMapper.selectById(2L, 10L)).thenReturn(null);
        assertThrows(BusinessException.class, () -> bindingService.saveDataBinding(
                new OntologyDtos.DataBindingReq(null, 10L, "data-warehouse", "t", "id", "name", null, null, null, true)));
    }

    @Test
    void createClassShouldUseConfiguredInitialApprovalStatus() {
        when(classMapper.insert(any())).thenReturn(1);

        modelService.createClass(new OntologyDtos.ClassReq(null, 0L, "CustomerX", "客户X", null, false, null));

        ArgumentCaptor<OntClass> captor = ArgumentCaptor.forClass(OntClass.class);
        verify(classMapper).insert(captor.capture());
        assertEquals("DRAFT", captor.getValue().getApprovalStatus());
    }

    @Test
    void createClassShouldFailWhenInitialApprovalStatusNotConfigured() {
        properties.getApproval().setStatuses(List.of());

        BusinessException ex = assertThrows(BusinessException.class, () ->
                modelService.createClass(new OntologyDtos.ClassReq(null, 0L, "CustomerX", "客户X", null, false, null)));

        assertEquals(500, ex.getCode());
        verify(classMapper, never()).insert(any());
    }

    @Test
    void updateClassShouldRejectUnknownApprovalStatus() {
        OntClass existing = new OntClass();
        existing.setId(10L);
        existing.setTenantId(1L);
        existing.setCode("Customer");
        existing.setApprovalStatus("DRAFT");
        when(classMapper.selectById(1L, 10L)).thenReturn(existing);

        BusinessException ex = assertThrows(BusinessException.class, () ->
                modelService.updateClass(new OntologyDtos.ClassReq(
                        10L, 0L, "Customer", "客户", null, false, "ARCHIVED")));

        assertEquals(400, ex.getCode());
        assertEquals("DRAFT", existing.getApprovalStatus(), "非法状态不得写入实体");
        verify(classMapper, never()).update(any());
    }

    @Test
    void updateClassShouldApplyApprovalStatusAndEvictSemanticCache() {
        OntClass existing = new OntClass();
        existing.setId(10L);
        existing.setTenantId(1L);
        existing.setCode("Customer");
        existing.setApprovalStatus("DRAFT");
        when(classMapper.selectById(1L, 10L)).thenReturn(existing);

        modelService.updateClass(new OntologyDtos.ClassReq(
                10L, 0L, "Customer", "客户", null, false, "approved"));

        assertEquals("APPROVED", existing.getApprovalStatus());
        verify(classMapper).update(existing);
        verify(cacheService).evict(1L, "Customer");
    }
}
