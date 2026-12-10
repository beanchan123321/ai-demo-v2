package com.aidemo.api.warehouse.seatunnel;

import com.aidemo.api.warehouse.config.DorisConfig;
import com.aidemo.api.warehouse.config.SeaTunnelConfig;
import com.aidemo.api.warehouse.entity.DwSyncTask;
import com.aidemo.api.warehouse.mapper.DwDatasourceMapper;
import com.aidemo.api.warehouse.mapper.DwSeaTunnelJobMapper;
import com.aidemo.api.warehouse.vo.ColumnPolicyDTO;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class SeaTunnelMaskSqlBuilderTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    @DisplayName("仅 SYNC+EXCLUDE 且 WHITELIST 时生成 FieldMapper 白名单裁剪")
    void buildsFieldMapperForWhitelistWithoutMask() {
        ArrayNode transforms = mapper.createArrayNode();
        List<ColumnPolicyDTO> policies = List.of(
                new ColumnPolicyDTO("id", "SYNC", null, null, "NONE", null),
                new ColumnPolicyDTO("mobile", "SYNC", null, null, "PII", "PHONE"),
                new ColumnPolicyDTO("password", "EXCLUDE", null, null, "CREDENTIAL", "PASSWORD")
        );

        String out = SeaTunnelMaskSqlBuilder.appendTransforms(
                mapper, transforms, "cdc_source", policies, "WHITELIST", List.of(), Map.of());

        assertEquals("cdc_source_mapped", out);
        assertEquals(1, transforms.size());
        JsonNode node = transforms.get(0);
        assertEquals("FieldMapper", node.get("plugin_name").asText());
        assertTrue(node.get("field_mapper").has("id"));
        assertTrue(node.get("field_mapper").has("mobile"));
        assertFalse(node.get("field_mapper").has("password"));
    }

    @Test
    @DisplayName("包含 MASK 规则时生成 NULL 与短串安全的 Sql Transform")
    void buildsNullSafeSqlTransformWhenMaskPresent() {
        ArrayNode transforms = mapper.createArrayNode();
        List<ColumnPolicyDTO> policies = List.of(
                new ColumnPolicyDTO("id", "SYNC", null, null, "NONE", null),
                new ColumnPolicyDTO("mobile", "MASK", "PHONE_MASK", null, "PII", "PHONE"),
                new ColumnPolicyDTO("email", "MASK", "EMAIL_MASK", null, "PII", "EMAIL"),
                new ColumnPolicyDTO("id_card", "MASK", "ID_CARD_MASK", null, "PII", "ID_CARD"),
                new ColumnPolicyDTO("real_name", "MASK", "NAME_MASK", null, "PII", "REAL_NAME"),
                new ColumnPolicyDTO("password", "EXCLUDE", null, null, "CREDENTIAL", "PASSWORD")
        );

        String out = SeaTunnelMaskSqlBuilder.appendTransforms(
                mapper, transforms, "cdc_source", policies, "WHITELIST", List.of(), Map.of());

        assertEquals("cdc_source_masked", out);
        assertEquals(1, transforms.size());
        JsonNode sqlNode = transforms.get(0);
        assertEquals("Sql", sqlNode.get("plugin_name").asText());
        String query = sqlNode.get("query").asText();
        assertTrue(query.contains("IS NULL OR CHAR_LENGTH(TRIM(mobile)) = 0"));
        assertTrue(query.contains("CHAR_LENGTH(mobile) <= 4 THEN '****'"));
        assertTrue(query.contains("POSITION('@' IN email)"));
        assertTrue(query.contains("AS id_card"));
        assertTrue(query.contains("AS real_name"));
        assertFalse(query.contains("password"));
    }

    @Test
    @DisplayName("包含 HASH_SHA256 时串联 DynamicCompile 并注入运行时盐值")
    void buildsDynamicCompileForSha256WithSalt() {
        ArrayNode transforms = mapper.createArrayNode();
        List<ColumnPolicyDTO> policies = List.of(
                new ColumnPolicyDTO("id", "SYNC", null, null, "NONE", null),
                new ColumnPolicyDTO("mobile", "MASK", "HASH_SHA256", Map.of("saltKeyRef", "MY_SALT"), "PII", "PHONE")
        );

        String out = SeaTunnelMaskSqlBuilder.appendTransforms(
                mapper, transforms, "cdc_source", policies, "WHITELIST", List.of(), Map.of("MY_SALT", "secret-salt"));

        assertEquals("cdc_source_masked_hashed", out);
        assertEquals(2, transforms.size());
        assertEquals("Sql", transforms.get(0).get("plugin_name").asText());
        JsonNode dc = transforms.get(1);
        assertEquals("DynamicCompile", dc.get("plugin_name").asText());
        assertTrue(dc.get("source_code").asText().contains("SHA-256"));
        assertTrue(dc.get("source_code").asText().contains("secret-salt"));
    }

    @Test
    @DisplayName("非法字段名与非法盐值引用触发注入拦截")
    void rejectsSqlInjectionInColumnNameOrSaltRef() {
        ArrayNode transforms = mapper.createArrayNode();
        List<ColumnPolicyDTO> badCol = List.of(
                new ColumnPolicyDTO("id; DROP TABLE x", "SYNC", null, null, "NONE", null)
        );
        assertThrows(BusinessException.class, () -> SeaTunnelMaskSqlBuilder.appendTransforms(
                mapper, transforms, "cdc_source", badCol, "WHITELIST", List.of(), Map.of()));

        List<ColumnPolicyDTO> badSalt = List.of(
                new ColumnPolicyDTO("mobile", "MASK", "HASH_SHA256", Map.of("saltKeyRef", "bad;salt"), "PII", "PHONE")
        );
        assertThrows(BusinessException.class, () -> SeaTunnelMaskSqlBuilder.appendTransforms(
                mapper, transforms, "cdc_source", badSalt, "WHITELIST", List.of(), Map.of()));
    }

    @Test
    @DisplayName("多表同步场景按 table_path 生成独立 table_transform")
    void buildsMultiTableTransformsByTablePath() {
        Map<String, List<ColumnPolicyDTO>> byPath = new LinkedHashMap<>();
        byPath.put("app.sys_user", List.of(
                new ColumnPolicyDTO("id", "SYNC", null, null, "NONE", null),
                new ColumnPolicyDTO("mobile", "MASK", "PHONE_MASK", null, "PII", "PHONE")
        ));
        byPath.put("app.sys_order", List.of(
                new ColumnPolicyDTO("id", "SYNC", null, null, "NONE", null),
                new ColumnPolicyDTO("amount", "SYNC", null, null, "NONE", null)
        ));

        ArrayNode arr = SeaTunnelMaskSqlBuilder.buildMultiTableTransforms(mapper, byPath, "WHITELIST");
        assertEquals(2, arr.size());
        assertEquals("app.sys_user", arr.get(0).get("table_path").asText());
        assertTrue(arr.get(0).has("query"));
        assertEquals("app.sys_order", arr.get(1).get("table_path").asText());
        assertTrue(arr.get(1).has("field_mapper"));
    }

    @Test
    @DisplayName("SeaTunnelJobManager 兼容 columnPolicies 与存量 excludeColumns")
    void jobManagerBuildsTransformFromColumnPolicies() throws Exception {
        DorisConfig dorisConfig = new DorisConfig();
        dorisConfig.setJdbcUrl("jdbc:mysql://doris-fe:9030/datahub");
        dorisConfig.setDatabase("datahub");
        dorisConfig.setUsername("root");
        dorisConfig.setPassword("p");
        SeaTunnelJobManager manager = new SeaTunnelJobManager(new SeaTunnelConfig(), dorisConfig,
                mock(DwDatasourceMapper.class), mock(DwSeaTunnelJobMapper.class));

        DwSyncTask task = new DwSyncTask();
        task.setId(99L);
        task.setName("sync_users");
        task.setSourceTable("sys_user");
        task.setTargetTable("sys_user");
        task.setSyncMode("cdc");
        task.setSchemaChangePolicy("WHITELIST");
        task.setColumnPolicies("[{\"columnName\":\"id\",\"action\":\"SYNC\"},{\"columnName\":\"mobile\",\"action\":\"MASK\",\"maskRule\":\"PHONE_MASK\"},{\"columnName\":\"password\",\"action\":\"EXCLUDE\"}]");

        ObjectNode srcCfg = (ObjectNode) mapper.readTree(
                "{\"host\":\"8.8.8.8\",\"port\":5432,\"database\":\"srcdb\",\"username\":\"u\",\"password\":\"p\"}");
        ObjectNode job = manager.buildJobConfig(task, srcCfg, "postgresql");
        assertEquals("cdc_source_masked", job.get("sink").get(0).get("plugin_input").asText());
        assertEquals("Sql", job.get("transform").get(0).get("plugin_name").asText());
    }
}
