//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID - 读端点翻转对接：page/detail 改 POST + data 传体，函数签名不变、调用点零改动
//@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 存量清偿：按钮触发动作自带转圈+豁免全局遮罩
import request from '@/utils/request';

//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET 查询对象 → POST body 原样 JSON，字段名不变）
export function getRoleGroupPage(params) {
  return request({ url: '/admin/role-group/page', method: 'post', data: params });
}

export function getRoleGroupList() {
  return request({ url: '/admin/role-group/list', silent: true, method: 'get' });
}

// PRG-08 豁免：详情弹窗即时打开并带 v-loading（RoleGroupList detailLoading）；编辑弹窗打开后 roleIds 异步回显即反馈 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET id → POST body IdSo）
export function getRoleGroupDetail(id) {
  return request({ url: '/admin/role-group/detail', method: 'post', data: { id }, processing: false });
}

// PRG-08 新建/编辑弹窗「确定」按钮自带 formSubmitting 转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function createRoleGroup(data) {
  return request({ url: '/admin/role-group', method: 'post', data, processing: false });
}

// PRG-08 新建/编辑弹窗「确定」按钮自带 formSubmitting 转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function updateRoleGroup(id, data) {
  return request({ url: '/admin/role-group/update', method: 'post', data: { ...data, id }, processing: false });
}

// PRG-08 行内「删除」按钮自带行级转圈（确认弹窗关闭后转圈），豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function deleteRoleGroup(id) {
  return request({ url: '/admin/role-group/delete', method: 'post', data: { id }, processing: false });
}

// PRG-08 工具栏「删除（N）」批量按钮自带 batchDeleting 转圈（确认弹窗关闭后转圈），豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function batchDeleteRoleGroups(ids) {
  return request({ url: '/admin/role-group/batch-delete', method: 'post', data: { ids }, processing: false });
}
