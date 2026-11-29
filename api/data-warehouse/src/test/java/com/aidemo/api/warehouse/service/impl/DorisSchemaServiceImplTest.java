// by [GLM] CHB
// by [GLM] CHB - Sonar S3398：createField 仅被 formatColumnDef 用例使用，移入 FormatColumnDefTests 嵌套类
package com.aidemo.api.warehouse.service.impl;
import com.aidemo.api.warehouse.config.DorisConfig;
import com.aidemo.api.warehouse.entity.DwDatasetField;
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetTableMapper;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
/**
 * DorisSchemaServiceImpl 单元测试
 *
 * <p>覆盖场景：
 * <ul>
 *   <li>mapToSqlType: MySQL → Doris 类型映射</li>
 *   <li>formatColumnDef: 合法字段名 → 正常格式化</li>
 *   <li>formatColumnDef: 非法字段名 → 抛 BusinessException</li>
 *   <li>escapeSql: 单引号转义</li>
 *   <li>escapeSql: 反斜杠先于单引号转义（ADV-152 评审 #6）</li>
 *   <li>createDorisTable(旧签名): 抛 UnsupportedOperationException</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DorisSchemaServiceImpl - Doris 表管理测试")
class DorisSchemaServiceImplTest {
    @Mock
    private DorisConfig dorisConfig;
    @Mock
    private DwDatasetTableMapper tableMapper;
    @Mock
    private DwDatasetFieldMapper fieldMapper;
    private DorisSchemaServiceImpl service;
    @BeforeEach
    void setUp() {
        service = new DorisSchemaServiceImpl(dorisConfig, tableMapper, fieldMapper);
    }
    // ═══════════════════════════════════════════════════
    // mapToSqlType
    // ═══════════════════════════════════════════════════
    @Nested
    @DisplayName("mapToSqlType - MySQL → Doris 类型映射")
    class MapToSqlTypeTests {
        @Test
        @DisplayName("deType=1 (DATE) → DATETIME")
        void shouldReturnDatetimeForDateDeType() {
            String result = ReflectionTestUtils.invokeMethod(service, "mapToSqlType", "VARCHAR", 1);
            assertEquals("DATETIME", result);
        }
        @Test
        @DisplayName("deType=2 (INT) → INT")
        void shouldReturnIntForIntDeType() {
            String result = ReflectionTestUtils.invokeMethod(service, "mapToSqlType", "VARCHAR", 2);
            assertEquals("INT", result);
        }
        @Test
        @DisplayName("deType=3 (FLOAT) → DOUBLE")
        void shouldReturnDoubleForFloatDeType() {
            String result = ReflectionTestUtils.invokeMethod(service, "mapToSqlType", "VARCHAR", 3);
            assertEquals("DOUBLE", result);
        }
        @Test
        @DisplayName("type=VARCHAR → STRING")
        void shouldReturnStringForVarchar() {
            String result = ReflectionTestUtils.invokeMethod(service, "mapToSqlType", "VARCHAR(255)", null);
            assertEquals("STRING", result);
        }
        @Test
        @DisplayName("type=TEXT → STRING")
        void shouldReturnStringForText() {
            String result = ReflectionTestUtils.invokeMethod(service, "mapToSqlType", "TEXT", null);
            assertEquals("STRING", result);
        }
        @Test
        @DisplayName("type=INT → INT")
        void shouldReturnIntForIntType() {
            String result = ReflectionTestUtils.invokeMethod(service, "mapToSqlType", "INT", null);
            assertEquals("INT", result);
        }
        @Test
        @DisplayName("type=BIGINT → BIGINT（保留 64 位整数类型）")
        void shouldPreserveBigintType() {
            String result = ReflectionTestUtils.invokeMethod(service, "mapToSqlType", "BIGINT", null);
            assertEquals("BIGINT", result);
        }
        @Test
        @DisplayName("type=DATETIME → DATETIME")
        void shouldReturnDatetimeForDatetimeType() {
            String result = ReflectionTestUtils.invokeMethod(service, "mapToSqlType", "DATETIME", null);
            assertEquals("DATETIME", result);
        }
        @Test
        @DisplayName("type=DOUBLE → DOUBLE")
        void shouldReturnDoubleForDoubleType() {
            String result = ReflectionTestUtils.invokeMethod(service, "mapToSqlType", "DOUBLE", null);
            assertEquals("DOUBLE", result);
        }
        @Test
        @DisplayName("type=DECIMAL → DOUBLE")
        void shouldReturnDoubleForDecimalType() {
            String result = ReflectionTestUtils.invokeMethod(service, "mapToSqlType", "DECIMAL(10,2)", null);
            assertEquals("DOUBLE", result);
        }
        @Test
        @DisplayName("type=BOOLEAN → BOOLEAN")
        void shouldReturnBooleanForBooleanType() {
            String result = ReflectionTestUtils.invokeMethod(service, "mapToSqlType", "BOOLEAN", null);
            assertEquals("BOOLEAN", result);
        }
        @Test
        @DisplayName("type=null → STRING")
        void shouldReturnStringForNullType() {
            String result = ReflectionTestUtils.invokeMethod(service, "mapToSqlType", null, null);
            assertEquals("STRING", result);
        }
        @Test
        @DisplayName("type=空字符串 → STRING")
        void shouldReturnStringForBlankType() {
            String result = ReflectionTestUtils.invokeMethod(service, "mapToSqlType", "  ", null);
            assertEquals("STRING", result);
        }
    }
    // ═══════════════════════════════════════════════════
    // formatColumnDef
    // ═══════════════════════════════════════════════════
    @Nested
    @DisplayName("formatColumnDef - 列定义格式化")
    class FormatColumnDefTests {
        private DwDatasetField createField(String name, String type, Integer deType, String comment) {
            DwDatasetField field = new DwDatasetField();
            field.setName(name);
            field.setType(type);
            field.setDeType(deType);
            field.setComment(comment);
            return field;
        }
        @Test
        @DisplayName("合法字段名 → 正确格式化")
        void shouldFormatValidFieldName() {
            DwDatasetField field = createField("user_name", "VARCHAR(255)", null, "用户名");
            String result = ReflectionTestUtils.invokeMethod(service, "formatColumnDef", field);
            assertNotNull(result);
            assertTrue(result.contains("`user_name`"));
            assertTrue(result.contains("STRING"));
            assertTrue(result.contains("COMMENT"));
            assertTrue(result.contains("用户名"));
        }
        @Test
        @DisplayName("合法字段名（下划线开头）→ 正确格式化")
        void shouldFormatFieldNameStartingWithUnderscore() {
            DwDatasetField field = createField("_internal", "INT", null, null);
            String result = ReflectionTestUtils.invokeMethod(service, "formatColumnDef", field);
            assertNotNull(result);
            assertTrue(result.contains("`_internal`"));
        }
        @Test
        @DisplayName("非法字段名（含空格）→ 抛 BusinessException")
        void shouldThrowForFieldNameWithSpace() {
            DwDatasetField field = createField("user name", "VARCHAR", null, null);
            assertThrows(BusinessException.class, () ->
                    ReflectionTestUtils.invokeMethod(service, "formatColumnDef", field));
        }
        @Test
        @DisplayName("非法字段名（含特殊字符）→ 抛 BusinessException")
        void shouldThrowForFieldNameWithSpecialChars() {
            DwDatasetField field = createField("user;DROP TABLE", "VARCHAR", null, null);
            assertThrows(BusinessException.class, () ->
                    ReflectionTestUtils.invokeMethod(service, "formatColumnDef", field));
        }
        @Test
        @DisplayName("非法字段名（数字开头）→ 抛 BusinessException")
        void shouldThrowForFieldNameStartingWithDigit() {
            DwDatasetField field = createField("1user", "VARCHAR", null, null);
            assertThrows(BusinessException.class, () ->
                    ReflectionTestUtils.invokeMethod(service, "formatColumnDef", field));
        }
        @Test
        @DisplayName("null 字段名 → 抛 BusinessException")
        void shouldThrowForNullFieldName() {
            DwDatasetField field = createField(null, "VARCHAR", null, null);
            assertThrows(BusinessException.class, () ->
                    ReflectionTestUtils.invokeMethod(service, "formatColumnDef", field));
        }
        @Test
        @DisplayName("comment 含单引号 → 转义为双单引号")
        void shouldEscapeSingleQuoteInComment() {
            DwDatasetField field = createField("name", "VARCHAR", null, "用户's name");
            String result = ReflectionTestUtils.invokeMethod(service, "formatColumnDef", field);
            assertNotNull(result);
            assertTrue(result.contains("用户''s name"), "单引号应被转义为双单引号");
        }
    }
    // ═══════════════════════════════════════════════════
    // escapeSql
    // ═══════════════════════════════════════════════════
    @Nested
    @DisplayName("escapeSql - SQL 转义")
    class EscapeSqlTests {
        @Test
        @DisplayName("含单引号 → 转义为双单引号")
        void shouldEscapeSingleQuote() {
            String result = ReflectionTestUtils.invokeMethod(service, "escapeSql", "test'value");
            assertEquals("test''value", result);
        }
        @Test
        @DisplayName("null → 空字符串")
        void shouldReturnEmptyForNull() {
            String result = ReflectionTestUtils.invokeMethod(service, "escapeSql", (Object) null);
            assertEquals("", result);
        }
        @Test
        @DisplayName("无特殊字符 → 原样返回")
        void shouldReturnAsIsForNormalString() {
            String result = ReflectionTestUtils.invokeMethod(service, "escapeSql", "normal_text");
            assertEquals("normal_text", result);
        }
        @Test
        @DisplayName("ADV-152 #6: 以反斜杠结尾 → 反斜杠被翻倍，字面量不再未闭合")
        void shouldDoubleTrailingBackslash() {
            String result = ReflectionTestUtils.invokeMethod(service, "escapeSql", "x\\");
            assertEquals("x\\\\", result);
        }
        @Test
        @DisplayName("ADV-152 #6: 反斜杠先于单引号转义 → \\' 不再逃逸引号")
        void shouldEscapeBackslashBeforeQuote() {
            String result = ReflectionTestUtils.invokeMethod(service, "escapeSql", "a\\'");
            assertEquals("a\\\\''", result);
        }
    }
    // ═══════════════════════════════════════════════════
    // createDorisTable (旧签名)
    // ═══════════════════════════════════════════════════
    @Nested
    @DisplayName("createDorisTable - 旧签名兼容")
    class CreateDorisTableLegacyTests {
        @Test
        @DisplayName("旧签名 → 抛 UnsupportedOperationException")
        void shouldThrowUnsupportedForLegacySignature() {
            assertThrows(UnsupportedOperationException.class, () ->
                    service.createDorisTable("test_table", 1L, "source_table"));
        }
    }
}
