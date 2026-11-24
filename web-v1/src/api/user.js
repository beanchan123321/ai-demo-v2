//@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 存量清偿：按钮触发动作自带转圈+豁免全局遮罩
import request from '@/utils/request';

// @AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 登录/双因素验证豁免全局遮罩（processing:false）：
// 登录页触发按钮已自带 :loading 转圈（Login.vue 另有 loading.value 防重提交守卫），全屏遮罩属双层反馈
export function login(data) {
  return request({
    url: '/admin/user/login',
    method: 'post',
    data: data,
    processing: false,
    headers: { 'Content-Type': 'application/json' }
  });
}

// 【等保2.0】登录图形验证码（匿名获取）
//AI-GEN:2026-10-24 [NEW] by [GLM] CHB
export function getCaptcha() {
  return request({ url: '/admin/user/captcha', method: 'get' });
}

// 【等保2.0 三级】双因素登录第二步：preAuthToken + 验证器动态码
//AI-GEN:2026-10-24 [NEW] by [GLM] CHB
//AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 同 login 豁免全局遮罩（验证按钮自带转圈）
export function loginTotp(data) {
  return request({
    url: '/admin/user/login/totp',
    method: 'post',
    data: data,
    processing: false,
    headers: { 'Content-Type': 'application/json' }
  });
}

// 【等保2.0 三级】双因素自助管理（状态/绑定/启用/停用）
//AI-GEN:2026-10-24 [NEW] by [GLM] CHB
//AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 TOTP 管理三个动作豁免全局遮罩：TotpDialog 触发按钮已自带 :loading 转圈，全屏遮罩属双层反馈
export function totpStatus() {
  return request({ url: '/admin/user/totp/status', silent: true, method: 'get' });
}
// PRG-08 「开始绑定」按钮自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function totpBind() {
  return request({ url: '/admin/user/totp/bind', silent: true, method: 'post', processing: false });
}
// PRG-08 「验证并启用」按钮自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function totpEnable(code) {
  return request({ url: '/admin/user/totp/enable', silent: true, method: 'post', data: { code }, processing: false });
}
// PRG-08 「停用双因素」按钮自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function totpDisable(code) {
  return request({ url: '/admin/user/totp/disable', silent: true, method: 'post', data: { code }, processing: false });
}

//@AI-GEN:2026-10-16 [NEW] by [GLM] ZR（新人引导：状态查询与完成标记）
export function getGuideStatus() {
  return request({ url: '/admin/user/guide/status', silent: true, method: 'get' });
}

// PRG-08 新人引导「进入系统」按钮自带 finishing 转圈且引导浮层立即关闭即反馈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function completeGuide() {
  return request({
    url: '/admin/user/guide/complete',
    method: 'post',
    processing: false,
    headers: { 'Content-Type': 'application/json' }
  });
}

/**
 * 【等保2.0】退出登录 - 将Token加入黑名单使其立即失效
 */
// PRG-08 登出特例豁免：调用后无论成败均清本地态并跳转登录页（跳转即反馈），且入口为下拉菜单项不便加转圈 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function logout() {
  return request({
    url: '/admin/user/logout',
    method: 'post',
    processing: false,
    headers: { 'Content-Type': 'application/json' }
  });
}

// 外观皮肤偏好（服务端持久化，跨设备同步；self-scoped 无 ID 参数）
// @AI-GEN:2026-11-15 [NEW] by [GLM] CHB（用户要求：外观偏好入库 sys_user_skin_preference）
export function fetchSkinPreference() {
  return request({ url: '/admin/user/skin', method: 'get' });
}

// PRG-08 皮肤偏好保存特例豁免：外观弹窗选皮肤即时生效（触发点自身反馈），本接口仅为后台静默持久化（失败不提示），全屏遮罩会打断切肤体验 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function saveSkinPreference(skinId) {
  return request({
    url: '/admin/user/skin',
    method: 'post',
    data: { skinId },
    processing: false,
    headers: { 'Content-Type': 'application/json' }
  });
}
