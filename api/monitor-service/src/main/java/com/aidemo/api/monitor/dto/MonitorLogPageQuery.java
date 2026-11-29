//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB URL去ID
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S9438：pageNum/pageSize 补显式 setter
//（Lombok 生成的 setter 分析器不可见，显式声明消除“永不重赋值”误报，行为不变）
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S103 长行拆分 / S109 魔法值常量化（默认页大小 50）
package com.aidemo.api.monitor.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 规则执行记录分页查询请求体：GET /api/monitor/log/page（ruleId 属 ID 类参数）
 * 翻转为 POST + JSON body，字段名与原 query 参数一致（契约第 2 条）。
 */
@Data
public class MonitorLogPageQuery {

    /** 默认每页条数（S109 常量化） */
    private static final int DEFAULT_PAGE_SIZE = 50;

    /** 监控规则 ID（必填，本端点因该 ID 类参数而翻转） */
    @NotNull(message = "规则ID不能为空")
    private Long ruleId;

    /** 开始时间（可选，ISO yyyy-MM-dd'T'HH:mm:ss） */
    private LocalDateTime startTime;

    /** 结束时间（可选） */
    private LocalDateTime endTime;

    /** 页码，默认 1（上限 2000，Controller 侧钳制） */
    private Integer pageNum = 1;

    /** 每页条数，默认 50（上限 200，Controller 侧钳制） */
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
