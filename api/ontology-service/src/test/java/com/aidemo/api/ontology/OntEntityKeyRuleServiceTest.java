package com.aidemo.api.ontology;

import com.aidemo.api.ontology.config.TenantContext;
import com.aidemo.api.ontology.dto.EntityBindingDtos;
import com.aidemo.api.ontology.entity.OntClass;
import com.aidemo.api.ontology.entity.OntDataBinding;
import com.aidemo.api.ontology.entity.OntEntityKeyRule;
import com.aidemo.api.ontology.mapper.OntBindingMapper;
import com.aidemo.api.ontology.mapper.OntClassMapper;
import com.aidemo.api.ontology.mapper.OntEntityKeyRuleMapper;
import com.aidemo.api.ontology.service.OntEntityKeyRuleService;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OntEntityKeyRuleServiceTest {

    @Mock
    private OntEntityKeyRuleMapper ruleMapper;
    @Mock
    private OntBindingMapper bindingMapper;
    @Mock
    private OntClassMapper classMapper;

    private OntEntityKeyRuleService service;

    @BeforeEach
    void setUp() {
        TenantContext.set(new TenantContext.Ctx(1L, 10L));
        service = new OntEntityKeyRuleService(ruleMapper, bindingMapper, classMapper,
                new SnowflakeIdGenerator(1, 1), new ObjectMapper());
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void getEntityBindingShouldMergeRuleAndDataBinding() {
        OntClass clazz = new OntClass();
        clazz.setId(100L);
        clazz.setCode("Employee");
        when(classMapper.selectByCodeWithBaseline(1L, "Employee")).thenReturn(List.of(clazz));

        OntEntityKeyRule rule = new OntEntityKeyRule();
        rule.setClassId(100L);
        rule.setIdStrategy("ALIAS_RESOLVE");
        rule.setSensitivity("HIGH");
        rule.setEnabled(true);
        when(ruleMapper.findByClass(1L, 100L)).thenReturn(rule);

        OntDataBinding db = new OntDataBinding();
        db.setDatasetOrTable("ds:20");
        db.setPrimaryKeyField("emp_no");
        db.setDisplayField("emp_name");
        db.setRowScopeField("dept_id");
        db.setMaskRuleCodesJson("[\"PHONE_MASK\"]");
        db.setEnabled(true);
        when(bindingMapper.listDataBindings(1L, 100L)).thenReturn(List.of(db));

        EntityBindingDtos.EntityBindingVO vo = service.getEntityBinding("Employee");
        assertEquals("Employee", vo.classCode());
        assertEquals("ALIAS_RESOLVE", vo.idStrategy());
        assertEquals("emp_no", vo.primaryKeyField());
        assertEquals("emp_name", vo.displayField());
        assertEquals(List.of("PHONE_MASK"), vo.maskRuleCodes());
    }

    @Test
    void missingRuleShouldThrow404InsteadOfGuessing() {
        OntClass clazz = new OntClass();
        clazz.setId(101L);
        clazz.setCode("UnboundClass");
        when(classMapper.selectByCodeWithBaseline(1L, "UnboundClass")).thenReturn(List.of(clazz));
        when(ruleMapper.findByClass(1L, 101L)).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.getEntityBinding("UnboundClass"));
        assertEquals(404, ex.getCode());
    }
}
