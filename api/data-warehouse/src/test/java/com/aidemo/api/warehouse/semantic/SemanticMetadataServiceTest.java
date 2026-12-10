package com.aidemo.api.warehouse.semantic;

import com.aidemo.api.warehouse.entity.DwDatasetFieldMeta;
import com.aidemo.api.warehouse.entity.DwDatasetRecommend;
import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.aidemo.api.warehouse.semantic.metadata.dto.SemanticMetadataDtos.ApprovalReq;
import com.aidemo.api.warehouse.semantic.metadata.dto.SemanticMetadataDtos.InitFromDatasetReq;
import com.aidemo.api.warehouse.semantic.metadata.dto.SemanticMetadataDtos.InitFromDatasetResp;
import com.aidemo.api.warehouse.semantic.metadata.dto.SemanticMetadataDtos.RelationStatusReq;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemDimension;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemGoldenQa;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemMetric;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemModel;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemRelation;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemDimensionMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemGoldenQaMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemMetricMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemModelMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemRelationMapper;
import com.aidemo.api.warehouse.semantic.metadata.service.SemanticApprovalStatus;
import com.aidemo.api.warehouse.semantic.metadata.service.SemanticMetadataEvent;
import com.aidemo.api.warehouse.semantic.metadata.service.SemanticMetadataService;
import com.aidemo.api.warehouse.service.DataIntelligenceService;
import com.aidemo.api.warehouse.service.DatasetService;
import com.aidemo.api.warehouse.vo.DatasetFieldVO;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.aidemo.common.util.IdUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SemanticMetadataServiceTest {

    @Mock
    private SemModelMapper modelMapper;
    @Mock
    private SemDimensionMapper dimensionMapper;
    @Mock
    private SemMetricMapper metricMapper;
    @Mock
    private SemRelationMapper relationMapper;
    @Mock
    private SemGoldenQaMapper goldenQaMapper;
    @Mock
    private DatasetService datasetService;
    @Mock
    private DataIntelligenceService dataIntelligenceService;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    private SemanticMetadataService service;

    @BeforeEach
    void setUp() {
        new IdUtil().setIdGenerator(new SnowflakeIdGenerator(0, 0));
        service = new SemanticMetadataService(
                modelMapper, dimensionMapper, metricMapper, relationMapper, goldenQaMapper,
                datasetService, dataIntelligenceService, eventPublisher, new ObjectMapper());
    }

    @Test
    void createAndApproveModelShouldFollowStateMachineAndPublishEvent() {
        SemModel model = new SemModel();
        model.setCode("audit_log_model");
        model.setName("审计日志模型");
        model.setDatasetId(1001L);
        model.setPrimaryKeyCol("id");

        when(modelMapper.countByCode("audit_log_model", null)).thenReturn(0);
        when(modelMapper.selectById(any())).thenAnswer(inv -> {
            model.setId(inv.getArgument(0));
            return model;
        });

        SemModel created = service.createModel(model, "bean");
        assertNotNull(created.getId());
        assertEquals(SemanticApprovalStatus.DRAFT, created.getApprovalStatus());
        assertEquals("bean", created.getCreateBy());

        // DRAFT -> PENDING_APPROVAL -> PUBLISHED
        service.transitionModelApproval(new ApprovalReq(created.getId(), SemanticApprovalStatus.PENDING_APPROVAL, "bean"));
        model.setApprovalStatus(SemanticApprovalStatus.PENDING_APPROVAL);
        service.transitionModelApproval(new ApprovalReq(created.getId(), SemanticApprovalStatus.PUBLISHED, "admin"));

        ArgumentCaptor<SemanticMetadataEvent> eventCaptor = ArgumentCaptor.forClass(SemanticMetadataEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertEquals(SemanticMetadataEvent.TYPE_MODEL, eventCaptor.getValue().entityType());
        assertEquals(SemanticMetadataEvent.ACTION_UPSERT, eventCaptor.getValue().action());

        // Illegal transition: PUBLISHED -> REJECTED should fail
        model.setApprovalStatus(SemanticApprovalStatus.PUBLISHED);
        assertThrows(BusinessException.class, () ->
                service.transitionModelApproval(new ApprovalReq(created.getId(), SemanticApprovalStatus.REJECTED, "admin")));
    }

    @Test
    void metricAndDimensionCrudShouldEnforceUniqueness() {
        SemModel model = new SemModel();
        model.setId(10L);
        model.setCode("m1");
        when(modelMapper.selectById(10L)).thenReturn(model);

        SemDimension dim = new SemDimension();
        dim.setModelId(10L);
        dim.setCode("dept_id");
        dim.setName("部门ID");
        dim.setDimType("ENTITY_ID");
        dim.setExpr("dept_id");
        when(dimensionMapper.countByModelAndCode(10L, "dept_id", null)).thenReturn(1);
        assertThrows(BusinessException.class, () -> service.createDimension(dim, "bean"));

        SemMetric metric = new SemMetric();
        metric.setCode("high_risk_cnt");
        metric.setName("高风险次数");
        metric.setMetricType("DERIVED");
        metric.setModelId(10L);
        metric.setAggType("COUNT");
        metric.setAggExpr("id");
        when(metricMapper.countByCode("high_risk_cnt", null)).thenReturn(0);
        when(metricMapper.selectById(any())).thenAnswer(inv -> {
            metric.setId(inv.getArgument(0));
            return metric;
        });

        SemMetric saved = service.createMetric(metric, "bean");
        assertEquals(SemanticApprovalStatus.DRAFT, saved.getApprovalStatus());
    }

    @Test
    void relationActivationRequiresValidCardinalityAndJoinKeys() {
        SemRelation rel = new SemRelation();
        rel.setId(99L);
        rel.setCode("rel_audit_dept");
        rel.setLeftModelId(1L);
        rel.setRightModelId(2L);
        rel.setStatus("DISABLED");

        when(relationMapper.selectById(99L)).thenReturn(rel);

        // Missing cardinality & joinKeysJson -> reject ACTIVE
        assertThrows(BusinessException.class, () ->
                service.updateRelationStatus(new RelationStatusReq(99L, "ACTIVE", "bean")));

        // Invalid JSON -> reject ACTIVE
        rel.setCardinality("N:1");
        rel.setJoinKeysJson("[]");
        assertThrows(BusinessException.class, () ->
                service.updateRelationStatus(new RelationStatusReq(99L, "ACTIVE", "bean")));

        // Valid -> succeed
        rel.setJoinKeysJson("[{\"leftCol\":\"dept_id\",\"rightCol\":\"id\"}]");
        service.updateRelationStatus(new RelationStatusReq(99L, "ACTIVE", "bean"));
        verify(relationMapper).updateStatus(99L, "ACTIVE", "bean");
    }

    @Test
    void initFromDatasetShouldBuildModelAndDimensions() {
        DwDatasetTable table = new DwDatasetTable();
        table.setId(1001L);
        table.setName("安全审计日志");
        table.setDeleted(0);

        DatasetFieldVO fId = new DatasetFieldVO();
        fId.setOriginName("id");
        fId.setName("主键");
        fId.setGroupType("d");
        fId.setType("BIGINT");

        DatasetFieldVO fTime = new DatasetFieldVO();
        fTime.setOriginName("stat_date");
        fTime.setName("统计日期");
        fTime.setGroupType("d");
        fTime.setType("DATE");

        DatasetFieldVO fMetric = new DatasetFieldVO();
        fMetric.setOriginName("cost_ms");
        fMetric.setName("耗时");
        fMetric.setGroupType("q");
        fMetric.setType("BIGINT");

        DwDatasetFieldMeta meta = new DwDatasetFieldMeta();
        meta.setFieldName("stat_date");
        meta.setDisplayName("统计日期");
        meta.setSemanticRole("TIME");

        DwDatasetRecommend rec = new DwDatasetRecommend();
        rec.setRecommendedTimeField("stat_date");

        when(datasetService.getEntityById(1001L)).thenReturn(table);
        when(datasetService.getFields(1001L)).thenReturn(List.of(fId, fTime, fMetric));
        when(dataIntelligenceService.getFieldMetas(1001L)).thenReturn(List.of(meta));
        when(dataIntelligenceService.getRecommend(1001L)).thenReturn(rec);
        when(modelMapper.countByCode(eq("sem_ds_1001"), eq(null))).thenReturn(0);
        when(modelMapper.selectById(any())).thenAnswer(inv -> {
            SemModel m = new SemModel();
            m.setId(inv.getArgument(0));
            m.setCode("sem_ds_1001");
            m.setDatasetId(1001L);
            m.setPrimaryKeyCol("id");
            m.setDefaultTimeCol("stat_date");
            m.setApprovalStatus(SemanticApprovalStatus.DRAFT);
            return m;
        });

        InitFromDatasetResp resp = service.initFromDataset(new InitFromDatasetReq(1001L, null, null, "SysAudit", "bean"));
        assertEquals("sem_ds_1001", resp.model().getCode());
        assertEquals("stat_date", resp.model().getDefaultTimeCol());
        assertEquals(2, resp.dimensions().size());
        assertEquals("TIME", resp.dimensions().get(1).getDimType());
    }

    @Test
    void goldenQaCrudShouldWork() {
        SemGoldenQa qa = new SemGoldenQa();
        qa.setQuestion("上月高风险审计次数是多少");
        when(goldenQaMapper.selectById(any())).thenAnswer(inv -> {
            qa.setId(inv.getArgument(0));
            return qa;
        });

        SemGoldenQa saved = service.createGoldenQa(qa, "bean");
        assertEquals("SEMANTIC", saved.getRouteType());
        assertEquals("ACTIVE", saved.getStatus());
    }
}
