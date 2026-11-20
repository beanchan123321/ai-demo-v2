//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN；S8491 悬挂 Javadoc 改为普通块注释；S125 重写含代码样式的注释行（校验语义不变）
//@AI-GEN:2026-11-06 [MOD] by [GLM] CHB - 哈希链批量化（压测 P0）：单锁+单事务整批串行建链，Redis 运行锁改有界阻塞重试，消除"审计链写入繁忙"瞬时失败断链（压测窗口 admin-log 报错 4934 次）
//@AI-GEN:2026-11-11 [FIX] by [GLM] CHB - SEC-006：清理"save() 尚未接入生产链路"过时 javadoc 为现状描述（saveBatch 自 2026-11-06 起由 UserOperationLogConsumer 批量接入）
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB - 哈希链完整性五项整改：①空表首插互斥改 fail-closed 命名锁（原 ClusterJobLock.tryLockRunning 在 Redis 异常时 fail-open 放行，空表 FOR UPDATE 锁不到行会并发 GENESIS 分叉）；②锁租约 15s→120s 覆盖最坏批次时长（原 15s 只取不续，慢批中断链后另一副本持旧 prevHash 接链）；③释放固定放 finally；④哈希输入改长度前缀 v2 格式消除分隔符歧义碰撞（旧格式行不重算，verify 双格式兼容复核）；⑤verify 链上对 current_hash 判空/判长（原链断时 substring(0,16) NPE 掩盖断链根因）
package com.aidemo.api.log.service.impl;

import com.aidemo.api.log.entity.AdminAuditLog;
import com.aidemo.api.log.mapper.AdminAuditLogMapper;
import com.aidemo.api.log.service.AuditLogService;
import com.aidemo.api.log.support.AuditChainLock;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.util.IdUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.aidemo.common.util.TimeZones;
import com.aidemo.common.util.SqlLikeEscape;

/**
 * 审计日志服务实现 - 防篡改哈希链
 * 等保2.0三级安全审计要求：审计记录应受到完整性保护
 *
 * 写入必须全局串行：并发 selectLastHash 会让两条记录取到同一 prevHash 导致链断裂。
 * 三重保护：
 *   1. JVM 内 chainLock（单实例串行）；
 *   2. AuditChainLock 跨进程 Redis 命名锁（fail-closed：Redis 异常即中止本轮写入交 MQ 重试，
 *      绝不带未知锁状态进入写链事务——空表时 FOR UPDATE 锁不到行，锁是 first-insert 的唯一互斥）；
 *   3. selectLastHash 的 FOR UPDATE 行锁（表非空时锁住链尾）。
 * 锁要包住整个事务（提交后释放），因此用 TransactionTemplate 而非 @Transactional
 * （@Transactional 代理在锁释放后才提交，锁内自调用注解也不生效）
 *
 * 哈希输入字段：id + userId + username + action + resource + ipAddress + userAgent +
 *   requestBody + responseCode + timestamp(截断到秒) + prevHash，
 *   覆盖记录的全部业务字段，与"防篡改"语义对齐。
 *
 * 哈希输入格式版本 v2（见 buildHashInputV2 注释）：新行一律 v2 长度前缀格式；
 *   v1 行不重算不迁移，verifyChain 按存储哈希双格式复核。
 *
 * 现状（2026-11-11 校正，原"尚未接入生产链路"描述已过时）：
 *   saveBatch 已接入生产链路——UserOperationLogConsumer 对安全关键模块（用户/角色/权限/
 *   菜单/部门变更与登录登出）的批量操作日志同步写入本链（save() 即单条薄封装）；
 *   verifyChain 由 AuditChainVerifyTask 每日巡检，也可经 /api/log/audit-logs/verify 手工触发。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditLogServiceImpl implements AuditLogService {

    private final AdminAuditLogMapper adminAuditLogMapper;
    private final TransactionTemplate transactionTemplate;
    private final AuditChainLock auditChainLock;

    /** 哈希链写入全局锁（admin-log 当前单实例部署，JVM 内锁即可） */
    private final Object chainLock = new Object();

    /** 创世哈希值（第一条记录的prevHash） */
    private static final String GENESIS_HASH = "GENESIS";

    /*
     * 哈希输入格式版本 v2（2026-11-15）：每段编码为 {@code len:segment|}（十进制 UTF-8 字节长度 + 冒号 + 段内容 + 竖线），
     * 段边界由长度声明而非分隔符推断——用户可控字段（username/action/requestBody 等）本身含 "|" 时，
     * v1 的裸拼接存在歧义碰撞（不同字段内容可拼出同一输入串）。
     * 兼容约定：<ul>
     *   <li>新写入（saveBatch/save）一律 v2；</li>
     *   <li>存量 v1 行<b>不重算、不迁移</b>（current_hash 列无版本位，重写即断链）；</li>
     *   <li>verifyChain 复核顺序：先按 v2 算，不匹配再按 v1 算——命中 v1 即"未篡改的历史行"；
     *       v1 口径只在哈希预像不可伪造的前提下安全，链式防篡改由 prevHash 串联保证，与格式无关。</li>
     * </ul>
     */

    /** verifyChain 分段流式校验的段大小，避免一次性 load 全表 */
    private static final int VERIFY_BATCH_SIZE = 500;

    @Override
    public void save(AdminAuditLog auditLog) {
        saveBatch(auditLog == null ? List.of() : List.of(auditLog));
    }

    /**
     * 【等保2.0 B3-17】哈希链必须全局串行。JVM synchronized 只锁单进程；表为空时
     * SELECT ... FOR UPDATE 锁不到任何行，多副本会各自取 GENESIS 并 insert，链立刻分叉。
     * 因此在 JVM 锁之外再取跨进程命名锁（AuditChainLock，fail-closed）；
     * //@AI-GEN:2026-11-06 [MOD] by [GLM] CHB - 拿不到锁不再瞬时失败（原实现并发下大量
     * "审计链写入繁忙"直接丢弃交 MQ 重试，压测中放大为审计断链）：改为有界阻塞重试
     * （200ms 间隔、总上限约 10s），重试耗尽才抛出让 MQ 重试；整批单事务建链，
     * 批内任一条失败整体回滚，prevHash 不前移，链不分叉。
     * //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB - 锁释放固定放 finally（原实现在正常路径释放、
     * 异常路径依赖外层 catch，重构后统一由 finally 保证）；Redis 异常 fail-closed 抛出。
     */
    @Override
    public void saveBatch(List<AdminAuditLog> batch) {
        if (batch == null || batch.isEmpty()) {
            return;
        }
        String token = acquireChainLock();
        if (token == null) {
            throw new BusinessException("审计链写入繁忙，请稍后重试");
        }
        try {
            synchronized (chainLock) {
                transactionTemplate.executeWithoutResult(status -> doSaveBatch(batch));
            }
        } finally {
            auditChainLock.release(token);
        }
    }

    /** 有界阻塞获取审计链写锁：竞争重试由 AuditChainLock 内部处理（约 10s 上限）；@return token，重试耗尽返回 null */
    private String acquireChainLock() {
        return auditChainLock.acquire();
    }

    private void doSaveBatch(List<AdminAuditLog> batch) {
        // 整批共用一次 selectLastHash：批内按入参顺序串行接链
        // （跨进程 first-insert 互斥由外层 AuditChainLock 保证：锁在事务前获取、提交后释放）
        String prevHash = adminAuditLogMapper.selectLastHash();
        if (prevHash == null || prevHash.isEmpty()) {
            prevHash = GENESIS_HASH;
        }
        for (AdminAuditLog auditLog : batch) {
            if (auditLog == null) {
                continue;
            }
            if (auditLog.getId() == null) {
                auditLog.setId(IdUtil.nextId());
            }
            if (auditLog.getTimestamp() == null) {
                auditLog.setTimestamp(LocalDateTime.now(TimeZones.CN));
            }
            auditLog.setPrevHash(prevHash);

            // 计算当前记录的hash
            String currentHash = computeHash(auditLog);
            auditLog.setCurrentHash(currentHash);

            // 插入数据库
            adminAuditLogMapper.insert(auditLog);
            prevHash = currentHash;
            log.debug("审计日志已保存: id={}, action={}, user={}, hash={}",
                    auditLog.getId(), auditLog.getAction(), auditLog.getUsername(),
                    abbreviate(currentHash));
        }
    }

    @Override
    public PageResult<AdminAuditLog> page(String username, String action, Integer pageNum, Integer pageSize) {
        // 本接口参数直传（未走 BasePageQuery 钳制），此处本地钳制防止负 offset / 超大 pageSize 拉全表
        int safePageNum = (pageNum == null || pageNum < 1) ? 1 : pageNum;
        int safePageSize = (pageSize == null || pageSize < 1) ? 20 : Math.min(pageSize, 200);
        log.info("[page] 分页查询审计日志, username={}, action={}, pageNum={}, pageSize={}", username, action, safePageNum, safePageSize);
        int offset = (int) Math.min((long) (safePageNum - 1) * safePageSize, Integer.MAX_VALUE);
        //@AI-GEN:2026-11-19 [FIX] by [GLM] CHB COD-SQL-04：LIKE 模糊字段预转义（%/_/反斜杠 按字面匹配，XML 已配 ESCAPE）
        String escUsername = SqlLikeEscape.escape(username);
        List<AdminAuditLog> records = adminAuditLogMapper.selectPage(escUsername, action, offset, safePageSize);
        long total = adminAuditLogMapper.count(escUsername, action);
        log.info("[page] 查询审计日志完成, 共 {} 条", total);
        return PageResult.of(records, total, safePageNum, safePageSize);
    }

    @Override
    public Map<String, Object> verifyChain() {
        Map<String, Object> result = new HashMap<>();

        // 分段流式校验：按 id 升序每次最多取 VERIFY_BATCH_SIZE 条，内存中只保留一段，
        // 不再一次性 load 全表（selectAllOrderByAsc 已废弃不用于校验）
        //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S3776/S135：分段校验提取为 verifySegment，
        // 由 finished 标志构成的单出口循环替代原来的双 break 写法（校验顺序与语义不变）
        String expectedPrevHash = GENESIS_HASH;
        int checkedCount = 0;
        long cursor = 0L;
        boolean finished = false;
        while (!finished) {
            List<AdminAuditLog> logs = adminAuditLogMapper.selectByIdRange(cursor, Long.MAX_VALUE, VERIFY_BATCH_SIZE);
            if (logs == null || logs.isEmpty()) {
                finished = true;
            } else {
                VerifyOutcome outcome = verifySegment(logs, expectedPrevHash, checkedCount, result);
                if (outcome.broken()) {
                    return outcome.result();
                }
                checkedCount = outcome.checkedCount();
                expectedPrevHash = outcome.expectedPrevHash();
                // 雪花ID严格递增且有间隔，cursor = 本段最后一条 id 不会越过下一条
                cursor = logs.get(logs.size() - 1).getId() + 1;
                if (logs.size() < VERIFY_BATCH_SIZE) {
                    finished = true;
                }
            }
        }

        result.put("valid", true);
        result.put("checkedCount", checkedCount);
        result.put("failedAt", null);
        result.put("message", checkedCount == 0
                ? "无审计日志记录，哈希链为空"
                : String.format("哈希链完整性校验通过，共检查 %d 条记录，未发现篡改", checkedCount));
        log.info("审计日志哈希链校验通过，共 {} 条记录", checkedCount);
        return result;
    }

    /** 分段校验结果（是否已断裂/已检条数/下一段期望 prevHash/结果载体） //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 配套 */
    private record VerifyOutcome(boolean broken, int checkedCount, String expectedPrevHash, Map<String, Object> result) {}

    /**
     * 校验一个分段（逐条 prevHash 链接校验 + 双格式哈希复核）。
     * //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S3776：自 verifyChain 提取，校验语义不变。
     */
    private VerifyOutcome verifySegment(List<AdminAuditLog> logs, String expectedPrevHash,
                                        int checkedCount, Map<String, Object> result) {
        for (AdminAuditLog auditLog : logs) {
            checkedCount++;

            // 检查 prevHash 是否与上一条的 currentHash 一致
            if (!expectedPrevHash.equals(auditLog.getPrevHash())) {
                return new VerifyOutcome(true, checkedCount, expectedPrevHash, chainBroken(result, checkedCount, auditLog.getId(), String.format(
                        "哈希链在记录 ID=%d 处断裂：期望prevHash=%s，实际prevHash=%s",
                        auditLog.getId(), abbreviate(expectedPrevHash), abbreviate(auditLog.getPrevHash()))));
            }

            // //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 先判空/判长再比对：链已断（存储值被清空/截短）时
            // 原实现在 substring(0,16) 处 NPE，反而掩盖断链根因
            String storedHash = auditLog.getCurrentHash();
            if (storedHash == null || storedHash.isEmpty()) {
                return new VerifyOutcome(true, checkedCount, expectedPrevHash, chainBroken(result, checkedCount, auditLog.getId(), String.format(
                        "哈希链在记录 ID=%d 处断裂：current_hash 为空，记录完整性被破坏", auditLog.getId())));
            }

            // 重新计算 currentHash 并对比（v2 优先；v1 存量行不重算不迁移，按旧口径复核）
            String recomputedHash = computeHash(auditLog);
            if (!recomputedHash.equals(storedHash)
                    && !computeHashLegacyV1(auditLog).equals(storedHash)) {
                return new VerifyOutcome(true, checkedCount, expectedPrevHash, chainBroken(result, checkedCount, auditLog.getId(), String.format(
                        "哈希链在记录 ID=%d 处数据被篡改：期望hash=%s，实际hash=%s",
                        auditLog.getId(),
                        abbreviate(recomputedHash),
                        abbreviate(storedHash))));
            }

            expectedPrevHash = storedHash;
        }
        return new VerifyOutcome(false, checkedCount, expectedPrevHash, result);
    }

    private Map<String, Object> chainBroken(Map<String, Object> result, int checkedCount, Long failedAt, String message) {
        result.put("valid", false);
        result.put("checkedCount", checkedCount);
        result.put("failedAt", failedAt);
        result.put("message", message);
        log.error("审计日志哈希链校验失败: {}", message);
        return result;
    }

    /** 哈希摘要日志/报文展示：判空防 NPE，超长截 16 位（//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB） */
    private static String abbreviate(String hash) {
        if (hash == null) {
            return "null";
        }
        return hash.length() <= 16 ? hash : hash.substring(0, 16) + "...";
    }

    /**
     * 计算审计日志记录的 SHA-256 哈希值（当前版本 v2：长度前缀格式，见 buildHashInputV2 注释）
     * 哈希输入: id + userId + username + action + resource + ipAddress + userAgent +
     *   requestBody + responseCode + timestamp + prevHash
     * timestamp 归一化到秒：MySQL datetime 仅秒精度，若带纳秒参与哈希，verify 重算时必然不一致导致误报
     */
    private String computeHash(AdminAuditLog auditLog) {
        return sha256Hex(buildHashInputV2(auditLog));
    }

    /** v2 长度前缀输入：每段 {@code len:segment|}，段长为 UTF-8 字节数，消除分隔符歧义碰撞 */
    private static String buildHashInputV2(AdminAuditLog auditLog) {
        StringBuilder sb = new StringBuilder(256);
        appendSegment(sb, String.valueOf(auditLog.getId()));
        appendSegment(sb, String.valueOf(auditLog.getUserId()));
        appendSegment(sb, nullToEmpty(auditLog.getUsername()));
        appendSegment(sb, nullToEmpty(auditLog.getAction()));
        appendSegment(sb, nullToEmpty(auditLog.getResource()));
        appendSegment(sb, nullToEmpty(auditLog.getIpAddress()));
        appendSegment(sb, nullToEmpty(auditLog.getUserAgent()));
        appendSegment(sb, nullToEmpty(auditLog.getRequestBody()));
        appendSegment(sb, String.valueOf(auditLog.getResponseCode()));
        appendSegment(sb, String.valueOf(normalizeTimestamp(auditLog.getTimestamp())));
        appendSegment(sb, nullToEmpty(auditLog.getPrevHash()));
        return sb.toString();
    }

    private static void appendSegment(StringBuilder sb, String segment) {
        sb.append(segment.getBytes(StandardCharsets.UTF_8).length)
                .append(':')
                .append(segment)
                .append('|');
    }

    /**
     * v1 旧口径哈希（裸 "|" 拼接，2026-11-15 前的存量行）：
     * 仅 verifyChain 兼容复核使用，新写入禁止调用（存在字段含分隔符的碰撞歧义）
     */
    private String computeHashLegacyV1(AdminAuditLog auditLog) {
        String data = String.format("%s|%s|%s|%s|%s|%s|%s|%s|%s|%s|%s",
                auditLog.getId(),
                auditLog.getUserId(),
                nullToEmpty(auditLog.getUsername()),
                nullToEmpty(auditLog.getAction()),
                nullToEmpty(auditLog.getResource()),
                nullToEmpty(auditLog.getIpAddress()),
                nullToEmpty(auditLog.getUserAgent()),
                nullToEmpty(auditLog.getRequestBody()),
                auditLog.getResponseCode(),
                normalizeTimestamp(auditLog.getTimestamp()),
                nullToEmpty(auditLog.getPrevHash()));
        return sha256Hex(data);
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
            throw new BusinessException("SHA-256 algorithm not available", e);
        }
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static LocalDateTime normalizeTimestamp(LocalDateTime timestamp) {
        return timestamp == null ? null : timestamp.truncatedTo(ChronoUnit.SECONDS);
    }
}
