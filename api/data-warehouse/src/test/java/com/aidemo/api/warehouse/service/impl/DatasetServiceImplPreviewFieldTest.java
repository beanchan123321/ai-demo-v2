//@AI-GEN:2026-10-21 [NEW] by [GLM] CHB
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3011：移除 setAccessible（buildExplicitSelectList 已改包级可见，同包直调）
package com.aidemo.api.warehouse.service.impl;

import com.aidemo.api.warehouse.entity.DwDatasetField;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DatasetServiceImplPreviewFieldTest {

    @Test
    void usesPhysicalOriginNameInsteadOfEditableDisplayNameForDorisPreview() {
        DatasetServiceImpl service = new DatasetServiceImpl(
                null, null, null, null, new ObjectMapper(), null, null, null, null, null, null, null); //@AI-GEN:2026-10-22 [MOD] by CHB（构造器新增 dataBiClient / monitorRefClient 参数）

        DwDatasetField field = new DwDatasetField();
        field.setId(10L);
        field.setOriginName("meeting_id");
        field.setName("会议编号");
        field.setExtField(0);

        assertEquals("`meeting_id`", service.buildExplicitSelectList(List.of(field)));
    }

    @Test
    void buildsReferencedPreviewColumnUsingDerivedColumnAlias() {
        DatasetServiceImpl service = new DatasetServiceImpl(
                null, null, null, null, new ObjectMapper(), null, null, null, null, null, null, null); //@AI-GEN:2026-10-22 [MOD] by CHB（构造器新增 dataBiClient / monitorRefClient 参数）

        DwDatasetField physical = new DwDatasetField();
        physical.setId(11L);
        physical.setOriginName("meeting_id");
        physical.setName("会议编号");
        physical.setExtField(0);
        DwDatasetField reference = new DwDatasetField();
        reference.setId(12L);
        reference.setOriginName("[11]");
        reference.setName("会议编号副本");
        reference.setExtField(2);

        assertEquals("`meeting_id`, (`meeting_id`) AS `c_12`",
                service.buildExplicitSelectList(List.of(physical, reference)));
    }

    @Test
    void buildsCalculatedPreviewColumnFromConfiguredExpression() {
        DatasetServiceImpl service = new DatasetServiceImpl(
                null, null, null, null, new ObjectMapper(), null, null, null, null, null, null, null); //@AI-GEN:2026-10-22 [MOD] by CHB（构造器新增 dataBiClient / monitorRefClient 参数）

        DwDatasetField field = new DwDatasetField();
        field.setId(123L);
        field.setOriginName("`attendee_count` + 1");
        field.setName("参会人数加一");
        field.setExtField(1);

        assertEquals("(`attendee_count` + 1) AS `c_123`", service.buildExplicitSelectList(List.of(field)));
    }
}
