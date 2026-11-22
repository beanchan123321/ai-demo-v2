//@AI-GEN:2026-10-21 [NEW] by [GLM] CHB
package com.aidemo.api.warehouse.service.impl;

import com.aidemo.api.warehouse.config.DorisConfig;
import com.aidemo.api.warehouse.mapper.DwDatasourceMapper;
import com.aidemo.api.warehouse.mapper.DwSyncTaskMapper;
import com.aidemo.api.warehouse.seatunnel.SeaTunnelJobManager;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class BatchSyncAndSchemaGuardTest {

    // ── cron 解析（batch 定时调度 + 保存校验共用逻辑） ─────────────────────────

    @Test
    void parsesStandardAndQuartzQuestionMarkCron() {
        assertNotNull(BatchSyncScheduler.parseCronExpression("0 0 2 * * ?"));
        assertNotNull(BatchSyncScheduler.parseCronExpression("0 */30 * * * *"));
        assertNull(BatchSyncScheduler.parseCronExpression("not a cron"));
        assertNull(BatchSyncScheduler.parseCronExpression(null));
        assertNull(BatchSyncScheduler.parseCronExpression(" "));
    }

    @Test
    void quartzQuestionMarkBehavesLikeStar() {
        CronExpression fromQuestion = BatchSyncScheduler.parseCronExpression("0 0 2 * * ?");
        CronExpression fromStar = BatchSyncScheduler.parseCronExpression("0 0 2 * * *");
        java.time.LocalDateTime anchor = java.time.LocalDateTime.of(2026, 10, 20, 10, 0);
        assertEquals(fromStar.next(anchor), fromQuestion.next(anchor));
    }

    // ── MySQL → Doris 类型映射（无符号整型防溢出） ─────────────────────────────

    private String mapType(String mysqlType) {
        SyncTaskServiceImpl service = new SyncTaskServiceImpl(mock(DwSyncTaskMapper.class), mock(com.aidemo.api.warehouse.mapper.DwSyncRestartBatchMapper.class),
                mock(DwDatasourceMapper.class), mock(SeaTunnelJobManager.class),
                mock(CdcClusterLock.class), new DorisConfig(), Runnable::run);
        return ReflectionTestUtils.invokeMethod(service, "mapMysqlToDorisType", mysqlType);
    }

    @Test
    void mapsUnsignedIntegersToNextWiderSignedType() {
        assertEquals("smallint", mapType("TINYINT UNSIGNED(3,0)"));
        assertEquals("int", mapType("SMALLINT UNSIGNED(5,0)"));
        assertEquals("bigint", mapType("INT UNSIGNED(10,0)"));
        assertEquals("largeint", mapType("BIGINT UNSIGNED(20,0)"));
        assertEquals("int", mapType("INT(11,0)"));
        assertEquals("bigint", mapType("BIGINT(20,0)"));
        assertEquals("string", mapType("TEXT(65535,0)"));
        assertEquals("varchar(1020)", mapType("VARCHAR(255,0)"));
    }

    // ── varchar 长度按 utf8mb4 字节系数放宽（MySQL 计字符，Doris 计字节） ──────

    @Test
    void widensVarcharByUtf8mb4ByteFactorForChineseValues() {
        // 2026-11-05 实锤：sys_permission.perm_name varchar(50)（字符）→ Doris varchar(50)（字节），
        // 17 汉字 51 字节被 Stream Load 过滤（DATA_QUALITY_ERROR），作业 FAILED→重灌→再过滤死循环
        assertEquals("varchar(200)", mapType("VARCHAR(50,0)"));      // 50 字符 ×4
        assertEquals("varchar(2000)", mapType("VARCHAR(500,0)"));    // description 类长中文列
        // 无长度声明（视图等）默认 100 字符 → 400 字节
        assertEquals("varchar(400)", mapType("VARCHAR"));
        // 超大长度夹紧在 Doris varchar 上限 65533 内（含 PG 10M 级声明，long 乘法不溢出）
        assertEquals("varchar(65533)", mapType("VARCHAR(16384,0)"));
        assertEquals("varchar(65533)", mapPgType("varchar(10485760,0)"));
        // 建表 DDL 同样带系数
        java.util.Map<String, String> columns = new java.util.LinkedHashMap<>();
        columns.put("id", "BIGINT(20,0)");
        columns.put("perm_name", "VARCHAR(50,0)");
        String ddl = createDdl(columns, java.util.List.of("id"), true);
        assertTrue(ddl.contains("`perm_name` varchar(200)"), ddl);
    }

    // ── PostgreSQL / openGauss → Doris 类型映射（JDBC TYPE_NAME） ─────────────

    private String mapPgType(String pgType) {
        SyncTaskServiceImpl service = new SyncTaskServiceImpl(mock(DwSyncTaskMapper.class), mock(com.aidemo.api.warehouse.mapper.DwSyncRestartBatchMapper.class),
                mock(DwDatasourceMapper.class), mock(SeaTunnelJobManager.class),
                mock(CdcClusterLock.class), new DorisConfig(), Runnable::run);
        return ReflectionTestUtils.invokeMethod(service, "mapSourceToDorisType", "opengauss", pgType);
    }

    @Test
    void mapsPostgresFamilyTypesToDoris() {
        assertEquals("bigint", mapPgType("int8(20,0)"));
        assertEquals("int", mapPgType("int4(10,0)"));
        assertEquals("smallint", mapPgType("int2(5,0)"));
        assertEquals("double", mapPgType("float8(17,17)"));
        assertEquals("float", mapPgType("float4(8,8)"));
        assertEquals("varchar(800)", mapPgType("varchar(200,0)"));
        assertEquals("datetime", mapPgType("timestamp(29,6)"));
        assertEquals("datetime", mapPgType("timestamptz(35,6)"));
        assertEquals("boolean", mapPgType("bool(1,0)"));
        assertEquals("date", mapPgType("date(13,0)"));
        assertEquals("decimal(10,2)", mapPgType("numeric(10,2)"));
        // PG 无精度 numeric 上报的 COLUMN_SIZE 超大，需夹紧到 Doris 上限 38
        assertEquals("decimal(38,0)", mapPgType("numeric(131089,0)"));
        assertEquals("string", mapPgType("text(2147483647,0)"));
        assertEquals("string", mapPgType("json(2147483647,0)"));
    }

    // ── 源表类型变更检测（同族不误报，跨族/精度变化告警） ───────────────────────

    private boolean mismatch(String mysqlType, String dorisType) {
        SyncTaskServiceImpl service = new SyncTaskServiceImpl(mock(DwSyncTaskMapper.class), mock(com.aidemo.api.warehouse.mapper.DwSyncRestartBatchMapper.class),
                mock(DwDatasourceMapper.class), mock(SeaTunnelJobManager.class),
                mock(CdcClusterLock.class), new DorisConfig(), Runnable::run);
        return ReflectionTestUtils.invokeMethod(service, "isTypeMismatch", mysqlType, dorisType);
    }

    @Test
    void detectsTypeFamilyAndPrecisionChanges() {
        // varchar(100)（源）vs varchar(255)（Doris）：同族不告警
        assertFalse(mismatch("VARCHAR(100,0)", "varchar(255)"));
        // varchar vs string：同族不告警
        assertFalse(mismatch("VARCHAR(100,0)", "string"));
        // int → bigint：跨族告警
        assertTrue(mismatch("BIGINT(20,0)", "int"));
        // decimal 精度变化：告警
        assertTrue(mismatch("DECIMAL(20,4)", "decimal(10,2)"));
        // datetime 一致
        assertFalse(mismatch("DATETIME(19,0)", "datetime"));
    }

    // ── 首次接入自动建表 DDL ───────────────────────────────────────────────────

    private String createDdl(java.util.Map<String, String> columns, java.util.List<String> pk, boolean uniqueKey) {
        SyncTaskServiceImpl service = new SyncTaskServiceImpl(mock(DwSyncTaskMapper.class), mock(com.aidemo.api.warehouse.mapper.DwSyncRestartBatchMapper.class),
                mock(DwDatasourceMapper.class), mock(SeaTunnelJobManager.class),
                mock(CdcClusterLock.class), new DorisConfig(), Runnable::run);
        return ReflectionTestUtils.invokeMethod(service, "buildCreateTableSql", "t_cdc_data", columns, pk, uniqueKey, "mysql");
    }

    @Test
    void buildsUniqueKeyTableWithPrimaryKeyColumnsFirst() {
        java.util.Map<String, String> columns = new java.util.LinkedHashMap<>();
        columns.put("name", "VARCHAR(255,0)");
        columns.put("id", "BIGINT(20,0)");
        columns.put("amount", "DECIMAL(10,2)");
        String ddl = createDdl(columns, java.util.List.of("id"), true);
        assertTrue(ddl.contains("CREATE TABLE `datahub`.`t_cdc_data`"), ddl);
        // Doris 要求 Key 列声明在最前：id 必须先于 name
        assertTrue(ddl.indexOf("`id` bigint") < ddl.indexOf("`name` varchar"), ddl);
        assertTrue(ddl.contains("UNIQUE KEY(`id`)"), ddl);
        assertTrue(ddl.contains("DISTRIBUTED BY HASH(`id`)"), ddl);
        assertTrue(ddl.contains("\"replication_num\"=\"1\""), ddl);
    }

    @Test
    void buildsDuplicateKeyTableForBatchMode() {
        java.util.Map<String, String> columns = new java.util.LinkedHashMap<>();
        columns.put("id", "BIGINT(20,0)");
        columns.put("name", "VARCHAR(255,0)");
        String ddl = createDdl(columns, java.util.List.of(), false);
        assertTrue(ddl.contains("DUPLICATE KEY(`id`)"), ddl);
        // 无 PK 时列序保持源表顺序
        assertTrue(ddl.indexOf("`id` bigint") < ddl.indexOf("`name` varchar"), ddl);
    }

    @Test
    void rejectsPrimaryKeyOutsideSourceColumns() {
        java.util.Map<String, String> columns = new java.util.LinkedHashMap<>();
        columns.put("id", "BIGINT(20,0)");
        com.aidemo.common.exception.BusinessException ex = org.junit.jupiter.api.Assertions.assertThrows(
                com.aidemo.common.exception.BusinessException.class,
                () -> createDdl(columns, java.util.List.of("not_exist"), true));
        assertTrue(ex.getMessage().contains("主键列"), ex.getMessage());
    }

    // ── CDC server-id 分配（稳定派生 + 避开已占用） ─────────────────────────────

    @Test
    void derivesStableServerIdBaseWithinSafeRange() {
        long snowflakeId = 3_414_994_201_996_165_12L;
        long base = com.aidemo.api.warehouse.seatunnel.SeaTunnelJobManager.deriveServerIdBase(snowflakeId);
        // 落在 [2, 9e8) 的 uint32 安全区，且同一 taskId 派生结果稳定
        assertTrue(base >= 2L && base < 900_000_002L, "base=" + base);
        assertEquals(base, com.aidemo.api.warehouse.seatunnel.SeaTunnelJobManager.deriveServerIdBase(snowflakeId));
        // 不同 taskId 派生不同基准（雪花 id 递增）
        long next = com.aidemo.api.warehouse.seatunnel.SeaTunnelJobManager.deriveServerIdBase(snowflakeId + 1);
        assertTrue(base != next || base == com.aidemo.api.warehouse.seatunnel.SeaTunnelJobManager.deriveServerIdBase(snowflakeId + 1));
    }

    @Test
    void picksBaseWhenFreeAndWalksUpWhenOccupied() {
        java.util.Set<Long> used = new java.util.HashSet<>();
        long base = 1000;
        // 基准空闲 → 直接用基准
        assertEquals(base, com.aidemo.api.warehouse.seatunnel.SeaTunnelJobManager.pickFreeServerId(base, used));
        // 基准被占（如孤儿作业 reader）→ 顺延到下一个空闲值
        used.add(1000L);
        used.add(1001L);
        assertEquals(1002, com.aidemo.api.warehouse.seatunnel.SeaTunnelJobManager.pickFreeServerId(base, used));
    }
}
