//@AI-GEN:2026-11-09 [NEW] by [GLM] ZR 编辑器保存批量化：单请求+单事务+一条操作日志替代 N 次串行 chart/save
package com.aidemo.api.bi.vo;

import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 批量保存图表请求体。
 * <p>charts 内元素与单个 ChartSaveRequest 结构一致；新建图表 id 传 null（或前端生成 ID 走服务端补偿创建），
 * 已有图表带 id 走更新。返回按入参顺序排列的图表 ID 列表（字符串，雪花精度）。
 * <p>//@AI-GEN:2026-11-11 [FIX] by [GLM] CHB P0-4：charts 与 deletedIds 上限 200，
 * 配合 Controller @Valid 防超大批量请求拖垮单事务（N2/N3）。
 */
@Data
public class ChartBatchSaveRequest {

    /** 所属大屏 ID（charts 内元素未单独携带 panelId 时使用） */
    private Long panelId;

    /** 批量保存的图表（上限 200 //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB） */
    @Size(max = 200, message = "单次批量保存图表数量不能超过 200")
    private List<ChartSaveRequest> charts;

    /** 待删除图表 ID 列表（同事务删除，与 charts upsert 原子提交；上限 200 //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB） */
    @Size(max = 200, message = "单次批量删除图表数量不能超过 200")
    private List<String> deletedIds;
}
