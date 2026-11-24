//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID - 读端点翻转对接：page/menu/detail 改 POST + data 传体，函数签名不变、调用点零改动
//@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 存量清偿：按钮触发动作自带转圈+豁免全局遮罩
import request from '@/utils/request';

// PRG-08 权限列表查询豁免：PermissionList 表格自带 v-loading；RoleList 两处调用均在弹窗 loading/按钮转圈覆盖内 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET 查询对象 → POST body 原样 JSON，字段名不变）
export function getPermissionPage(params) {
  return request({ url: '/admin/permission/page', method: 'post', data: params, processing: false });
}

//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET menuId → POST body）
export function getPermissionsByMenu(menuId) {
  return request({ url: '/admin/permission/menu', method: 'post', data: { menuId } });
}

// PRG-08 新增/编辑权限弹窗「确定」按钮自带 submitLoading 转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function createPermission(data) {
  return request({ url: '/admin/permission', method: 'post', data, processing: false });
}

// PRG-08 新增/编辑权限弹窗「确定」按钮自带 submitLoading 转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function updatePermission(id, data) {
  return request({ url: '/admin/permission/update', method: 'post', data: { ...data, id }, processing: false });
}

// PRG-08 行内「删除」按钮自带行级转圈（确认弹窗关闭后转圈），豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function deletePermission(id) {
  return request({ url: '/admin/permission/delete', method: 'post', data: { id }, processing: false });
}
