// @AI-GEN:2026-11-24 [NEW] by [Codex] vue_developer - 系统消息接口（V1 src/api/systemMessage.js 同口径迁移）
import request from '@web/shared/src/request'

// 分页查询我的系统消息（每人只能看到自己的）；查询端点豁免全局遮罩
export function getMyMessages(params) {
  return request({ url: '/admin/message/page', method: 'get', params, silent: true })
}

// 我的未读数（角标轮询）
export function getUnreadCount() {
  return request({ url: '/admin/message/unread-count', method: 'get', silent: true })
}

// 标记单条已读
export function markMessageRead(id) {
  return request({ url: '/admin/message/read', method: 'post', data: { id }, silent: true })
}

// 全部标记已读
export function markAllMessagesRead() {
  return request({ url: '/admin/message/read-all', method: 'post', processing: false })
}

// 删除消息（勾选删除 / 行内单条删除共用，单条时 ids 只有一个元素）
export function deleteMessages(ids) {
  return request({ url: '/admin/message/delete', method: 'post', data: { ids }, processing: false })
}

// 清空当前用户的全部消息（忽略列表页筛选条件，不可恢复）
export function clearMessages() {
  return request({ url: '/admin/message/clear', method: 'post', processing: false })
}
