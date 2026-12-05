package com.aidemo.api.warehouse.service.impl;

import com.aidemo.api.warehouse.entity.DwDatasetFieldMeta;
import com.aidemo.api.warehouse.mapper.DwDatasetDigestMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMetaMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetRecommendMapper;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.aidemo.common.util.IdUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DataIntelligenceServiceImplBatchRoleTest {

    @Mock
    private DwDatasetDigestMapper digestMapper;

    @Mock
    private DwDatasetFieldMetaMapper fieldMetaMapper;

    @Mock
    private DwDatasetRecommendMapper recommendMapper;

    @BeforeEach
    void setUpIdGenerator() {
        new IdUtil().setIdGenerator(new SnowflakeIdGenerator(1, 1));
    }

    private DataIntelligenceServiceImpl newService() {
        return new DataIntelligenceServiceImpl(digestMapper, fieldMetaMapper, recommendMapper);
    }

    private static Map<String, String> roles(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return map;
    }

    @Test
    @DisplayName("一条非法角色即整体拒绝，不写入任何行")
    void rejectsWholeBatchWhenAnyRoleInvalid() {
        Map<String, String> input = roles("access_uri", "URI", "operator", "NOT_A_ROLE");

        assertThrows(BusinessException.class, () -> newService().applyFieldSemanticRoles(10L, input));

        verifyNoInteractions(fieldMetaMapper);
    }

    @Test
    @DisplayName("空角色表示清除声明，按 null 写入")
    void clearsRoleWhenValueBlank() {
        when(fieldMetaMapper.updateSemanticRole(10L, "access_uri", null)).thenReturn(1);

        int affected = newService().applyFieldSemanticRoles(10L, roles("access_uri", "  "));

        assertEquals(1, affected);
        verify(fieldMetaMapper).updateSemanticRole(10L, "access_uri", null);
    }

    @Test
    @DisplayName("元数据行不存在时新建一行并写入角色")
    void insertsMetaRowWhenMissing() {
        when(fieldMetaMapper.updateSemanticRole(10L, "access_uri", "URI")).thenReturn(0);
        when(fieldMetaMapper.insert(any(DwDatasetFieldMeta.class))).thenReturn(1);

        int affected = newService().applyFieldSemanticRoles(10L, roles("access_uri", "uri"));

        assertEquals(1, affected);
        ArgumentCaptor<DwDatasetFieldMeta> captor = ArgumentCaptor.forClass(DwDatasetFieldMeta.class);
        verify(fieldMetaMapper).insert(captor.capture());
        assertEquals("access_uri", captor.getValue().getFieldName());
        assertEquals("URI", captor.getValue().getSemanticRole());
        assertEquals(10L, captor.getValue().getDatasetId());
    }

    @Test
    @DisplayName("清除不存在的声明时不新建行")
    void doesNotInsertWhenClearingMissingDeclaration() {
        when(fieldMetaMapper.updateSemanticRole(10L, "access_uri", null)).thenReturn(0);

        int affected = newService().applyFieldSemanticRoles(10L, roles("access_uri", null));

        assertEquals(0, affected);
        verify(fieldMetaMapper, never()).insert(any(DwDatasetFieldMeta.class));
    }

    @Test
    @DisplayName("空入参不触发任何写操作")
    void skipsEmptyInput() {
        assertEquals(0, newService().applyFieldSemanticRoles(10L, Map.of()));
        verify(fieldMetaMapper, never()).updateSemanticRole(anyLong(), anyString(), nullable(String.class));
    }

    @Test
    @DisplayName("清除声明保留既有元数据，只把角色置空")
    void clearSingleRoleKeepsMeta() {
        when(fieldMetaMapper.updateSemanticRole(10L, "access_uri", null)).thenReturn(1);

        boolean cleared = newService().clearFieldSemanticRole(10L, " access_uri ");

        assertTrue(cleared);
        verify(fieldMetaMapper).updateSemanticRole(10L, "access_uri", null);
    }
}
