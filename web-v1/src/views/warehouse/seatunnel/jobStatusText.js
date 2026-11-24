//@AI-GEN:2026-11-19 [NEW] by [GLM] CHB SeaTunnel 作业页枚举值中文映射（FMT-07：状态/类型代码值禁止裸渲染）
// 同域词汇与筛选下拉、同步任务页（sync/index.vue statusLabel）保持一致；未知代码回退显示原文（fail-visible）。

/** SeaTunnel 作业状态 → 中文（CANCELLED 双 L 变体一并归入已取消） */
export const JOB_STATUS_LABELS = {
  RUNNING: '运行中',
  FINISHED: '已完成',
  FAILED: '失败',
  CANCELED: '已取消',
  CANCELLED: '已取消',
  CREATED: '已创建',
  SCHEDULED: '已调度',
  STARTING: '启动中'
};

export function jobStatusLabel(status) {
  return JOB_STATUS_LABELS[(status || '').toUpperCase()] || status;
}

/** 作业类型 → 中文 */
export const JOB_TYPE_LABELS = {
  cdc_sync: 'CDC 同步',
  BATCH: '批量'
};

export function jobTypeLabel(type) {
  return JOB_TYPE_LABELS[type] || type;
}
