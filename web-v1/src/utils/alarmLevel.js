//@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 告警等级配色唯一映射（一级红/二级黄/三级蓝），供指标告警、画面实时警告、任务详情与告警策略共用

/**
 * 告警等级元数据（视频检测 1/2/3 级、终端指标 1/2/3 级同口径）。
 *
 * 配色约束：一级红、二级黄、三级蓝。
 * 不要用 el-tag 的 type（danger/warning/primary）推导配色——全站主色已切绿色，
 * primary 会渲染成绿色，导致三级告警看起来不是蓝色。
 *
 * 两个文字色：textColor 用于彩色填充标签（黄底配深棕字）；inkColor 用于白底上的等级文字
 * （策略下拉），黄底文字不能直接铺在白底上，否则看不清。
 */
export const ALARM_LEVEL_META = {
  // FS-03：告警等级色是业务语义色，跨皮肤固定，禁止令牌化（本文件在门禁豁免清单里）
  1: { name: '一级', label: '一级告警', color: '#f56c6c', textColor: '#ffffff', inkColor: '#d9363e' },
  2: { name: '二级', label: '二级告警', color: '#fbc02d', textColor: '#6b4e00', inkColor: '#8a6100' },
  3: { name: '三级', label: '三级告警', color: '#409eff', textColor: '#ffffff', inkColor: '#1677c8' },
  // 策略未配置该告警类型时后端生成的派生等级：灰色展示，不推送
  10: { name: '未配置', label: '未配置等级', color: '#909399', textColor: '#ffffff', inkColor: '#606266' },
};

const FALLBACK = { name: '-', label: '未知等级', color: '#909399', textColor: '#ffffff', inkColor: '#606266' };

/** 等级 → 元数据；未知/空值回退灰色，避免运行时模板取值报错 */
export function alarmLevelOf(level) {
  return ALARM_LEVEL_META[Number(level)] || FALLBACK;
}

/** 等级标签名称（列表模板拼接「…告警」时用 name，完整文案用 label） */
export function alarmLevelName(level) {
  return alarmLevelOf(level).name;
}

/**
 * 等级标签内联样式：直接铺满 el-tag（effect="dark"），背景/边框/文字三色一次给全。
 * 黄色底色配深棕文字，保证小尺寸标签的可读性。
 */
export function alarmLevelStyle(level) {
  const meta = alarmLevelOf(level);
  return { backgroundColor: meta.color, borderColor: meta.color, color: meta.textColor };
}
