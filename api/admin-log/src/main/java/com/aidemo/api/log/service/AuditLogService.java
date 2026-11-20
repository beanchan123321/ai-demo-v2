package com.aidemo.api.log.service;

import com.aidemo.api.log.entity.AdminAuditLog;
import com.aidemo.common.result.PageResult;

import java.util.List;
import java.util.Map;

/**
 * 审计日志服务 - 防篡改哈希链实现
 */
public interface AuditLogService {

    /**
     * 保存审计日志（自动计算哈希链）
     */
    void save(AdminAuditLog auditLog);

    /**
     * //@AI-GEN:2026-11-06 [NEW] by [GLM] CHB - 批量保存审计日志：整批一次抢锁、单事务串行建链
     * （压测 P0 改造：消除逐条抢锁导致的"审计链写入繁忙"断链，批内任一条失败整体回滚）
     */
    void saveBatch(List<AdminAuditLog> batch);

    /**
     * 分页查询审计日志
     */
    PageResult<AdminAuditLog> page(String username, String action, Integer pageNum, Integer pageSize);

    /**
     * 校验哈希链完整性
     * @return 校验结果：{valid: true/false, checkedCount: N, failedAt: null/ID, message: "..."}
     */
    Map<String, Object> verifyChain();
}