package com.aidemo.api.warehouse.seatunnel;

import com.aidemo.api.warehouse.config.DorisConfig;
import com.aidemo.api.warehouse.config.SeaTunnelConfig;
import com.aidemo.api.warehouse.entity.DwSyncTask;
import com.aidemo.api.warehouse.mapper.DwDatasourceMapper;
import com.aidemo.api.warehouse.mapper.DwSeaTunnelJobMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

class SeaTunnelJobManagerExcludeColumnsTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final SeaTunnelJobManager manager;

    SeaTunnelJobManagerExcludeColumnsTest() {
        DorisConfig dorisConfig = new DorisConfig();
        dorisConfig.setJdbcUrl("jdbc:mysql://doris-fe:9030/datahub");
        dorisConfig.setDatabase("datahub");
        dorisConfig.setUsername("root");
        dorisConfig.setPassword("p");
        manager = new SeaTunnelJobManager(new SeaTunnelConfig(), dorisConfig,
                mock(DwDatasourceMapper.class), mock(DwSeaTunnelJobMapper.class));
    }

    private ObjectNode publicPgSourceConfig() throws Exception {
        return (ObjectNode) objectMapper.readTree(
                "{\"host\":\"8.8.8.8\",\"port\":5432,\"database\":\"srcdb\",\"username\":\"u\",\"password\":\"p\"}");
    }

    @Test
    @DisplayName("配置 excludeColumns 时生成 Filter transform 并串联 sink.plugin_input")
    void buildsFilterTransformWhenExcludeColumnsPresent() throws Exception {
        DwSyncTask task = new DwSyncTask();
        task.setId(10L);
        task.setName("sync_sys_user");
        task.setSourceTable("sys_user");
        task.setTargetTable("sys_user");
        task.setSyncMode("cdc");
        task.setExcludeColumns("password,totp_secret");

        ObjectNode job = manager.buildJobConfig(task, publicPgSourceConfig(), "postgresql");
        JsonNode transforms = job.get("transform");
        assertEquals(1, transforms.size());
        JsonNode filter = transforms.get(0);
        assertEquals("Filter", filter.get("plugin_name").asText());
        assertEquals("cdc_source", filter.get("plugin_input").asText());
        assertEquals("cdc_source_filtered", filter.get("plugin_output").asText());
        assertEquals(2, filter.get("exclude_fields").size());
        assertEquals("password", filter.get("exclude_fields").get(0).asText());
        assertEquals("totp_secret", filter.get("exclude_fields").get(1).asText());

        assertEquals("cdc_source_filtered", job.get("sink").get(0).get("plugin_input").asText());
    }

    @Test
    @DisplayName("未配置 excludeColumns 时保持空 transform 且 sink 直连 source")
    void keepsEmptyTransformWhenNoExcludeColumns() throws Exception {
        DwSyncTask task = new DwSyncTask();
        task.setId(11L);
        task.setName("sync_sys_role");
        task.setSourceTable("sys_role");
        task.setTargetTable("sys_role");
        task.setSyncMode("batch");

        ObjectNode job = manager.buildJobConfig(task, publicPgSourceConfig(), "postgresql");
        assertEquals(0, job.get("transform").size());
        assertEquals("batch_source", job.get("sink").get(0).get("plugin_input").asText());
    }
}
