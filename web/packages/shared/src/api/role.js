//  因既有 POST（分配语义）占用同路径，改子路径 /menus/query、/permissions/query、/users/query（body {id}）；函数签名不变、调用点零改动
import request from '../utils/request';

export function getRolePage(params) {
  return request({ url: '/admin/role/page', method: 'post', data: params, processing: false });
}

export function getRoleList() {
  return request({ url: '/admin/role/list', silent: true, method: 'get' });
}

// PRG-08 角色列表「详情」按钮自带行级转圈（弹窗即时打开、内容回填期间按钮转圈），豁免全局遮罩
export function getRoleDetail(id) {
  return request({ url: '/admin/role/detail', method: 'post', data: { id }, processing: false });
}

// PRG-08 新增/编辑弹窗「确定」按钮自带 formSubmitting 转圈，豁免全局遮罩
export function createRole(data) {
  return request({ url: '/admin/role', method: 'post', data, processing: false });
}

// PRG-08 新增/编辑弹窗「确定」按钮自带 formSubmitting 转圈，豁免全局遮罩
export function updateRole(id, data) {
  return request({ url: '/admin/role/update', method: 'post', data: { ...data, id }, processing: false });
}

// PRG-08 行内「删除」按钮自带行级转圈（确认弹窗关闭后转圈），豁免全局遮罩
export function deleteRole(id) {
  return request({ url: '/admin/role/delete', method: 'post', data: { id }, processing: false });
}

export function getRoleMenus(id) {
  return request({ url: '/admin/role/menus/query', method: 'post', data: { id }, processing: false });
}

// PRG-08 分配菜单弹窗「确定」按钮自带 menuSubmitting 转圈（含菜单-权限联动全程），豁免全局遮罩
export function assignRoleMenus(id, data) {
  return request({
    url: '/admin/role/menus',
    method: 'post',
    data: { roleId: id, menuIds: data?.menuIds },
    processing: false
  });
}

export function getRolePermissions(id) {
  return request({ url: '/admin/role/permissions/query', method: 'post', data: { id }, processing: false });
}

// PRG-08 分配权限弹窗「确定」按钮自带 permSubmitting 转圈；菜单保存联动路径也在 menuSubmitting 按钮反馈覆盖内，豁免全局遮罩
export function assignRolePermissions(id, data) {
  return request({
    url: '/admin/role/permissions',
    method: 'post',
    data: { roleId: id, permissionIds: data?.permissionIds },
    processing: false
  });
}

export function getRoleUsers(id) {
  return request({ url: '/admin/role/users/query', method: 'post', data: { id } });
}

// PRG-08 分配用户弹窗「确定」按钮自带 userSubmitting 转圈，豁免全局遮罩
export function assignRoleUsers(id, data) {
  return request({
    url: '/admin/role/users',
    method: 'post',
    data: { roleId: id, userIds: data?.userIds },
    processing: false
  });
}
