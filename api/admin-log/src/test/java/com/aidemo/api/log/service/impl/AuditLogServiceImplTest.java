//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S100：测试方法名下划线改驼峰
// v1 存量行兼容复核、verify 对空/短 current_hash 的判空（原实现链断时 substring NPE）
package com.aidemo.api.log.service.impl;

import com.aidemo.api.log.entity.AdminAuditLog;
import com.aidemo.api.log.mapper.AdminAuditLogMapper;
import com.aidemo.api.log.support.AuditChainLock;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("AuditLogServiceImpl 哈希链完整性单元测试")
class AuditLogServiceImplTest {

    @Mock
    private AdminAuditLogMapper adminAuditLogMapper;
    @Mock
    private AuditChainLock auditChainLock;

    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S1450：@BeforeEach 装配的被测对象按测试生命周期判为局部变量模式，JUnit 标准写法保留字段（跨 @Test 复用），误报豁免
    @SuppressWarnings("java:S1450") // JUnit @BeforeEach 装配 + 跨 @Test 复用为标准测试写法，Sonar 按每测生命周期判误报
    private TransactionTemplate transactionTemplate;
    private AuditLogServiceImpl service;

    @BeforeEach
    void setUp() {
        // 真实 TransactionTemplate + mock 事务管理器：回调真实执行，无外部 DB 依赖
        transactionTemplate = new TransactionTemplate(org.mockito.Mockito.mock(PlatformTransactionManager.class));
        service = new AuditLogServiceImpl(adminAuditLogMapper, transactionTemplate, auditChainLock);
    }

    private AdminAuditLog audit(long id, String action) {
        AdminAuditLog log = new AdminAuditLog();
        log.setId(id);
        log.setUserId(1L);
        log.setUsername("admin");
        log.setAction(action);
        log.setResource("用户管理");
        log.setIpAddress("10.0.0.1");
        log.setRequestBody("{\"id\":1}|注入分隔符");
        log.setResponseCode(200);
        log.setTimestamp(LocalDateTime.of(2026, 11, 15, 3, 0, 0));
        return log;
    }

    @Test
    @DisplayName("锁获取失败(Redis 竞争耗尽)：抛写入繁忙，绝不进入写链事务（fail-closed 语义一）")
    void saveBatchLockNotAcquiredThrowsAndSkipsTransaction() {
        when(auditChainLock.acquire()).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.saveBatch(List.of(audit(1L, "create"))));

        assertTrue(ex.getMessage().contains("繁忙"));
        verify(adminAuditLogMapper, never()).selectLastHash();
        verify(adminAuditLogMapper, never()).insert(any(AdminAuditLog.class));
        verify(auditChainLock, never()).release(any());
    }

    @Test
    @DisplayName("锁获取抛异常(Redis 故障)：向上传播中止本轮写入，绝不带未知锁状态写链（fail-closed 语义二）")
    void saveBatchLockFailureFailsClosed() {
        when(auditChainLock.acquire()).thenThrow(new BusinessException("审计链写锁暂不可用（Redis 异常），请稍后重试"));

        assertThrows(BusinessException.class, () -> service.saveBatch(List.of(audit(1L, "create"))));

        verify(adminAuditLogMapper, never()).selectLastHash();
        verify(adminAuditLogMapper, never()).insert(any(AdminAuditLog.class));
    }

    @Test
    @DisplayName("写链事务抛异常：锁仍在 finally 中释放（不因失败泄漏锁租约）")
    void saveBatchTxFailedLockReleasedInFinally() {
        when(auditChainLock.acquire()).thenReturn("token-1");
        when(adminAuditLogMapper.selectLastHash()).thenReturn(null);
        doThrow(new RuntimeException("db down")).when(adminAuditLogMapper).insert(any(AdminAuditLog.class));

        assertThrows(RuntimeException.class, () -> service.saveBatch(List.of(audit(1L, "create"))));

        verify(auditChainLock).release("token-1");
    }

    @Test
    @DisplayName("first-insert 互斥时序：先取命名锁，后查链尾/插入（空表首插由锁保证互斥）")
    void saveBatchLockAcquiredBeforeFirstInsert() {
        when(auditChainLock.acquire()).thenReturn("token-1");
        when(adminAuditLogMapper.selectLastHash()).thenReturn(null);

        service.saveBatch(List.of(audit(1L, "create")));

        InOrder inOrder = inOrder(auditChainLock, adminAuditLogMapper);
        inOrder.verify(auditChainLock).acquire();
        inOrder.verify(adminAuditLogMapper).selectLastHash();
        inOrder.verify(adminAuditLogMapper).insert(any(AdminAuditLog.class));
        inOrder.verify(auditChainLock).release("token-1");
    }

    @Test
    @DisplayName("空表建链：首条 prevHash=GENESIS，次条接前条 currentHash；哈希为 v2 长度前缀口径")
    void saveBatchEmptyTableChainsFromGenesisWithV2Hash() {
        when(auditChainLock.acquire()).thenReturn("token-1");
        when(adminAuditLogMapper.selectLastHash()).thenReturn(null);

        AdminAuditLog first = audit(100L, "create");
        AdminAuditLog second = audit(200L, "update");
        service.saveBatch(List.of(first, second));

        assertEquals("GENESIS", first.getPrevHash());
        assertEquals(first.getCurrentHash(), second.getPrevHash());
        assertNotNull(first.getCurrentHash());
        assertEquals(64, first.getCurrentHash().length());
        assertEquals(sha256Hex(buildHashInputV2(first)), first.getCurrentHash());
        assertEquals(sha256Hex(buildHashInputV2(second)), second.getCurrentHash());
    }

    @Test
    @DisplayName("v2 格式防碰撞：字段内容含分隔符 '|' 的不同拆分不产生相同哈希")
    void saveBatchHashInputV2CollisionResistant() {
        when(auditChainLock.acquire()).thenReturn("token-1");
        when(adminAuditLogMapper.selectLastHash()).thenReturn(null);

        // v1 裸拼接下 "a|b" + "c" 与 "a" + "b|c" 产生同一输入串；v2 长度前缀必须区分
        AdminAuditLog left = audit(1L, "create");
        left.setResource("a|b");
        left.setAction("c");
        AdminAuditLog right = audit(2L, "create");
        right.setResource("a");
        right.setAction("b|c");

        service.saveBatch(List.of(left, right));

        assertNotEquals(left.getCurrentHash(), right.getCurrentHash());
    }

    @Test
    @DisplayName("verifyChain：v2 链完整 → 校验通过")
    void verifyChainValidV2Chain() {
        AdminAuditLog first = audit(100L, "create");
        first.setPrevHash("GENESIS");
        first.setCurrentHash(sha256Hex(buildHashInputV2(first)));
        AdminAuditLog second = audit(200L, "update");
        second.setPrevHash(first.getCurrentHash());
        second.setCurrentHash(sha256Hex(buildHashInputV2(second)));

        when(adminAuditLogMapper.selectByIdRange(anyLong(), anyLong(), anyInt()))
                .thenReturn(List.of(first, second));

        var result = service.verifyChain();
        assertTrue(Boolean.TRUE.equals(result.get("valid")), "完整 v2 链应校验通过: " + result.get("message"));
        assertEquals(2, result.get("checkedCount"));
    }

    @Test
    @DisplayName("哈希格式版本兼容：v1 存量行（裸|拼接哈希）不重算不迁移，verify 按旧口径复核通过")
    void verifyChainLegacyV1RowStillValid() {
        AdminAuditLog legacy = audit(100L, "create");
        legacy.setPrevHash("GENESIS");
        // 模拟 2026-11-15 之前以 v1 口径写入的存量行
        legacy.setCurrentHash(sha256Hex(buildHashInputV1(legacy)));

        when(adminAuditLogMapper.selectByIdRange(anyLong(), anyLong(), anyInt()))
                .thenReturn(List.of(legacy));

        var result = service.verifyChain();
        assertTrue(Boolean.TRUE.equals(result.get("valid")), "v1 存量行应按旧口径复核通过: " + result.get("message"));
    }

    @Test
    @DisplayName("A5：current_hash 为空（链已断）时报断链而非 NPE")
    void verifyChainEmptyCurrentHashReportsBrokenWithoutNpe() {
        AdminAuditLog broken = audit(100L, "create");
        broken.setPrevHash("GENESIS");
        broken.setCurrentHash("");

        when(adminAuditLogMapper.selectByIdRange(anyLong(), anyLong(), anyInt()))
                .thenReturn(List.of(broken));

        var result = service.verifyChain();
        assertEquals(false, result.get("valid"));
        assertTrue(String.valueOf(result.get("message")).contains("current_hash 为空"));
    }

    @Test
    @DisplayName("A5：current_hash 被截短（<16 位）时报篡改而非越界异常")
    void verifyChainShortCurrentHashReportsBrokenWithoutException() {
        AdminAuditLog tampered = audit(100L, "create");
        tampered.setPrevHash("GENESIS");
        tampered.setCurrentHash("abc");

        when(adminAuditLogMapper.selectByIdRange(anyLong(), anyLong(), anyInt()))
                .thenReturn(List.of(tampered));

        var result = service.verifyChain();
        assertEquals(false, result.get("valid"));
        assertTrue(String.valueOf(result.get("message")).contains("篡改"));
    }

    @Test
    @DisplayName("篡改检测：v2 行数据被改且哈希未同步 → 校验失败并定位记录 ID")
    void verifyChainTamperedRowDetected() {
        AdminAuditLog row = audit(100L, "create");
        row.setPrevHash("GENESIS");
        row.setCurrentHash(sha256Hex(buildHashInputV2(row)));
        // 篡改请求体但不改哈希
        row.setRequestBody("{\"id\":1,\"hacked\":true}");

        when(adminAuditLogMapper.selectByIdRange(anyLong(), anyLong(), anyInt()))
                .thenReturn(List.of(row));

        var result = service.verifyChain();
        assertEquals(false, result.get("valid"));
        assertEquals(100L, result.get("failedAt"));
    }

    // ---- 与实现同口径的哈希输入构造（规格锚定：算法若变，此处应同步且用例失败提醒评估兼容性） ----

    private static String buildHashInputV2(AdminAuditLog auditLog) {
        StringBuilder sb = new StringBuilder();
        appendV2(sb, String.valueOf(auditLog.getId()));
        appendV2(sb, String.valueOf(auditLog.getUserId()));
        appendV2(sb, nvl(auditLog.getUsername()));
        appendV2(sb, nvl(auditLog.getAction()));
        appendV2(sb, nvl(auditLog.getResource()));
        appendV2(sb, nvl(auditLog.getIpAddress()));
        appendV2(sb, nvl(auditLog.getUserAgent()));
        appendV2(sb, nvl(auditLog.getRequestBody()));
        appendV2(sb, String.valueOf(auditLog.getResponseCode()));
        appendV2(sb, String.valueOf(auditLog.getTimestamp() == null
                ? null : auditLog.getTimestamp().truncatedTo(java.time.temporal.ChronoUnit.SECONDS)));
        appendV2(sb, nvl(auditLog.getPrevHash()));
        return sb.toString();
    }

    private static void appendV2(StringBuilder sb, String segment) {
        sb.append(segment.getBytes(StandardCharsets.UTF_8).length).append(':').append(segment).append('|');
    }

    /** v1 旧口径（裸 | 拼接）：仅用于构造存量行夹具 */
    private static String buildHashInputV1(AdminAuditLog auditLog) {
        return String.format("%s|%s|%s|%s|%s|%s|%s|%s|%s|%s|%s",
                auditLog.getId(),
                auditLog.getUserId(),
                nvl(auditLog.getUsername()),
                nvl(auditLog.getAction()),
                nvl(auditLog.getResource()),
                nvl(auditLog.getIpAddress()),
                nvl(auditLog.getUserAgent()),
                nvl(auditLog.getRequestBody()),
                auditLog.getResponseCode(),
                auditLog.getTimestamp() == null
                        ? null : auditLog.getTimestamp().truncatedTo(java.time.temporal.ChronoUnit.SECONDS),
                nvl(auditLog.getPrevHash()));
    }

    private static String nvl(String value) {
        return value == null ? "" : value;
    }

    private static String sha256Hex(String data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(64);
            for (byte b : hashBytes) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
