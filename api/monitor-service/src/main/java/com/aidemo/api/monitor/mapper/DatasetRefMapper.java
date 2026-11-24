package com.aidemo.api.monitor.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/**
 * 数据集引用查询 Mapper：汇总监控侧占用某数据集的资源。
 *
 * <p>引用通道：{@code monitor_rule.dataset_id} —— 监控规则绑定数据集。
 * AI 报告任务通道已随 A13（2026-11-13）下线移除，ai_monitor_task 表在
 * {@code 20261113-drop-ai-monitor-tables.sql} 删除清单内。</p>
 *
 * //@AI-GEN:2026-10-22 [NEW] by CHB
 * //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB（P1清 A13 尾巴：引用通道只剩 MONITOR_RULE）
 */
@Mapper
public interface DatasetRefMapper {

    /**
     * 查询引用指定数据集的数据集级资源（监控规则）。
     *
     * @param datasetId 数据集 ID（data-warehouse 的 dw_dataset_table.id）
     * @return 每项含 type(MONITOR_RULE)、id、name、status(enabled/disabled)
     */
    List<Map<String, Object>> selectRefsByDataset(@Param("datasetId") Long datasetId);
}
