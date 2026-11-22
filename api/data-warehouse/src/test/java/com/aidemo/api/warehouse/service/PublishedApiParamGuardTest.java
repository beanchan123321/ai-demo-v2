//@AI-GEN:2026-11-19 [NEW] by [GLM] ZR
package com.aidemo.api.warehouse.service;

import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 开放接口参数准入：免登录开放接口没有用户上下文，含「系统注入 + 依赖登录人」参数的数据集
 * 必须在发布、编辑、启用三处被拦截，且对外文案不回显参数名/系统键。
 */
class PublishedApiParamGuardTest {

    private final PublishedApiParamGuard guard = new PublishedApiParamGuard(new ObjectMapper());

    @Test
    @DisplayName("发布：CURRENT_USER_DEPT 系统参数被拒绝，文案不回显参数名与系统键")
    void publishBlocksUserContextSystemParam() {
        String info = info(
                "{\"name\":\"days\",\"scope\":\"global\",\"source\":\"fixed\",\"fixedValue\":\"180\"}",
                "{\"name\":\"orgId\",\"scope\":\"global\",\"source\":\"system\",\"systemKey\":\"CURRENT_USER_DEPT\"}");

        BusinessException ex = assertThrows(BusinessException.class,
                () -> guard.assertPublishable(info, 1L, "发布"));

        assertEquals(400, ex.getCode());
        assertFalse(ex.getMessage().contains("orgId"), "文案不得回显参数名: " + ex.getMessage());
        assertFalse(ex.getMessage().contains("CURRENT_USER_DEPT"), "文案不得回显系统键: " + ex.getMessage());
        assertFalse(ex.getMessage().contains("/publish-api"), "文案不得回显内部接口地址");
    }

    @Test
    @DisplayName("发布：NOW/TODAY 只取系统时间，不依赖登录人，允许发布")
    void publishAllowsNowAndToday() {
        String info = info(
                "{\"name\":\"now\",\"scope\":\"global\",\"source\":\"system\",\"systemKey\":\"NOW\"}",
                "{\"name\":\"today\",\"scope\":\"global\",\"source\":\"system\",\"systemKey\":\"TODAY\"}");

        assertDoesNotThrow(() -> guard.assertPublishable(info, 1L, "发布"));
    }

    @Test
    @DisplayName("发布：editor 作用域与固定值来源不触发系统注入，允许发布")
    void publishAllowsEditorScopeAndFixedSource() {
        String info = info(
                "{\"name\":\"d\",\"scope\":\"editor\",\"source\":\"system\",\"systemKey\":\"CURRENT_USER_ID\"}",
                "{\"name\":\"u\",\"scope\":\"global\",\"source\":\"fixed\",\"fixedValue\":\"1001\"}");

        assertDoesNotThrow(() -> guard.assertPublishable(info, 1L, "发布"));
    }

    @Test
    @DisplayName("info 解析失败不拦截发布（避免历史坏 JSON 阻断维护），运行期仍会给出具体参数错误")
    void publishSkipsUnparseableInfo() {
        assertDoesNotThrow(() -> guard.assertPublishable("{not-json", 1L, "发布"));
        assertDoesNotThrow(() -> guard.assertPublishable(null, 1L, "发布"));
    }

    @Test
    @DisplayName("编辑：历史遗留的坏参数未变更时放行，避免已发布数据集无法改名等维护")
    void editAllowsUnchangedLegacyBlockedParam() {
        String legacy = info(
                "{\"name\":\"orgId\",\"scope\":\"global\",\"source\":\"system\",\"systemKey\":\"CURRENT_USER_DEPT\"}");

        assertDoesNotThrow(() -> guard.assertNoNewBlockedParams(legacy, legacy, 1L));
    }

    @Test
    @DisplayName("编辑：新增依赖登录人的系统参数被拒绝")
    void editBlocksNewlyAddedBlockedParam() {
        String before = info(
                "{\"name\":\"days\",\"scope\":\"global\",\"source\":\"fixed\",\"fixedValue\":\"180\"}");
        String after = info(
                "{\"name\":\"days\",\"scope\":\"global\",\"source\":\"fixed\",\"fixedValue\":\"180\"}",
                "{\"name\":\"orgId\",\"scope\":\"global\",\"source\":\"system\",\"systemKey\":\"CURRENT_USER_DEPT\"}");

        BusinessException ex = assertThrows(BusinessException.class,
                () -> guard.assertNoNewBlockedParams(before, after, 1L));
        assertEquals(400, ex.getCode());
        assertFalse(ex.getMessage().contains("orgId"));
    }

    @Test
    @DisplayName("编辑：已有参数从固定值改成依赖登录人的系统注入同样被拒绝")
    void editBlocksSourceChangedToUserContext() {
        String before = info(
                "{\"name\":\"orgId\",\"scope\":\"global\",\"source\":\"fixed\",\"fixedValue\":\"1001\"}");
        String after = info(
                "{\"name\":\"orgId\",\"scope\":\"global\",\"source\":\"system\",\"systemKey\":\"CURRENT_USER_ID\"}");

        assertThrows(BusinessException.class, () -> guard.assertNoNewBlockedParams(before, after, 1L));
    }

    @Test
    @DisplayName("命中清单按 ${name}(systemKey) 描述返回，供服务端日志定位")
    void findUserContextBlockedReturnsDescriptors() {
        String info = info(
                "{\"name\":\"orgId\",\"scope\":\"global\",\"source\":\"system\",\"systemKey\":\"CURRENT_USER_DEPT\"}",
                "{\"name\":\"uid\",\"scope\":\"global\",\"source\":\"system\",\"systemKey\":\"CURRENT_USER_ID\"}");

        assertEquals(List.of("${orgId}(CURRENT_USER_DEPT)", "${uid}(CURRENT_USER_ID)"),
                guard.findUserContextBlocked(info, 1L));
    }

    private static String info(String... params) {
        return "{\"sql\":\"select 1\",\"params\":[" + String.join(",", params) + "]}";
    }
}