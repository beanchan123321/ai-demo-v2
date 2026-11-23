// @AI-GEN:2026-11-24 [NEW] by [Codex] vue_developer - 角色组管理接口（V1 src/api/roleGroup.js 同口径迁移）
// 口径：V2 分页读接口统一 POST + JSON body；页面不拼接域名与环境地址。
import request from '@web/shared/src/request'

export function getRoleGroupPage(params) {
  return request({ url: '/admin/role-group/page', method: 'post', data: params })
}

export function getRoleGroupList() {
  return request({ url: '/admin/role-group/list', method: 'get', silent: true })
}

// 详情弹窗即时打开并带 v-loading（RoleGroupList detailLoading），豁免全局遮罩
export function getRoleGroupDetail(id) {
  return request({ url: '/admin/role-group/detail', method: 'post', data: { id }, processing: false })
}

export function createRoleGroup(data) {
  return request({ url: '/admin/role-group', method: 'post', data, processing: false })
}

export function updateRoleGroup(id, data) {
  return request({ url: '/admin/role-group/update', method: 'post', data: { ...data, id }, processing: false })
}

export function deleteRoleGroup(id) {
  return request({ url: '/admin/role-group/delete', method: 'post', data: { id }, processing: false })
}

export function batchDeleteRoleGroups(ids) {
  return request({ url: '/admin/role-group/batch-delete', method: 'post', data: { ids }, processing: false })
}
