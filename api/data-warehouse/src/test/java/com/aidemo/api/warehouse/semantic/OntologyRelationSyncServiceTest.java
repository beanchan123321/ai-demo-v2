package com.aidemo.api.warehouse.semantic;

import com.aidemo.api.warehouse.entity.DwDatasetJoin;
import com.aidemo.api.warehouse.mapper.DwDatasetJoinMapper;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemModel;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemRelation;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemModelMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemRelationMapper;
import com.aidemo.api.warehouse.semantic.sync.OntologyRelationSyncService;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.aidemo.common.util.IdUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OntologyRelationSyncServiceTest {

    @Mock
    private SemModelMapper modelMapper;
    @Mock
    private SemRelationMapper relationMapper;
    @Mock
    private DwDatasetJoinMapper datasetJoinMapper;

    private OntologyRelationSyncService service;

    @BeforeEach
    void setUp() {
        new IdUtil().setIdGenerator(new SnowflakeIdGenerator(0, 0));
        service = new OntologyRelationSyncService(
                modelMapper, relationMapper, datasetJoinMapper, new ObjectMapper(),
                "http://ontology-service:8095", "test-token");
    }

    @Test
    void importFromOntologyShouldCreateDisabledRelationWithInferredJoinKeys() {
        SemModel deptModel = new SemModel();
        deptModel.setId(10L);
        deptModel.setDatasetId(1001L);
        deptModel.setOntologyObjectCode("SysDepartment");
        deptModel.setPrimaryKeyCol("id");

        SemModel auditModel = new SemModel();
        auditModel.setId(11L);
        auditModel.setDatasetId(1002L);
        auditModel.setOntologyObjectCode("SysAudit");
        auditModel.setPrimaryKeyCol("id");

        when(modelMapper.selectList(null, null)).thenReturn(List.of(deptModel, auditModel));
        when(relationMapper.countByCode("ont_dept_has_audit", null)).thenReturn(0);

        DwDatasetJoin dsJoin = new DwDatasetJoin();
        dsJoin.setDatasetId(1001L);
        dsJoin.setJoinDatasetId(1002L);
        dsJoin.setJoinCondition("a.id = b.dept_id");
        when(datasetJoinMapper.selectByDatasetId(1001L)).thenReturn(List.of(dsJoin));

        String catalogJson = "{\"code\":200,\"data\":{\"classes\":[{\"id\":1,\"code\":\"SysDepartment\"},{\"id\":2,\"code\":\"SysAudit\"}]}}";
        String relationsJson = "{\"code\":200,\"data\":[{\"id\":50,\"code\":\"dept_has_audit\",\"sourceClassId\":1,\"targetClassId\":2},{\"id\":51,\"code\":\"unmapped_link\",\"sourceClassId\":1,\"targetClassId\":999}]}";

        OntologyRelationSyncService.ImportResult res = service.importFromPayloads(catalogJson, relationsJson, "bean");
        assertEquals(2, res.totalFetched());
        assertEquals(1, res.importedCount());
        assertEquals(1, res.skippedCount());

        SemRelation rel = res.importedRelations().get(0);
        assertEquals("DISABLED", rel.getStatus());
        assertEquals("ONTOLOGY_SYNC", rel.getSourceType());
        assertEquals("dept_has_audit", rel.getOntologyLinkCode());
        assertTrue(rel.getJoinKeysJson().contains("\"leftCol\":\"id\""));
        assertTrue(rel.getJoinKeysJson().contains("\"rightCol\":\"dept_id\""));
        verify(relationMapper).insert(rel);
    }
}
