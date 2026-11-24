/**
 * 站内信变更事件（跨组件同步未读数）。
 *
 * 背景：顶栏铃铛 SysMessageBell 与列表页 SysMessage 各自持有一份未读数，
 * 任一页面执行「查看即已读 / 全部已读 / 删除 / 清空」后若只刷新自己那份，
 * 另一处的角标会停留在旧值（最长要等 60s 轮询才收敛）。
 *
 * 约定：任一处完成写操作后调用 emitMessagesChanged()；
 * 需要保持一致的组件用 onMessagesChanged(handler) 订阅，handler 内只做读请求，禁止再 emit（避免事件回环）。
 */
export const MESSAGE_CHANGED_EVENT = 'aidemo:message-changed';

/** 广播站内信已变更（写操作成功后调用） */
export function emitMessagesChanged() {
  if (typeof window === 'undefined') return;
  window.dispatchEvent(new CustomEvent(MESSAGE_CHANGED_EVENT));
}

/**
 * 订阅站内信变更事件。
 *
 * @param {Function} handler 变更回调（内部应只刷新未读数/列表，不要再次 emit）
 * @returns {Function} 取消订阅函数，组件卸载时调用
 */
export function onMessagesChanged(handler) {
  if (typeof window === 'undefined') return () => {};
  window.addEventListener(MESSAGE_CHANGED_EVENT, handler);
  return () => window.removeEventListener(MESSAGE_CHANGED_EVENT, handler);
}
