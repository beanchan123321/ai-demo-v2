//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - SEC-010 物化表刷新 SQL 守卫回归测试：SELECT 部分过 BiSqlValidator + INSERT 目标表名标识符白名单
package com.aidemo.api.warehouse.service.impl;

import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SEC-010：物化表 refreshSql 的 SELECT 部分会直接在 Doris 执行、其输出列用于自动建表，
 * INSERT 分支原文透传。原先 extractSelectSql 仅做前缀正则提取，SELECT 可携带任意语句形状。
 * 本集固定"SELECT 过校验器 + INSERT 目标白名单"回归。
 */
class MaterializedTableRefreshServiceSqlGuardTest {

    private final MaterializedTableRefreshService service =
            new MaterializedTableRefreshService(null, null, null, null, null);

    @Test
    @DisplayName("SEC-010 普通 SELECT 与合法 INSERT...SELECT 正常提取")
    void extractsValidSelect() {
        assertEquals("SELECT * FROM dw_user",
                service.extractSelectSql("SELECT * FROM dw_user"));
        assertEquals("SELECT id FROM dw_user WHERE a = 1",
                service.extractSelectSql("INSERT INTO mat_t (a, b) SELECT id FROM dw_user WHERE a = 1"));
        assertEquals("SELECT 1",
                service.extractSelectSql("INSERT INTO `datahub`.`mat_t` SELECT 1"));
    }

    @Test
    @DisplayName("SEC-010 SELECT 访问系统库拒绝")
    void rejectsSystemSchemaSelect() {
        assertThrows(BusinessException.class,
                () -> service.extractSelectSql("SELECT * FROM information_schema.columns"));
        assertThrows(BusinessException.class,
                () -> service.extractSelectSql("SELECT * FROM pg_catalog.pg_shadow"));
    }

    @Test
    @DisplayName("SEC-010 SELECT 多语句/文件写出/延时函数拒绝")
    void rejectsDangerousSelect() {
        assertThrows(BusinessException.class,
                () -> service.extractSelectSql("SELECT 1; DROP TABLE mat_t"));
        assertThrows(BusinessException.class,
                () -> service.extractSelectSql("SELECT * FROM dw_user INTO OUTFILE '/tmp/x'"));
        assertThrows(BusinessException.class,
                () -> service.extractSelectSql("SELECT SLEEP(5) FROM dw_user"));
    }

    @Test
    @DisplayName("SEC-010 INSERT 目标表名含注入形状拒绝（JSqlParser 解析失败 fail-closed）")
    void rejectsEvilInsertTarget() {
        assertThrows(BusinessException.class,
                () -> service.extractSelectSql("INSERT INTO mat_t; DROP TABLE x SELECT 1"));
        // JSqlParser 把 `mat``t` 当反引号转义标识符（不破坏语句边界，Doris 侧同样按转义处理），不算注入形状
        assertThrows(BusinessException.class,
                () -> service.extractSelectSql("INSERT INTO mat,evil_t SELECT 1"));
        assertThrows(BusinessException.class,
                () -> service.extractSelectSql("INSERT INTO 123mat SELECT 1"));
    }

    @Test
    @DisplayName("SEC-010 非 SELECT/INSERT 语句拒绝")
    void rejectsNonSelectInsert() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.extractSelectSql("UPDATE mat_t SET a = 1"));
        assertTrue(ex.getMessage().contains("SELECT 或 INSERT"), ex.getMessage());
        assertThrows(BusinessException.class,
                () -> service.extractSelectSql("DELETE FROM mat_t"));
    }
}
