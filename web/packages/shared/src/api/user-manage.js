import request from '../utils/request';

export function getUserPage(params) {
  return request({ url: '/admin/user/page', method: 'post', data: params, processing: false });
}

// PRG-08 用户列表「编辑」按钮自带行级转圈（拉详情回填后开弹窗），豁免全局遮罩
export function getUserVO(id) {
  return request({ url: '/admin/user/vo', method: 'post', data: { id }, processing: false });
}

// PRG-08 新增/编辑弹窗「确定」按钮自带 submitLoading 转圈，豁免全局遮罩
export function createUser(data) {
  return request({ url: '/admin/user', method: 'post', data, processing: false });
}

// PRG-08 新增/编辑弹窗「确定」按钮自带 submitLoading 转圈，豁免全局遮罩
export function updateUser(id, data) {
  return request({ url: '/admin/user/update', method: 'post', data: { ...data, id }, processing: false });
}

// PRG-08 行内「删除」按钮自带行级转圈（确认弹窗关闭后转圈），豁免全局遮罩
export function deleteUser(id) {
  return request({ url: '/admin/user/delete', method: 'post', data: { id }, processing: false });
}

// PRG-08 修改密码弹窗「确定」/首登改密页「确认修改」按钮均自带 :loading 转圈，豁免全局遮罩
export function changePassword(id, data) {
  return request({ url: '/admin/user/password', method: 'post', data: { ...data, id }, processing: false });
}

// PRG-08 重置密码弹窗「确定」按钮自带 resetPwdLoading 转圈，豁免全局遮罩
export function resetPassword(id, data) {
  return request({ url: '/admin/user/reset-password', method: 'post', data: { ...data, id }, processing: false });
}

// PRG-08 行内「启用/禁用」按钮自带行级转圈（确认弹窗关闭后转圈），豁免全局遮罩
export function updateStatus(id, data) {
  return request({ url: '/admin/user/status', method: 'post', data: { ...data, id }, processing: false });
}

// ========== 个人信息（本人自助，后端按网关注入的 X-User-Id 定位本人） ==========

/** 查询本人最新资料（个人信息弹窗打开时刷新展示） */
export function getMyProfile() {
  return request({ url: '/admin/user/profile/current', method: 'post', data: {} });
}

/** 修改个人信息前的身份校验：校验登录密码，通过后签发 5 分钟编辑凭据 */
export function verifyProfilePassword(password) {
  return request({ url: '/admin/user/profile/verify-password', method: 'post', data: { password } });
}

/** 保存本人资料：姓名 / 性别 / 手机号 / 邮箱（需先通过密码校验） */
export function updateMyProfile(data) {
  return request({ url: '/admin/user/profile', method: 'post', data });
}

// ========== 用户批量导入 ==========

// PRG-08 导入弹窗「开始导入」按钮自带 importing 转圈，豁免全局遮罩
// 批量导入用户（multipart 上传 xlsx）
export function importUsers(formData) {
  return request({
    url: '/admin/user/import',
    method: 'post',
    data: formData,
    processing: false,
    headers: { 'Content-Type': 'multipart/form-data' }
  });
}

// 下载导入模板（blob）
export function downloadImportTemplate() {
  return request({
    url: '/admin/user/import/template',
    method: 'get',
    responseType: 'blob'
  });
}

// ========== 用户导出 ==========

/**
 * 导出用户 xlsx（blob）。
 * @param {Object} data { ids?, username?, status?, departmentId? }
 *   ids 非空=只导出勾选用户；ids 为空=按筛选条件导出全部匹配用户（不分页）
 */
export function exportUsers(data) {
  return request({
    url: '/admin/user/export',
    method: 'post',
    data,
    responseType: 'blob',
    timeout: 120000
  });
}
