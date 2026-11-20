package com.aidemo.api.log.vo;

import com.aidemo.common.result.BasePageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

//@AI-GEN:2026-11-06 [FIX] by [GLM] CHB - 深翻页钳制 pageNum≤2000（对齐 OperationLogPageQuery PERF-008）
@Data
@EqualsAndHashCode(callSuper = true)
public class AccessAuditLogPageQuery extends BasePageQuery {

    @Override
    public void setPageNum(Integer pageNum) {
        Integer v = (pageNum == null || pageNum < 1) ? 1 : pageNum;
        super.setPageNum(Math.min(v, 2000));
    }

    private String username;
    private String accessUri;

    //@AI-GEN:2026-11-07 [MOD] by [GLM] CHB（keyword 只匹配非 TEXT 列：URI/用户名/IP/权限/服务，不再扫 error_message）
    private String keyword;
    private String startTime;
    private String endTime;
}
