//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID - 读端点翻转对接：user/page/detail/vo 改 POST + data 传体（SM4 上行自动覆盖），函数签名不变、调用点零改动
//@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 存量清偿：按钮触发动作自带转圈+豁免全局遮罩
import request from '@/utils/request';

//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET 查询对象 → POST body 原样 JSON，字段名不变）
//@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 豁免 processing:false（用户列表/选择器/发布范围表格与下拉自带 loading + ShareDialog membersLoading；MetricAlarmConfig 的 loadUsers 为后台姓名映射预热、消费 prop 已死代码，无遮罩是正确行为）
export function getUserPage(params) {
  return request({ url: '/admin/user/page', method: 'post', data: params, processing: false });
}

// PRG-08 用户列表「编辑」按钮自带行级转圈（拉详情回填后开弹窗），豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET id → POST body IdSo）
export function getUserVO(id) {
  return request({ url: '/admin/user/vo', method: 'post', data: { id }, processing: false });
}

// PRG-08 新增/编辑弹窗「确定」按钮自带 submitLoading 转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function createUser(data) {
  return request({ url: '/admin/user', method: 'post', data, processing: false });
}

// PRG-08 新增/编辑弹窗「确定」按钮自带 submitLoading 转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function updateUser(id, data) {
  return request({ url: '/admin/user/update', method: 'post', data: { ...data, id }, processing: false });
}

// PRG-08 行内「删除」按钮自带行级转圈（确认弹窗关闭后转圈），豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function deleteUser(id) {
  return request({ url: '/admin/user/delete', method: 'post', data: { id }, processing: false });
}

// PRG-08 修改密码弹窗「确定」/首登改密页「确认修改」按钮均自带 :loading 转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function changePassword(id, data) {
  return request({ url: '/admin/user/password', method: 'post', data: { ...data, id }, processing: false });
}

// PRG-08 重置密码弹窗「确定」按钮自带 resetPwdLoading 转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function resetPassword(id, data) {
  return request({ url: '/admin/user/reset-password', method: 'post', data: { ...data, id }, processing: false });
}

// PRG-08 行内「启用/禁用」按钮自带行级转圈（确认弹窗关闭后转圈），豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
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

// PRG-08 导入弹窗「开始导入」按钮自带 importing 转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
// 批量导入用户（multipart 上传 xlsx）
//@AI-GEN:2026-10-13 [NEW] by [GLM] ZR 用户批量导入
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
//@AI-GEN:2026-10-13 [NEW] by [GLM] ZR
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
