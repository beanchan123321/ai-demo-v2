//@AI-GEN:2026-10-23 [MOD] by [GLM] CHB
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB - saveBatch 返回受影响行数：ON DUPLICATE KEY UPDATE no-op 吞掉唯一键冲突后返回 0 行，消费端需凭此识别"整批重复消息"的幂等成功语义
package com.aidemo.api.log.service;

import com.aidemo.api.log.entity.AccessAuditLog;
import com.aidemo.api.log.vo.AccessAuditLogPageQuery;
import com.aidemo.common.result.PageResult;

import java.util.List;

/**
 * 越权日志 Service 接口
 */
public interface AccessAuditLogService {

    /**
     * 保存越权日志
     */
    void saveLog(AccessAuditLog log);

    /**
     * 批量保存越权日志（单事务多行插入）
     *
     * @return 实际插入行数；0 表示整批命中 message_id 唯一键（重复消息，幂等成功而非失败）
     */
    int saveBatch(List<AccessAuditLog> logs);

    /**
     * 分页查询越权日志
     */
    PageResult<AccessAuditLog> page(AccessAuditLogPageQuery query);

    /**
     * 按 id 查询越权日志详情（含 query_string/error_message 大字段；预留，前端暂无详情弹窗）
     * //@AI-GEN:2026-11-07 [NEW] by [GLM] CHB
     */
    AccessAuditLog getById(Long id);
}
