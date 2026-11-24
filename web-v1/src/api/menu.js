//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID - 读端点翻转对接：menu/detail 与 permission/menu 改 POST + data 传体，函数签名不变、调用点零改动
//@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 存量清偿：按钮触发动作自带转圈+豁免全局遮罩
import request from '@/utils/request';

export function getCurrentMenu() {
  return request({ url: '/admin/menu/current', silent: true, method: 'get' });
}

export function getMenuTree() {
  return request({ url: '/admin/menu/tree', method: 'get' });
}

// PRG-08 菜单新增/编辑弹窗「确定」按钮自带 submitLoading 转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function createMenu(data) {
  return request({ url: '/admin/menu', method: 'post', data, processing: false });
}

// PRG-08 菜单新增/编辑弹窗「确定」按钮自带 submitLoading 转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function updateMenu(id, data) {
  return request({ url: '/admin/menu/update', method: 'post', data: { ...data, id }, processing: false });
}

// PRG-08 行内「删除」按钮自带行级转圈（确认弹窗关闭后转圈），豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function deleteMenu(id) {
  return request({ url: '/admin/menu/delete', method: 'post', data: { id }, processing: false });
}

// ====== 按钮（权限）管理 ======

//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET menuId → POST body）
export function getPermissionsByMenu(menuId) {
  return request({ url: '/admin/permission/menu', method: 'post', data: { menuId } });
}

// PRG-08 按钮权限子弹窗「确定」按钮自带 buttonSubmitLoading 转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function createPermission(data) {
  return request({ url: '/admin/permission', method: 'post', data, processing: false });
}

// PRG-08 按钮权限子弹窗「确定」按钮自带 buttonSubmitLoading 转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function updatePermission(id, data) {
  return request({ url: '/admin/permission/update', method: 'post', data: { ...data, id }, processing: false });
}

// PRG-08 按钮列表行内「删除」自带行级转圈（确认弹窗关闭后转圈），豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function deletePermission(id) {
  return request({ url: '/admin/permission/delete', method: 'post', data: { id }, processing: false });
}
