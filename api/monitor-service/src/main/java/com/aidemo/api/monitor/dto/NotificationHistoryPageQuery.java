//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB URL去ID
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S9438：pageNum/pageSize 补显式 setter
//（Lombok 生成的 setter 分析器不可见，显式声明消除“永不重赋值”误报，行为不变）
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S103 长行拆分 / S109 魔法值常量化（默认页大小 20）
package com.aidemo.api.monitor.dto;

import lombok.Data;

/**
 * 通知历史分页查询请求体：GET /api/monitor/history/page（ruleId 属 ID 类参数）
 * 翻转为 POST + JSON body，字段名与原 query 参数一致（契约第 2 条）。
 */
@Data
public class NotificationHistoryPageQuery {

    /** 默认每页条数（S109 常量化） */
    private static final int DEFAULT_PAGE_SIZE = 20;

    /** 监控规则 ID（可选筛选） */
    private Long ruleId;

    /** 规则名称模糊查询（可选） */
    private String ruleName;

    /** 渠道类型（可选） */
    private String channelType;

    /** 发送状态（可选） */
    private String sendStatus;

    /** 页码，默认 1 */
    private Integer pageNum = 1;

    /** 每页条数，默认 20 */
    private Integer pageSize = DEFAULT_PAGE_SIZE;

    /** 显式 getter：Lombok 生成的实现 Sonar 不可见（S1450/S9438） //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB */
    public Integer getPageNum() {
        return pageNum;
    }

    /** 显式 getter */
    public Integer getPageSize() {
        return pageSize;
    }

    /** 显式 setter：Lombok 生成的实现 Sonar 不可见（S9438），语义与 Lombok 版一致 */
    public void setPageNum(Integer pageNum) {
        this.pageNum = pageNum;
    }

    /** 显式 setter：Lombok 生成的实现 Sonar 不可见（S9438），语义与 Lombok 版一致 */
    public void setPageSize(Integer pageSize) {
        this.pageSize = pageSize;
    }
}
