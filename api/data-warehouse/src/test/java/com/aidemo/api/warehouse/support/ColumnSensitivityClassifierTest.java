package com.aidemo.api.warehouse.support;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ColumnSensitivityClassifierTest {

    private final ColumnSensitivityClassifier classifier = new ColumnSensitivityClassifier();

    @Test
    @DisplayName("凭证类高危字段默认推荐 EXCLUDE")
    void classifiesCredentialColumnsAsExclude() {
        for (String col : new String[]{"password", "passwd", "pwd", "salt", "totp_secret",
                "auth_token", "private_key", "access_key", "credential"}) {
            var res = classifier.classify(col, null);
            assertEquals(ColumnSensitivityClassifier.LEVEL_CREDENTIAL, res.sensitiveLevel(), col);
            assertEquals(ColumnSensitivityClassifier.ACTION_EXCLUDE, res.recommendedAction(), col);
        }
    }

    @Test
    @DisplayName("业务触达与 PII 字段默认保留原值 SYNC 并给出推荐脱敏规则")
    void classifiesPiiColumnsAsSyncWithRecommendedMaskRule() {
        var phone = classifier.classify("mobile", "手机号");
        assertEquals(ColumnSensitivityClassifier.LEVEL_PII, phone.sensitiveLevel());
        assertEquals(ColumnSensitivityClassifier.ACTION_SYNC, phone.recommendedAction());
        assertEquals(ColumnSensitivityClassifier.MASK_PHONE, phone.recommendedMaskRule());

        var email = classifier.classify("email", "邮箱");
        assertEquals(ColumnSensitivityClassifier.LEVEL_PII, email.sensitiveLevel());
        assertEquals(ColumnSensitivityClassifier.ACTION_SYNC, email.recommendedAction());
        assertEquals(ColumnSensitivityClassifier.MASK_EMAIL, email.recommendedMaskRule());

        var idCard = classifier.classify("id_card", "身份证号");
        assertEquals(ColumnSensitivityClassifier.LEVEL_PII, idCard.sensitiveLevel());
        assertEquals(ColumnSensitivityClassifier.ACTION_SYNC, idCard.recommendedAction());
        assertEquals(ColumnSensitivityClassifier.MASK_ID_CARD, idCard.recommendedMaskRule());

        var realName = classifier.classify("real_name", "真实姓名");
        assertEquals(ColumnSensitivityClassifier.LEVEL_PII, realName.sensitiveLevel());
        assertEquals(ColumnSensitivityClassifier.ACTION_SYNC, realName.recommendedAction());
        assertEquals(ColumnSensitivityClassifier.MASK_NAME, realName.recommendedMaskRule());

        var bankCard = classifier.classify("bank_card", "银行卡号");
        assertEquals(ColumnSensitivityClassifier.LEVEL_PII, bankCard.sensitiveLevel());
        assertEquals(ColumnSensitivityClassifier.ACTION_SYNC, bankCard.recommendedAction());
    }

    @Test
    @DisplayName("普通业务字段分类为 NONE 且默认 SYNC")
    void classifiesNormalColumnsAsNoneAndSync() {
        var res = classifier.classify("order_status", "订单状态");
        assertEquals(ColumnSensitivityClassifier.LEVEL_NONE, res.sensitiveLevel());
        assertEquals(ColumnSensitivityClassifier.ACTION_SYNC, res.recommendedAction());
        assertNull(res.recommendedMaskRule());
    }
}
