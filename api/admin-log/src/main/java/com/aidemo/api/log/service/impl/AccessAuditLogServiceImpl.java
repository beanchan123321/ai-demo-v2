//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB - saveBatch 返回 insertBatch 受影响行数（ON DUPLICATE KEY UPDATE no-op 时为 0=整批重复消息，供消费端判幂等成功）
package com.aidemo.api.log.service.impl;

import com.aidemo.api.log.entity.AccessAuditLog;
import com.aidemo.api.log.mapper.AccessAuditLogMapper;
import com.aidemo.api.log.service.AccessAuditLogService;
import com.aidemo.api.log.vo.AccessAuditLogPageQuery;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.util.IdUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import com.aidemo.common.util.TimeZones;
import com.aidemo.common.util.SqlLikeEscape;

/**
 * 越权日志 Service 实现类
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccessAuditLogServiceImpl implements AccessAuditLogService {

    private final AccessAuditLogMapper accessAuditLogMapper;

    /** 分页 COUNT 上限：超过后 total 展示为封顶值，避免深表大范围 COUNT 拖住分页请求 */

    @Override
    public void saveLog(AccessAuditLog logRecord) {
        log.debug("保存越权日志, userId: {}, uri: {}, requiredPerm: {}",
                logRecord.getUserId(), logRecord.getAccessUri(), logRecord.getRequiredPerm());
        logRecord.setId(IdUtil.nextId());
        logRecord.setCreateTime(LocalDateTime.now(TimeZones.CN));
        accessAuditLogMapper.insert(logRecord);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int saveBatch(List<AccessAuditLog> logs) {
        if (logs == null || logs.isEmpty()) {
            return 0;
        }
        LocalDateTime now = LocalDateTime.now(TimeZones.CN);
        for (AccessAuditLog logRecord : logs) {
            logRecord.setId(IdUtil.nextId());
            logRecord.setCreateTime(now);
        }
        // ON DUPLICATE KEY UPDATE id=id：message_id 唯一键冲突时 no-op 返回 0 行（而非报错），
        // 受影响行数交给消费端判断"整批重复消息"的幂等成功语义
        int affected = accessAuditLogMapper.insertBatch(logs);
        log.debug("批量保存越权日志 {} 条, 实际插入 {} 条", logs.size(), affected);
        return affected;
    }

    @Override
    public PageResult<AccessAuditLog> page(AccessAuditLogPageQuery query) {
        log.debug("[page] 分页查询越权日志, pageNum={}, pageSize={}", query.getPageNum(), query.getPageSize());
        //@AI-GEN:2026-11-19 [FIX] by [GLM] CHB COD-SQL-04：LIKE 模糊字段预转义（%/_/反斜杠 按字面匹配，XML 已配 ESCAPE）
        query.setUsername(SqlLikeEscape.escape(query.getUsername()));
        query.setAccessUri(SqlLikeEscape.escape(query.getAccessUri()));
        query.setKeyword(SqlLikeEscape.escape(query.getKeyword()));
        int offset = (query.getPageNum() - 1) * query.getPageSize();
        List<AccessAuditLog> records = accessAuditLogMapper.selectPage(query, offset, query.getPageSize());
        Long total = accessAuditLogMapper.countByCondition(query);
        log.debug("[page] 查询越权日志完成, 共 {} 条", total);
        return PageResult.of(records, total, query.getPageNum(), query.getPageSize());
    }

    /** //@AI-GEN:2026-11-07 [NEW] by [GLM] CHB 详情按 id 取全列（预留） */
    @Override
    public AccessAuditLog getById(Long id) {
        AccessAuditLog detail = accessAuditLogMapper.selectDetailById(id);
        if (detail == null) {
            throw new com.aidemo.common.exception.BusinessException("访问审计日志不存在");
        }
        return detail;
    }
}
