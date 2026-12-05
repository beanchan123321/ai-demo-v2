package com.aidemo.api.warehouse.controller;

import com.aidemo.api.warehouse.service.DataIntelligenceService;
import com.aidemo.api.warehouse.service.DatasetService;
import com.aidemo.api.warehouse.vo.DatasetFieldVO;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class InternalDatasetFieldMetaControllerTest {

    private DatasetService datasetService;
    private DataIntelligenceService dataIntelligenceService;
    private InternalDatasetFieldMetaController controller;

    @BeforeEach
    void setUp() {
        datasetService = mock(DatasetService.class);
        dataIntelligenceService = mock(DataIntelligenceService.class);
        controller = new InternalDatasetFieldMetaController(datasetService, dataIntelligenceService);
    }

    private static DatasetFieldVO field(String originName, String alias) {
        DatasetFieldVO vo = new DatasetFieldVO();
        vo.setOriginName(originName);
        vo.setName(alias);
        return vo;
    }

    @Test
    @DisplayName("声明语义角色：中文别名归一到物理列名，角色统一大写")
    void declaresRoleWithCanonicalFieldName() {
        when(datasetService.getFields(1L)).thenReturn(List.of(field("access_uri", "访问URI")));

        Result<Map<String, Object>> res = controller.declareSemanticRoles(Map.of(
                "datasetId", "1",
                "roles", List.of(Map.of("fieldName", "访问URI", "semanticRole", "uri"))));

        assertTrue(res.isSuccess());
        assertEquals(1, res.getData().get("updated"));
        verify(dataIntelligenceService).declareFieldSemanticRole(1L, "access_uri", "URI");
    }

    @Test
    @DisplayName("一条非法角色即整体拒绝，不写入任何行")
    void rejectsWholeBatchWhenOneRoleInvalid() {
        when(datasetService.getFields(1L)).thenReturn(List.of(field("a", "A"), field("b", "B")));

        assertThrows(BusinessException.class, () -> controller.declareSemanticRoles(Map.of(
                "datasetId", "1",
                "roles", List.of(
                        Map.of("fieldName", "a", "semanticRole", "URI"),
                        Map.of("fieldName", "b", "semanticRole", "NOT_A_ROLE")))));

        verifyNoInteractions(dataIntelligenceService);
    }

    @Test
    @DisplayName("字段不属于该数据集时拒绝")
    void rejectsFieldOutsideDataset() {
        when(datasetService.getFields(1L)).thenReturn(List.of(field("a", "A")));

        assertThrows(BusinessException.class, () -> controller.declareSemanticRoles(Map.of(
                "datasetId", "1",
                "roles", List.of(Map.of("fieldName", "not_exists", "semanticRole", "URI")))));

        verifyNoInteractions(dataIntelligenceService);
    }

    @Test
    @DisplayName("数据集不存在或无字段时返回 404")
    void rejectsUnknownDataset() {
        when(datasetService.getFields(9L)).thenReturn(List.of());

        BusinessException ex = assertThrows(BusinessException.class, () -> controller.declareSemanticRoles(Map.of(
                "datasetId", "9",
                "roles", List.of(Map.of("fieldName", "a", "semanticRole", "URI")))));

        assertEquals(404, ex.getCode());
        verifyNoInteractions(dataIntelligenceService);
    }

    @Test
    @DisplayName("缺少 datasetId 与 roles 时返回 400")
    void rejectsMissingInput() {
        assertEquals(400, assertThrows(BusinessException.class,
                () -> controller.declareSemanticRoles(Map.of("roles", List.of()))).getCode());
        assertEquals(400, assertThrows(BusinessException.class,
                () -> controller.declareSemanticRoles(Map.of("datasetId", "1"))).getCode());
    }
}
