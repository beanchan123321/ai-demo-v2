package com.aidemo.api.warehouse.enums;

import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SemanticRoleTest {

    @Test
    @DisplayName("宽松解析：忽略大小写与首尾空格")
    void ofIgnoresCaseAndWhitespace() {
        assertEquals(SemanticRole.URI, SemanticRole.of(" uri "));
        assertEquals(SemanticRole.PERSON_NAME, SemanticRole.of("Person_Name"));
    }

    @Test
    @DisplayName("宽松解析：空值与非法值返回 null，供读取侧降级")
    void ofReturnsNullForBlankOrUnknown() {
        assertNull(SemanticRole.of(null));
        assertNull(SemanticRole.of("   "));
        assertNull(SemanticRole.of("NOT_A_ROLE"));
    }

    @Test
    @DisplayName("严格解析：非法取值抛 400，错误信息包含允许值")
    void requireValidRejectsUnknown() {
        BusinessException blank = assertThrows(BusinessException.class, () -> SemanticRole.requireValid(" "));
        assertEquals(400, blank.getCode());

        BusinessException unknown = assertThrows(BusinessException.class,
                () -> SemanticRole.requireValid("NOT_A_ROLE"));
        assertEquals(400, unknown.getCode());
        assertTrue(unknown.getMessage().contains(SemanticRole.allowedValues()));
    }

    @Test
    @DisplayName("允许值清单与枚举定义一致")
    void allowedValuesMatchEnum() {
        assertEquals("PERSON_NAME/PERSON_ID/URI/MODULE/TIME/METRIC/DIMENSION/ENUM",
                SemanticRole.allowedValues());
    }
}
