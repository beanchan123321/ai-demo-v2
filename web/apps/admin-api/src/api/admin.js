// @AI-GEN:2026-11-23 [NEW] by [Codex] vue_developer - admin-api 系统管理域统一请求封装
// 口径：web/docs/API-CONTRACT.md；统一从 shared request 引入，页面不拼接域名与环境地址。
import request from '@web/shared/src/request'

/* ---------------- 用户管理 ---------------- */

// 用户分页（V2 分页读接口统一 POST + JSON body）
export function getUserPage(params) {
  return request({ url: '/admin/user/page', method: 'post', data: params })
}

export function getUserVO(id) {
  // 后端 SysUserController 详情为 POST /api/admin/user/detail（body IdSo）
  return request({ url: '/admin/user/detail', method: 'post', data: { id } })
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
  // 后端为系统生成模式：不接收明文密码，返回一次性明文供管理员转交
  return request({ url: '/admin/user/reset-password', method: 'post', data: { id, newPassword } })
}

// 用户批量导入（multipart xlsx），返回 { total, success, fail, errors[] }
export function importUsers(formData) {
  return request({
    url: '/admin/user/import',
    method: 'post',
    data: formData,
    headers: { 'Content-Type': 'multipart/form-data' },
    processing: false
  })
}

// 用户导入模板（xlsx blob）
export function downloadUserTemplate() {
  return request({ url: '/admin/user/import/template', method: 'get', responseType: 'blob' })
}

// 用户导出（xlsx blob）：ids 为空=按筛选条件导出全部匹配用户
export function exportUsers(data) {
  return request({ url: '/admin/user/export', method: 'post', data, responseType: 'blob', processing: false })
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
  // 后端 SysRoleController 新增为 POST /api/admin/role（无 /save 子路径）
  return request({ url: '/admin/role', method: 'post', data })
}

export function updateRole(id, data) {
  return request({ url: '/admin/role/update', method: 'post', data: { ...data, id } })
}

export function deleteRole(id) {
  return request({ url: '/admin/role/delete', method: 'post', data: { id } })
}

export function getRoleDetail(id) {
  return request({ url: '/admin/role/detail', method: 'post', data: { id }, processing: false })
}

export function getRoleMenus(id) {
  return request({ url: '/admin/role/menus/query', method: 'post', data: { id }, processing: false })
}

export function assignRoleMenus(id, menuIds) {
  return request({ url: '/admin/role/menus', method: 'post', data: { roleId: id, menuIds }, processing: false })
}

export function getRolePermissions(id) {
  return request({ url: '/admin/role/permissions/query', method: 'post', data: { id }, processing: false })
}

export function assignRolePermissions(id, permissionIds) {
  return request({ url: '/admin/role/permissions', method: 'post', data: { roleId: id, permissionIds }, processing: false })
}

export function getRoleUsers(id) {
  return request({ url: '/admin/role/users/query', method: 'post', data: { id }, processing: false })
}

export function assignRoleUsers(id, userIds) {
  return request({ url: '/admin/role/users', method: 'post', data: { roleId: id, userIds }, processing: false })
}

/* ---------------- 菜单 / 权限 ---------------- */

export function getMenuTree() {
  return request({ url: '/admin/menu/tree', method: 'get' })
}

export function createMenu(data) {
  return request({ url: '/admin/menu', method: 'post', data, processing: false })
}

export function updateMenu(id, data) {
  return request({ url: '/admin/menu/update', method: 'post', data: { ...data, id }, processing: false })
}

export function deleteMenu(id) {
  return request({ url: '/admin/menu/delete', method: 'post', data: { id }, processing: false })
}

export function getPermissionPage(params) {
  return request({ url: '/admin/permission/page', method: 'post', data: params })
}

export function getPermissionList(permType) {
  return request({ url: '/admin/permission/list', method: 'get', params: permType === '' || permType === undefined ? {} : { permType }, silent: true })
}

// 按菜单查询权限（返回该菜单下全部权限点，不分页）
export function getPermissionsByMenu(menuId) {
  return request({ url: '/admin/permission/menu', method: 'post', data: { menuId }, processing: false })
}

export function createPermission(data) {
  return request({ url: '/admin/permission', method: 'post', data, processing: false })
}

export function updatePermission(id, data) {
  return request({ url: '/admin/permission/update', method: 'post', data: { ...data, id }, processing: false })
}

export function deletePermission(id) {
  return request({ url: '/admin/permission/delete', method: 'post', data: { id }, processing: false })
}

/* ---------------- 组织管理 ---------------- */

export function getDeptTree() {
  return request({ url: '/admin/dept/tree', method: 'get', silent: true })
}

export function createDept(data) {
  return request({ url: '/admin/dept', method: 'post', data, processing: false })
}

export function updateDept(id, data) {
  return request({ url: '/admin/dept/update', method: 'post', data: { ...data, id }, processing: false })
}

export function deleteDept(id) {
  return request({ url: '/admin/dept/delete', method: 'post', data: { id }, processing: false })
}

// 组织批量导入（multipart xlsx），返回 { total, success, fail, errors[{row, deptName, reason}] }
export function importDepts(formData) {
  return request({
    url: '/admin/dept/import',
    method: 'post',
    data: formData,
    headers: { 'Content-Type': 'multipart/form-data' },
    processing: false
  })
}

export function downloadDeptTemplate() {
  return request({ url: '/admin/dept/import/template', method: 'get', responseType: 'blob' })
}

/* ---------------- 系统配置 ---------------- */

export function getSystemConfig() {
  return request({ url: '/admin/config', method: 'get' })
}

// 批量保存：服务端按配置键白名单校验
export function saveSystemConfig(configs) {
  // 后端入参为扁平的 Map<String,String>（键白名单校验），不接受 { configs } 包裹
  return request({ url: '/admin/config', method: 'post', data: configs, processing: false })
}

// Logo 上传：multipart 字段 file，后端返回 { url }
export function uploadConfigLogo(file) {
  const formData = new FormData()
  formData.append('file', file)
  return request({
    url: '/admin/config/logo',
    method: 'post',
    data: formData,
    headers: { 'Content-Type': 'multipart/form-data' },
    processing: false
  })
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
