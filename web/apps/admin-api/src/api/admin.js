// @AI-GEN:2026-11-23 [NEW] by [Codex] vue_developer - admin-api 系统管理域统一请求封装
// 口径：web/docs/API-CONTRACT.md；统一从 shared request 引入，页面不拼接域名与环境地址。
import request from '@web/shared/src/request'

/* ---------------- 用户管理 ---------------- */

// 用户分页（V2 分页读接口统一 POST + JSON body）
export function getUserPage(params) {
  return request({ url: '/admin/user/page', method: 'post', data: params })
}

export function getUserVO(id) {
  return request({ url: '/admin/user/vo', method: 'post', data: { id } })
}

export function createUser(data) {
  return request({ url: '/admin/user', method: 'post', data })
}

export function updateUser(id, data) {
  return request({ url: '/admin/user/update', method: 'post', data: { ...data, id } })
}

export function deleteUser(id) {
  return request({ url: '/admin/user/delete', method: 'post', data: { id } })
}

export function updateUserStatus(id, status) {
  return request({ url: '/admin/user/status', method: 'post', data: { id, status } })
}

export function resetUserPassword(id, newPassword) {
  return request({ url: '/admin/user/reset-password', method: 'post', data: { id, newPassword } })
}

/* ---------------- 角色管理 ---------------- */

export function getRolePage(params) {
  return request({ url: '/admin/role/page', method: 'post', data: params })
}

// 角色下拉（仅启用角色），用于用户表单
export function getRoleList() {
  return request({ url: '/admin/role/list', method: 'get', silent: true })
}

export function saveRole(data) {
  return request({ url: '/admin/role/save', method: 'post', data })
}

export function updateRole(id, data) {
  return request({ url: '/admin/role/update', method: 'post', data: { ...data, id } })
}

export function deleteRole(id) {
  return request({ url: '/admin/role/delete', method: 'post', data: { id } })
}

/* ---------------- 菜单 / 权限 ---------------- */

export function getMenuTree() {
  return request({ url: '/admin/menu/tree', method: 'get' })
}

export function getPermissionPage(params) {
  return request({ url: '/admin/permission/page', method: 'post', data: params })
}

/* ---------------- 组织管理 ---------------- */

export function getDeptTree() {
  return request({ url: '/admin/dept/tree', method: 'get', silent: true })
}

/* ---------------- 系统配置 ---------------- */

export function getSystemConfig() {
  return request({ url: '/admin/config', method: 'get' })
}

// 批量保存：服务端按配置键白名单校验
export function saveSystemConfig(configs) {
  return request({ url: '/admin/config', method: 'post', data: { configs } })
}

/* ---------------- 微服务管理 ---------------- */

export function getMicroAppPage(params) {
  return request({ url: '/admin/micro-app/page', method: 'post', data: params })
}

export function saveMicroApp(data) {
  return request({ url: '/admin/micro-app/save', method: 'post', data })
}

export function updateMicroApp(id, data) {
  return request({ url: '/admin/micro-app/update', method: 'post', data: { ...data, id } })
}

export function deleteMicroApp(id) {
  return request({ url: '/admin/micro-app/delete', method: 'post', data: { id } })
}

export function updateMicroAppStatus(id, status) {
  return request({ url: '/admin/micro-app/status', method: 'post', data: { id, status } })
}
