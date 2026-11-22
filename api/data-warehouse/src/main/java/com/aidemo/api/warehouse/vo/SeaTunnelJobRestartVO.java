//@AI-GEN:2026-11-19 [NEW] by [GLM] CHB 作业重启结果回传：新作业号+引擎侧即时状态（UXP-11 完成反馈真实性）
package com.aidemo.api.warehouse.vo;

import lombok.Data;

/**
 * SeaTunnel 作业重启结果：如实回传旧作业终态与新作业去向，
 * 供前端给出可验证的完成反馈（UXP-11：完成提示必须说明去向与当前状态，不笼统报成功）。
 */
@Data
public class SeaTunnelJobRestartVO {

    /** 被重启的原作业 ID：已在重启链路内停止并确认终态，作业页该行显示 CANCELED */
    private String oldJobId;

    /** 重启后新提交的作业 ID（dw_seatunnel_job 新增一行，列表按 create_time 倒序在最上方） */
    private String newJobId;

    /**
     * 新作业提交后即时查询的引擎侧状态（RUNNING/CREATED/SCHEDULED/STARTING/FINISHED/FAILED/...）。
     * 查询失败或状态未知为 UNKNOWN——不隐瞒，由前端如实提示"未能确认，请在列表中核对"。
     */
    private String newJobStatus;
}
