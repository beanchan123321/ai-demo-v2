import request from '../utils/request';

export function getRoleGroupPage(params) {
  return request({ url: '/admin/role-group/page', method: 'post', data: params });
}

export function getRoleGroupList() {
  return request({ url: '/admin/role-group/list', silent: true, method: 'get' });
}

// PRG-08 豁免：详情弹窗即时打开并带 v-loading（RoleGroupList detailLoading）；编辑弹窗打开后 roleIds 异步回显即反馈
export function getRoleGroupDetail(id) {
  return request({ url: '/admin/role-group/detail', method: 'post', data: { id }, processing: false });
}

// PRG-08 新建/编辑弹窗「确定」按钮自带 formSubmitting 转圈，豁免全局遮罩
export function createRoleGroup(data) {
  return request({ url: '/admin/role-group', method: 'post', data, processing: false });
}

// PRG-08 新建/编辑弹窗「确定」按钮自带 formSubmitting 转圈，豁免全局遮罩
export function updateRoleGroup(id, data) {
  return request({ url: '/admin/role-group/update', method: 'post', data: { ...data, id }, processing: false });
}

// PRG-08 行内「删除」按钮自带行级转圈（确认弹窗关闭后转圈），豁免全局遮罩
export function deleteRoleGroup(id) {
  return request({ url: '/admin/role-group/delete', method: 'post', data: { id }, processing: false });
}

// PRG-08 工具栏「删除（N）」批量按钮自带 batchDeleting 转圈（确认弹窗关闭后转圈），豁免全局遮罩
export function batchDeleteRoleGroups(ids) {
  return request({ url: '/admin/role-group/batch-delete', method: 'post', data: { ids }, processing: false });
}
