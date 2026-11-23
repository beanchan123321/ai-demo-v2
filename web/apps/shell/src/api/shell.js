import request from '@web/shared/src/request'

export function login(data) {
  return request({ url: '/admin/user/login', method: 'post', data })
}

export function logout() {
  return request({ url: '/admin/user/logout', method: 'post', data: {}, silent: true })
}

export function getPublicConfig() {
  return request({ url: '/admin/config/public', method: 'get', silent: true })
}

export function getOverview() {
  return request({ url: '/overview', method: 'get' })
}

export function getUnreadCount() {
  return request({ url: '/admin/message/unread-count', method: 'get', silent: true })
}

export function getMessages(params) {
  return request({ url: '/admin/message/page', method: 'post', data: params })
}

export function markMessagesRead() {
  return request({ url: '/admin/message/read', method: 'post', data: {} })
}
