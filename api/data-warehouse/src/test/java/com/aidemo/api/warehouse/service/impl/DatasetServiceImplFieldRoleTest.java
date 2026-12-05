package com.aidemo.api.warehouse.service.impl;

import com.aidemo.api.warehouse.client.DataBiClient;
import com.aidemo.api.warehouse.client.MonitorRefClient;
import com.aidemo.api.warehouse.config.DorisConfig;
import com.aidemo.api.warehouse.entity.DwDatasetField;
import com.aidemo.api.warehouse.entity.DwDatasetFieldMeta;
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMetaMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetTableMapper;
import com.aidemo.api.warehouse.mapper.DwDatasourceMapper;
import com.aidemo.api.warehouse.mapper.DwPublishedApiMapper;
import com.aidemo.api.warehouse.provider.ProviderFactory;
import com.aidemo.api.warehouse.service.PublishedApiParamGuard;
import com.aidemo.api.warehouse.service.SqlParamInjector;
import com.aidemo.api.warehouse.support.SemanticRoleResolver;
import com.aidemo.api.warehouse.util.BiSqlValidator;
import com.aidemo.api.warehouse.vo.DatasetFieldVO;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 数据集管理页字段列表的语义角色装配：声明优先、推断兜底，来源标记正确。
 */
@ExtendWith(MockitoExtension.class)
class DatasetServiceImplFieldRoleTest {

    @Mock
    private DwDatasetTableMapper tableMapper;

    @Mock
    private DwDatasetFieldMapper fieldMapper;

    @Mock
    private DwDatasetFieldMetaMapper fieldMetaMapper;

    private DatasetServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DatasetServiceImpl(
                tableMapper, fieldMapper, mock(DwDatasourceMapper.class), mock(ProviderFactory.class),
                new ObjectMapper(), mock(BiSqlValidator.class), mock(SqlParamInjector.class),
                mock(DorisConfig.class), mock(DwPublishedApiMapper.class),
                new PublishedApiParamGuard(new ObjectMapper()), mock(DataBiClient.class),
                mock(MonitorRefClient.class), fieldMetaMapper);
    }

    private static DwDatasetField field(String originName, String displayName, String type, String groupType) {
        DwDatasetField field = new DwDatasetField();
        field.setTableId(1L);
        field.setOriginName(originName);
        field.setName(displayName);
        field.setType(type);
        field.setGroupType(groupType);
        field.setExtField(0);
        return field;
    }

    private static DwDatasetFieldMeta meta(String fieldName, String semanticRole) {
        DwDatasetFieldMeta meta = new DwDatasetFieldMeta();
        meta.setDatasetId(1L);
        meta.setFieldName(fieldName);
        meta.setSemanticRole(semanticRole);
        return meta;
    }

    private static DatasetFieldVO find(List<DatasetFieldVO> fields, String originName) {
        return fields.stream()
                .filter(f -> originName.equals(f.getOriginName()))
                .findFirst()
                .orElseThrow();
    }

    @Test
    @DisplayName("已声明字段返回 DECLARED，未声明字段返回 INFERRED")
    void mixesDeclaredAndInferredRoles() {
        when(fieldMapper.selectByTableId(1L)).thenReturn(List.of(
                field("access_uri", "访问URI", "VARCHAR", "d"),
                field("create_time", "创建时间", "DATETIME", "d")));
        when(fieldMetaMapper.selectByDatasetId(1L)).thenReturn(List.of(meta("access_uri", "URI")));

        List<DatasetFieldVO> fields = service.getFields(1L);

        DatasetFieldVO declared = find(fields, "access_uri");
        assertEquals("URI", declared.getSemanticRole());
        assertEquals(SemanticRoleResolver.ROLE_SOURCE_DECLARED, declared.getRoleSource());
        DatasetFieldVO inferred = find(fields, "create_time");
        assertEquals("TIME", inferred.getSemanticRole());
        assertEquals(SemanticRoleResolver.ROLE_SOURCE_INFERRED, inferred.getRoleSource());
    }

    @Test
    @DisplayName("元数据列名大小写不一致时仍能匹配声明")
    void matchesDeclarationCaseInsensitively() {
        when(fieldMapper.selectByTableId(1L)).thenReturn(List.of(field("access_uri", "访问URI", "VARCHAR", "d")));
        when(fieldMetaMapper.selectByDatasetId(1L)).thenReturn(List.of(meta("ACCESS_URI", "uri")));

        DatasetFieldVO vo = service.getFields(1L).get(0);

        assertEquals("URI", vo.getSemanticRole());
        assertEquals(SemanticRoleResolver.ROLE_SOURCE_DECLARED, vo.getRoleSource());
    }

    @Test
    @DisplayName("字段元数据一次批量读取，不按字段 N+1 查询")
    void readsFieldMetaInOneBatch() {
        when(fieldMapper.selectByTableId(1L)).thenReturn(List.of(
                field("a", "A", "VARCHAR", "d"),
                field("b", "B", "VARCHAR", "d"),
                field("c", "C", "VARCHAR", "d")));
        when(fieldMetaMapper.selectByDatasetId(1L)).thenReturn(List.of());

        List<DatasetFieldVO> fields = service.getFields(1L);

        assertEquals(3, fields.size());
        verify(fieldMetaMapper, times(1)).selectByDatasetId(1L);
        assertTrue(fields.stream()
                .allMatch(f -> SemanticRoleResolver.ROLE_SOURCE_INFERRED.equals(f.getRoleSource())));
    }

    @Test
    @DisplayName("无字段时不做元数据查询，直接返回空列表")
    void skipsMetaLookupWhenNoFields() {
        when(fieldMapper.selectByTableId(1L)).thenReturn(List.of());

        assertTrue(service.getFields(1L).isEmpty());
        verify(fieldMetaMapper, times(0)).selectByDatasetId(1L);
    }
}
