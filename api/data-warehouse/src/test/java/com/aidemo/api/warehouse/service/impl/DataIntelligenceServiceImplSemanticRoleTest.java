package com.aidemo.api.warehouse.service.impl;

import com.aidemo.api.warehouse.entity.DwDatasetFieldMeta;
import com.aidemo.api.warehouse.mapper.DwDatasetDigestMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMetaMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetRecommendMapper;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.aidemo.common.util.IdUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DataIntelligenceServiceImplSemanticRoleTest {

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

    private static DwDatasetFieldMeta existing(String fieldName, String semanticRole) {
        DwDatasetFieldMeta meta = new DwDatasetFieldMeta();
        meta.setDatasetId(10L);
        meta.setFieldName(fieldName);
        meta.setSemanticRole(semanticRole);
        return meta;
    }

    private static DwDatasetFieldMeta incoming(String fieldName, String semanticRole) {
        DwDatasetFieldMeta meta = new DwDatasetFieldMeta();
        meta.setDatasetId(10L);
        meta.setFieldName(fieldName);
        meta.setDisplayName("display-" + fieldName);
        meta.setSemanticRole(semanticRole);
        return meta;
    }

    @Test
    void shouldKeepDeclaredSemanticRoleWhenAiRegenerationOmitsIt() {
        when(fieldMetaMapper.selectByDatasetId(10L))
                .thenReturn(List.of(existing("user_name", "PERSON_NAME"), existing("page_url", "URI")));

        newService().saveFieldMetas(List.of(incoming("USER_NAME", null), incoming("page_url", "  ")));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<DwDatasetFieldMeta>> captor = ArgumentCaptor.forClass(List.class);
        verify(fieldMetaMapper).deleteByDatasetId(10L);
        verify(fieldMetaMapper).batchInsert(captor.capture());
        List<DwDatasetFieldMeta> saved = captor.getValue();
        assertEquals("PERSON_NAME", saved.get(0).getSemanticRole());
        assertEquals("URI", saved.get(1).getSemanticRole());
        assertEquals("display-USER_NAME", saved.get(0).getDisplayName());
    }

    @Test
    void shouldPreferIncomingSemanticRoleOverDeclaredOne() {
        when(fieldMetaMapper.selectByDatasetId(10L)).thenReturn(List.of(existing("user_name", "PERSON_NAME")));

        newService().saveFieldMetas(List.of(incoming("user_name", "PERSON_ID")));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<DwDatasetFieldMeta>> captor = ArgumentCaptor.forClass(List.class);
        verify(fieldMetaMapper).batchInsert(captor.capture());
        assertEquals("PERSON_ID", captor.getValue().get(0).getSemanticRole());
    }

    @Test
    void shouldNotInventSemanticRoleForUndeclaredField() {
        when(fieldMetaMapper.selectByDatasetId(10L)).thenReturn(List.of(existing("user_name", "PERSON_NAME")));

        newService().saveFieldMetas(List.of(incoming("order_amount", null)));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<DwDatasetFieldMeta>> captor = ArgumentCaptor.forClass(List.class);
        verify(fieldMetaMapper).batchInsert(captor.capture());
        assertNull(captor.getValue().get(0).getSemanticRole());
    }

    @Test
    void shouldSkipPersistenceWhenMetaListEmpty() {
        newService().saveFieldMetas(List.of());

        verify(fieldMetaMapper, never()).deleteByDatasetId(org.mockito.ArgumentMatchers.anyLong());
        verify(fieldMetaMapper, never()).batchInsert(anyList());
    }
}
