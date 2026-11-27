//@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 系统消息「来源」英文服务码转中文显示字典
/**
 * 系统消息「来源」显示字典
 *
 * 数据库 sys_user.sys_message.source 存的是各生产服务的英文标识（稳定码，不做迁移）：
 *  1. terminal-monitoring  —— 终端监控（告警首告 / 手动重启 / 自动重启站内信）
 *  2. VIDEO_DETECTION     —— 视频检测（画面分析任务告警，vds 投递）
 *  3. monitor-service     —— 智能监控（监控规则 / 告警事件通知，经 sys-message-event 投递）
 *
 * 维护约定：新增来源码时在此登记中文名；未登记的值原样展示，避免消息页出现空白。
 */
const SOURCE_LABELS = {
  'terminal-monitoring': '终端监控',
  VIDEO_DETECTION: '视频检测',
  'monitor-service': '智能监控'
};

export function messageSourceLabel(source) {
  if (!source) return '-';
  const key = String(source).trim();
  return SOURCE_LABELS[key] || SOURCE_LABELS[key.toUpperCase()] || key;
}

export default SOURCE_LABELS;
