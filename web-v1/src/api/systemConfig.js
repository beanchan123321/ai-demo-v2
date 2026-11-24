// @AI-GEN:2026-11-12 [NEW] by [GLM] ZR（系统配置：公开读取免鉴权走网关白名单，管理端读写常规鉴权）
//@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 存量清偿：按钮触发动作自带转圈+豁免全局遮罩
import request from '@/utils/request';

/** 免鉴权公开配置（登录前可调：系统名称/版本/版权 + 后端构建信息）。
 *  网关 AuthFilter 白名单放行；响应仍受 SM4 下行加密覆盖，故必须走 axios 实例（拦截器解密），
 *  不得用裸 fetch（拿到的会是密文）。 */
export function getPublicConfig() {
  return request({ url: '/admin/config/public', method: 'get' });
}

/** 管理端全量配置（含构建信息） */
export function getSystemConfig() {
  return request({ url: '/admin/config', method: 'get' });
}

/** 批量保存（服务端按键白名单校验 + sys-config:edit 按钮权限） */
// PRG-08 「保存」按钮自带 saving 转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function saveSystemConfig(values) {
  return request({ url: '/admin/config', method: 'post', data: values, processing: false });
}
