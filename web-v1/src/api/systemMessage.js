//@AI-GEN:2026-10-27 [NEW] by [GLM] CHB
import request from '@/utils/request';

/** 分页查询我的系统消息（每人只能看到自己的） */
export function getMyMessages(params) {
  return request({ url: '/admin/message/page', silent: true, method: 'get', params });
}

/** 我的未读数（角标轮询） */
export function getUnreadCount() {
  return request({ url: '/admin/message/unread-count', silent: true, method: 'get' });
}

/** 标记单条已读 */
export function markMessageRead(id) {
  return request({ url: '/admin/message/read', silent: true, method: 'post', data: { id } });
}

/** 全部标记已读 */
export function markAllMessagesRead() {
  return request({ url: '/admin/message/read-all', silent: true, method: 'post' });
}

/** 删除消息（勾选删除 / 行内单条删除共用，单条时 ids 只有一个元素） */
export function deleteMessages(ids) {
  return request({ url: '/admin/message/delete', method: 'post', data: { ids } });
}

/** 清空当前用户的全部消息（忽略列表页筛选条件，不可恢复） */
export function clearMessages() {
  return request({ url: '/admin/message/clear', method: 'post' });
}
