//@AI-GEN:2026-11-19 [NEW] by [GLM] CHB 重启完成反馈分级（UXP-11 完成反馈真实性）：按后端回传的真实状态分级，不笼统报成功
// SeaTunnel 作业页重启结果提示。后端 /jobs/restart 回传 { oldJobId, newJobId, newJobStatus }：
// RUNNING=完成；CREATED/SCHEDULED/STARTING=已提交待启动（如实告知等待）；UNKNOWN=未能确认（请用户核对）。
// 背景：重启后被点击的旧行固定显示「已取消」，若只提示"重启成功"，用户会把旧行状态误读为失败。
import { jobStatusLabel } from './jobStatusText';

/** 携带新作业 ID 的完成提示展示时长（UXP-07 默认 3s 的例外，辨认长 ID 需要时间） */
export const RESTART_MESSAGE_DURATION = 6000;

/**
 * 可重启的作业状态白名单（UXP-09：不可执行的操作不渲染按钮，白名单式——未知状态一律不显示）。
 * CANCELED 是终态历史行：SeaTunnel 作业到终态即不可变，对旧行重启要么被后端
 * 历史作业护栏拒绝、要么误停任务当前作业，恢复/重启一律走任务当前作业行或同步任务页。
 */
export const RESTARTABLE_STATUSES = ['RUNNING', 'CREATED', 'SCHEDULED', 'STARTING', 'FAILED', 'FINISHED'];

/** 可停止 = 仅运行中作业（CREATED/SCHEDULED/STARTING 属启动中间态，此刻停止由任务页操作） */
export const STOPPABLE_STATUSES = ['RUNNING'];

export function isRestartable(status) {
  return RESTARTABLE_STATUSES.includes((status || '').toUpperCase());
}

export function isStoppable(status) {
  return STOPPABLE_STATUSES.includes((status || '').toUpperCase());
}

/**
 * 按重启结果数据生成完成提示（type: success|warning）。
 * @param {Object|null} data 后端返回的 { oldJobId, newJobId, newJobStatus }
 * @returns {{type: string, text: string}}
 */
export function buildRestartMessage(data) {
  const newId = data?.newJobId;
  const status = (data?.newJobStatus || '').toUpperCase();
  if (!newId) {
    return { type: 'warning', text: '重启已提交，但未能确认新作业号，请在列表中核对' };
  }
  if (status === 'RUNNING') {
    return { type: 'success', text: `重启完成：原作业已停止（该行显示已取消），新作业 ${newId} 已在运行` };
  }
  if (['CREATED', 'SCHEDULED', 'STARTING'].includes(status)) {
    return {
      type: 'warning',
      text: `重启已提交：新作业 ${newId} 正在启动（当前状态 ${jobStatusLabel(status)}），请稍后在列表中确认进入运行中`
    };
  }
  if (status === 'UNKNOWN') {
    return { type: 'warning', text: `重启已提交：新作业 ${newId}，暂时未能确认运行状态，请稍后在列表中确认` };
  }
  return { type: 'success', text: `重启完成：新作业 ${newId} 当前状态 ${status ? jobStatusLabel(status) : '未知'}` };
}
