import request from '@web/shared/src/request'

export function login(data) {
  // 按钮自带 loading，按「按钮优先」规则关闭全屏遮罩，避免双层进行中反馈
  return request({ url: '/admin/user/login', method: 'post', data, processing: false })
}

export function loginTotp(data) {
  return request({ url: '/admin/user/login/totp', method: 'post', data, processing: false })
}

// 【等保2.0】图形验证码（匿名获取）；失败不弹全局提示，由登录页就地降级
export function getCaptcha() {
  return request({ url: '/admin/user/captcha', method: 'get', silent: true, processing: false })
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
