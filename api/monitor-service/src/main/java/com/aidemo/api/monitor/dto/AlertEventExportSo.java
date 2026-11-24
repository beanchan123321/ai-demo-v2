//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB URL去ID
package com.aidemo.api.monitor.dto;

import lombok.Data;

import java.util.List;

/**
 * 告警事件导出请求体：GET /api/monitor/alert-event/export（ids 为 ID 类参数列表）
 * 翻转为 POST + JSON body，字段名与原 query 参数一致（契约第 2 条）。
 * ids 为空 = 按过滤条件导出全部（与原可空语义一致）。
 */
@Data
public class AlertEventExportSo {

    /** 勾选的告警事件 ID 列表（可选；不传=按条件导出全部） */
    private List<Long> ids;

    /** 关键字（可选） */
    private String keyword;

    /** 告警类型（可选） */
    private String alertType;

    /** 告警等级（可选） */
    private String alertLevel;

    /** 站内已读状态（可选） */
    private Integer siteRead;
}
