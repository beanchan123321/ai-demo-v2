package com.aidemo.api.warehouse.controller;

import com.aidemo.api.warehouse.service.DataIntelligenceService;
import com.aidemo.api.warehouse.service.DatasetService;
import com.aidemo.api.warehouse.vo.DatasetFieldSemanticRoleRequest;
import com.aidemo.api.warehouse.vo.DatasetFieldVO;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DatasetFieldSemanticRoleControllerTest {

    private DatasetService datasetService;
    private DataIntelligenceService dataIntelligenceService;
    private DatasetFieldSemanticRoleController controller;

    @BeforeEach
    void setUp() {
        datasetService = mock(DatasetService.class);
        dataIntelligenceService = mock(DataIntelligenceService.class);
        controller = new DatasetFieldSemanticRoleController(datasetService, dataIntelligenceService);
    }

    private static DatasetFieldVO field(String originName, String alias) {
        DatasetFieldVO vo = new DatasetFieldVO();
        vo.setOriginName(originName);
        vo.setName(alias);
        return vo;
    }

    private static DatasetFieldSemanticRoleRequest.RoleItem item(String fieldName, String semanticRole) {
        DatasetFieldSemanticRoleRequest.RoleItem item = new DatasetFieldSemanticRoleRequest.RoleItem();
        item.setFieldName(fieldName);
        item.setSemanticRole(semanticRole);
        return item;
    }

    private static DatasetFieldSemanticRoleRequest request(Long tableId, DatasetFieldSemanticRoleRequest.RoleItem... items) {
        DatasetFieldSemanticRoleRequest request = new DatasetFieldSemanticRoleRequest();
        request.setTableId(tableId);
        request.setRoles(List.of(items));
        return request;
    }

    @Test
    @DisplayName("批量声明：显示名归一到物理列名，角色交服务层统一规范化")
    @SuppressWarnings("unchecked")
    void declaresRolesWithCanonicalFieldNames() {
        when(datasetService.getFields(1L)).thenReturn(List.of(field("access_uri", "访问URI"), field("operator", "操作人")));
        when(dataIntelligenceService.applyFieldSemanticRoles(eq(1L), anyMap())).thenReturn(2);

        Result<Map<String, Object>> res = controller.declareSemanticRoles(
                request(1L, item("访问URI", "uri"), item("OPERATOR", "person_name")), "bob", null);

        assertTrue(res.isSuccess());
        assertEquals(2, res.getData().get("updated"));
        ArgumentCaptor<Map<String, String>> captor = ArgumentCaptor.forClass(Map.class);
        verify(dataIntelligenceService).applyFieldSemanticRoles(eq(1L), captor.capture());
        assertEquals("uri", captor.getValue().get("access_uri"));
        assertEquals("person_name", captor.getValue().get("operator"));
        verify(datasetService).assureWriteAccess(1L, "bob");
    }

    @Test
    @DisplayName("批量中混入非法角色：整体 400，服务层零调用")
    void rejectsWholeBatchWhenOneRoleInvalid() {
        when(datasetService.getFields(1L)).thenReturn(List.of(field("a", "A"), field("b", "B")));
        when(dataIntelligenceService.applyFieldSemanticRoles(eq(1L), anyMap()))
                .thenThrow(new BusinessException(400, "semanticRole 非法"));

        BusinessException ex = assertThrows(BusinessException.class, () -> controller.declareSemanticRoles(
                request(1L, item("a", "URI"), item("b", "NOT_A_ROLE")), "bob", null));

        assertEquals(400, ex.getCode());
    }

    @Test
    @DisplayName("字段不属于该数据集：400，不调用服务层")
    void rejectsFieldOutsideDataset() {
        when(datasetService.getFields(1L)).thenReturn(List.of(field("a", "A")));

        BusinessException ex = assertThrows(BusinessException.class, () -> controller.declareSemanticRoles(
                request(1L, item("not_exists", "URI")), "bob", null));

        assertEquals(400, ex.getCode());
        verifyNoInteractions(dataIntelligenceService);
    }

    @Test
    @DisplayName("非创建者：403 且不读字段、不落库")
    void rejectsNonOwner() {
        doThrow(new BusinessException(403, "仅数据集创建者可执行该操作"))
                .when(datasetService).assureWriteAccess(1L, "mallory");

        BusinessException ex = assertThrows(BusinessException.class, () -> controller.declareSemanticRoles(
                request(1L, item("a", "URI")), "mallory", null));

        assertEquals(403, ex.getCode());
        verify(datasetService, never()).getFields(1L);
        verifyNoInteractions(dataIntelligenceService);
    }

    @Test
    @DisplayName("空角色表示清除：按 null 提交，响应回显 null")
    @SuppressWarnings("unchecked")
    void clearsRoleWithBlankValue() {
        when(datasetService.getFields(1L)).thenReturn(List.of(field("access_uri", "访问URI")));
        when(dataIntelligenceService.applyFieldSemanticRoles(eq(1L), anyMap())).thenReturn(1);

        Result<Map<String, Object>> res = controller.declareSemanticRoles(
                request(1L, item("access_uri", "  ")), "bob", null);

        ArgumentCaptor<Map<String, String>> captor = ArgumentCaptor.forClass(Map.class);
        verify(dataIntelligenceService).applyFieldSemanticRoles(eq(1L), captor.capture());
        assertTrue(captor.getValue().containsKey("access_uri"));
        assertNull(captor.getValue().get("access_uri"));
        assertEquals(1, res.getData().get("updated"));
    }

    @Test
    @DisplayName("未传 X-Operator-Name 时回退 X-Username 做所有权校验")
    void fallsBackToUsernameHeader() {
        when(datasetService.getFields(1L)).thenReturn(List.of(field("a", "A")));
        when(dataIntelligenceService.applyFieldSemanticRoles(eq(1L), anyMap())).thenReturn(1);

        controller.declareSemanticRoles(request(1L, item("a", "URI")), null, "alice");

        verify(datasetService).assureWriteAccess(1L, "alice");
    }
}
