package com.aidemo.api.warehouse.support;

import com.aidemo.api.warehouse.entity.DwDatasetFieldMeta;
import com.aidemo.api.warehouse.vo.DatasetFieldVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SemanticRoleResolverTest {

    private static DatasetFieldVO field(String type, String groupType, Integer primary) {
        DatasetFieldVO vo = new DatasetFieldVO();
        vo.setType(type);
        vo.setGroupType(groupType);
        vo.setIsPrimary(primary);
        return vo;
    }

    private static DwDatasetFieldMeta meta(String semanticRole) {
        DwDatasetFieldMeta meta = new DwDatasetFieldMeta();
        meta.setSemanticRole(semanticRole);
        return meta;
    }

    @Test
    @DisplayName("合法声明优先，来源为 DECLARED")
    void declaredRoleWins() {
        DwDatasetFieldMeta meta = meta("uri");

        assertEquals("URI", SemanticRoleResolver.resolveRole("col_a", field("VARCHAR", "d", 0), meta));
        assertEquals(SemanticRoleResolver.ROLE_SOURCE_DECLARED, SemanticRoleResolver.resolveRoleSource(meta));
    }

    @Test
    @DisplayName("未声明时按类型/名称推断，来源为 INFERRED")
    void inferredWhenNoDeclaration() {
        assertEquals("TIME", SemanticRoleResolver.resolveRole("create_time", field("DATETIME", "d", 0), null));
        assertEquals("METRIC", SemanticRoleResolver.resolveRole("amount", field("DECIMAL(18,2)", "q", 0), null));
        assertEquals("DIMENSION", SemanticRoleResolver.resolveRole("user_id", field("BIGINT", "q", 1), null));
        assertEquals(SemanticRoleResolver.ROLE_SOURCE_INFERRED, SemanticRoleResolver.resolveRoleSource(null));
    }

    @Test
    @DisplayName("有枚举值的字段未声明时推断为 ENUM")
    void enumValuesInferEnumRole() {
        DwDatasetFieldMeta meta = new DwDatasetFieldMeta();
        meta.setEnumValues("[\"A\",\"B\"]");

        assertEquals("ENUM", SemanticRoleResolver.resolveRole("status", field("VARCHAR", "d", 0), meta));
        assertEquals(SemanticRoleResolver.ROLE_SOURCE_INFERRED, SemanticRoleResolver.resolveRoleSource(meta));
    }

    @Test
    @DisplayName("非法历史声明按未声明处理，不打断查询")
    void illegalStoredValueFallsBackToInference() {
        DwDatasetFieldMeta meta = meta("NOT_A_ROLE");

        assertNull(SemanticRoleResolver.declaredRole(meta));
        assertEquals("DIMENSION", SemanticRoleResolver.resolveRole("remark", field("VARCHAR", "d", 0), meta));
        assertEquals(SemanticRoleResolver.ROLE_SOURCE_INFERRED, SemanticRoleResolver.resolveRoleSource(meta));
    }
}
