// @AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar 整改：S7751 concat 改 flat
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB 新增 ensurePermission：handler 级统一权限守卫（无码拒绝并提示，弹窗/变更操作不允许打开）
/**
 * 权限检查工具
 * 用于前端按钮级别的权限判断
 */
import { getUserInfo } from '@/utils/authStorage';
import { ElMessage } from 'element-plus';

/**
 * 检查当前用户是否拥有指定权限编码
 * @param {string} permCode - 权限编码，如 'user:add'
 * @returns {boolean}
 */
export function hasPermission(permCode) {
  if (!permCode) return true;
  try {
    const userInfo = getUserInfo();
    const permCodes = userInfo.permCodes || [];
    return permCodes.includes(permCode);
  } catch {
    return false;
  }
}

//@AI-GEN:2026-10-25 [NEW] by [GLM] CHB
/**
 * 检查当前用户是否拥有指定前缀的任意权限编码（如 'monitor:'）。
 * 无该前缀权限的角色调用对应接口必然 403，应在前端直接跳过请求。
 * @param {string} prefix - 权限编码前缀
 * @returns {boolean}
 */
export function hasAnyPermissionPrefix(prefix) {
  if (!prefix) return false;
  try {
    const userInfo = getUserInfo();
    const permCodes = userInfo.permCodes || [];
    return permCodes.some(c => String(c).startsWith(prefix));
  } catch {
    return false;
  }
}

//@AI-GEN:2026-10-25 [NEW] by [GLM] CHB
/**
 * 按网关鉴权规则（apiPath 精确或 apiPath+"/" 前缀匹配）判断当前用户是否有权访问指定 API。
 * 用于发起请求前裁掉必然 403 的调用，避免"没有操作权限"弹窗骚扰无权限角色。
 * 匹配逻辑与后端 AuthService.checkPermission 保持一致：
 * 1. apiPaths 精确/前缀匹配（仅覆盖纯路径式 apiPath，METHOD:/Ant 通配格式按不匹配处理，保守跳过）
 * 2. 菜单路径兜底：/api/<首段>/... 取首段（如 bi），menuPath 含 "/<首段>" 或以其结尾即放行
 * @param {string} path - 完整 API 路径，如 '/api/admin/user/guide/status'
 * @returns {boolean}
 */
// @AI-GEN:2026-11-15 [FIX] by [GLM] CHB apiPaths 空白项过滤：空串前缀匹配会放行全部 / 开头路径（越权放行缺陷）
export function hasApiAccess(path) {
  if (!path) return false;
  try {
    const userInfo = getUserInfo();
    const apiPaths = userInfo.apiPaths || [];
    if (
      apiPaths.some(p => {
        // 空白项直接跳过：'' 的 startsWith('/') 对任何路径都成立，等于全量放行
        const apiPath = String(p ?? '').trim();
        if (!apiPath) return false;
        return path === apiPath || path.startsWith(apiPath + '/');
      })
    ) {
      return true;
    }
    if (path.startsWith('/api/')) {
      const segment = path.slice(5).split('/')[0];
      if (segment) {
        const menuPaths = userInfo.menuPaths || [];
        return menuPaths.some(m => m.includes('/' + segment) || m.endsWith(segment));
      }
    }
    return false;
  } catch {
    return false;
  }
}

//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB
/**
 * handler 级权限守卫：无权限时提示并让调用方直接 return，弹窗/变更动作不得继续。
 * 用法：if (!ensurePermission('vqa:template:edit')) return —— 必须放在 handler 第一行，
 * 先于任何详情查询等网络调用。措辞与 request.js 403 文案保持一致。
 * @param {string|string[]} permCode - 权限编码；传数组时任一命中即放行（对应按钮 v-if 的 || 组合）
 * @returns {boolean} true=有权限可继续
 */
export function ensurePermission(permCode) {
  const codes = permCode == null ? [] : [permCode].flat();
  if (codes.length && codes.some(code => hasPermission(code))) return true;
  ElMessage.warning('没有操作权限');
  return false;
}
