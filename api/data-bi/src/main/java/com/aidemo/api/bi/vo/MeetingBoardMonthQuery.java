//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB URL去ID
package com.aidemo.api.bi.vo;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 会议看板月视图查询请求体：GET /api/bi/meeting-board/month（year+month+orgId+supportStaffs）
 * 翻转为 POST + JSON body，字段名不变（契约第 2 条）。
 * orgId 属 ID 类参数（翻转触发原因之一），但按业务可为空——不传即查全部组织。
 */
@Data
public class MeetingBoardMonthQuery {

    @NotNull(message = "年份不能为空")
    private Integer year;

    @NotNull(message = "月份不能为空")
    private Integer month;

    /** 组织 ID（可选；不传=不限组织） */
    private Long orgId;

    /** 支撑人员（可选筛选） */
    private String supportStaffs;
}
