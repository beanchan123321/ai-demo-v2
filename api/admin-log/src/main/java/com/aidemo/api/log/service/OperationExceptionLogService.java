//@AI-GEN:2026-10-23 [MOD] by [GLM] CHB
//@AI-GEN:2026-11-07 [MOD] by [GLM] CHB - 新增 getById：列表页已去 TEXT/LONGTEXT 大字段，详情弹窗按 id 取全列
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB - saveBatch 返回受影响行数：ON DUPLICATE KEY UPDATE no-op 吞掉唯一键冲突后返回 0 行，消费端需凭此识别"整批重复消息"的幂等成功语义
package com.aidemo.api.log.service;

import com.aidemo.api.log.entity.OperationExceptionLog;
import com.aidemo.api.log.vo.ExceptionLogPageQuery;
import com.aidemo.common.result.PageResult;

import java.util.List;

/**
 * 操作异常日志 Service 接口
 */
public interface OperationExceptionLogService {

    /**
     * 保存操作异常日志
     */
    void saveLog(OperationExceptionLog log);

    /**
     * 批量保存操作异常日志（单事务多行插入）
     *
     * @return 实际插入行数；0 表示整批命中 message_id 唯一键（重复消息，幂等成功而非失败）
     */
    int saveBatch(List<OperationExceptionLog> logs);

    /**
     * 分页查询操作异常日志
     */
    PageResult<OperationExceptionLog> page(ExceptionLogPageQuery query);

    /**
     * 按 id 查询异常日志详情（含 request_params/exception_message/stack_trace 大字段）
     * //@AI-GEN:2026-11-07 [NEW] by [GLM] CHB
     */
    OperationExceptionLog getById(Long id);
}
