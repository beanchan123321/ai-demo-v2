//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB URL去ID
package com.aidemo.api.bi.vo;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 会议看板日视图查询请求体：GET /api/bi/meeting-board/day 与 /day-detail 翻转为
 * POST + JSON body 共用，字段名不变（契约第 2 条）。
 * orgId 属 ID 类参数（翻转触发原因之一），但按业务可为空——不传即查全部组织。
 */
@Data
public class MeetingBoardDayQuery {

    /** 日期（yyyy-MM-dd） */
    @NotBlank(message = "日期不能为空")
    private String date;

    /** 组织 ID（可选；不传=不限组织） */
    private Long orgId;

    /** 支撑人员（可选筛选） */
    private String supportStaffs;
}
