//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB - saveBatch 返回 insertBatch 受影响行数（ON DUPLICATE KEY UPDATE no-op 时为 0=整批重复消息，供消费端判幂等成功）
package com.aidemo.api.log.service.impl;

import com.aidemo.api.log.entity.OperationExceptionLog;
import com.aidemo.api.log.mapper.OperationExceptionLogMapper;
import com.aidemo.api.log.service.OperationExceptionLogService;
import com.aidemo.api.log.vo.ExceptionLogPageQuery;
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
 * 操作异常日志 Service 实现类
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OperationExceptionLogServiceImpl implements OperationExceptionLogService {

    private final OperationExceptionLogMapper operationExceptionLogMapper;

    /** 分页 COUNT 上限：超过后 total 展示为封顶值，避免深表大范围 COUNT 拖住分页请求 */

    @Override
    public void saveLog(OperationExceptionLog logRecord) {
        log.debug("保存操作异常日志, module: {}, operation: {}, exceptionType: {}",
                logRecord.getModule(), logRecord.getOperation(), logRecord.getExceptionType());
        logRecord.setId(IdUtil.nextId());
        logRecord.setCreateTime(LocalDateTime.now(TimeZones.CN));
        operationExceptionLogMapper.insert(logRecord);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int saveBatch(List<OperationExceptionLog> logs) {
        if (logs == null || logs.isEmpty()) {
            return 0;
        }
        LocalDateTime now = LocalDateTime.now(TimeZones.CN);
        for (OperationExceptionLog logRecord : logs) {
            logRecord.setId(IdUtil.nextId());
            logRecord.setCreateTime(now);
        }
        // ON DUPLICATE KEY UPDATE id=id：message_id 唯一键冲突时 no-op 返回 0 行（而非报错），
        // 受影响行数交给消费端判断"整批重复消息"的幂等成功语义
        int affected = operationExceptionLogMapper.insertBatch(logs);
        log.debug("批量保存操作异常日志 {} 条, 实际插入 {} 条", logs.size(), affected);
        return affected;
    }

    @Override
    public PageResult<OperationExceptionLog> page(ExceptionLogPageQuery query) {
        log.debug("[page] 分页查询操作异常日志, pageNum={}, pageSize={}", query.getPageNum(), query.getPageSize());
        //@AI-GEN:2026-11-19 [FIX] by [GLM] CHB COD-SQL-04：LIKE 模糊字段预转义（%/_/反斜杠 按字面匹配，XML 已配 ESCAPE）
        query.setOperatorName(SqlLikeEscape.escape(query.getOperatorName()));
        query.setExceptionType(SqlLikeEscape.escape(query.getExceptionType()));
        query.setKeyword(SqlLikeEscape.escape(query.getKeyword()));
        int offset = (query.getPageNum() - 1) * query.getPageSize();
        List<OperationExceptionLog> records = operationExceptionLogMapper.selectPage(query, offset, query.getPageSize());
        Long total = operationExceptionLogMapper.countByCondition(query);
        log.debug("[page] 查询操作异常日志完成, 共 {} 条", total);
        return PageResult.of(records, total, query.getPageNum(), query.getPageSize());
    }

    /** //@AI-GEN:2026-11-07 [NEW] by [GLM] CHB 详情按 id 取全列 */
    @Override
    public OperationExceptionLog getById(Long id) {
        OperationExceptionLog detail = operationExceptionLogMapper.selectDetailById(id);
        if (detail == null) {
            throw new com.aidemo.common.exception.BusinessException("异常日志不存在");
        }
        return detail;
    }
}
