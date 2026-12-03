package com.aidemo.api.warehouse.service;

import com.aidemo.api.warehouse.vo.AuditLogPageQuery;
import com.aidemo.api.warehouse.vo.AuditLogRecordVO;
import com.aidemo.common.result.PageResult;

import java.util.Map;

/**
 * 等保安全审计数据集查询服务（只读消费 Doris datahub.dwd_admin_audit_log）
 */
public interface AuditLogDatasetService {

    /**
     * 分页查询等保安全审计日志
     */
    PageResult<AuditLogRecordVO> page(AuditLogPageQuery query);

    /**
     * 查询单条等保安全审计详情（含变更前后脱敏快照）
     */
    AuditLogRecordVO getDetailById(Long id);

    /**
     * 获取数据集语义元数据、枚举字典与脱敏标注
     */
    Map<String, Object> getDatasetMeta();
}
