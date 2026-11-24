/**
 * 业务状态码常量
 */
export const ErrorCode = {
  // 成功
  SUCCESS: 200,

  // 客户端错误 (4xx)
  BAD_REQUEST: 400, // 请求参数错误
  UNAUTHORIZED: 401, // 未授权
  FORBIDDEN: 403, // 禁止访问
  NOT_FOUND: 404, // 资源不存在
  METHOD_NOT_ALLOWED: 405, // 方法不允许

  // 服务器错误 (5xx)
  INTERNAL_ERROR: 500, // 内部错误
  SERVICE_UNAVAILABLE: 503, // 服务不可用

  // 业务错误 (可扩展)
  USER_NOT_FOUND: 1001, // 用户不存在
  USER_PASSWORD_ERROR: 1002, // 密码错误
  USER_DISABLED: 1003, // 账号已禁用
  TOKEN_INVALID: 1004, // Token无效
  TOKEN_EXPIRED: 1005 // Token过期
};

/**
 * 状态码描述映射
 */
export const ErrorMessages = {
  [ErrorCode.SUCCESS]: '操作成功',
  [ErrorCode.BAD_REQUEST]: '请求参数错误',
  [ErrorCode.UNAUTHORIZED]: '未授权，请登录',
  [ErrorCode.FORBIDDEN]: '禁止访问',
  [ErrorCode.NOT_FOUND]: '资源不存在',
  [ErrorCode.INTERNAL_ERROR]: '系统异常',
  [ErrorCode.USER_NOT_FOUND]: '用户不存在',
  [ErrorCode.USER_PASSWORD_ERROR]: '密码错误',
  [ErrorCode.USER_DISABLED]: '账号已被禁用',
  [ErrorCode.TOKEN_INVALID]: 'Token无效',
  [ErrorCode.TOKEN_EXPIRED]: 'Token已过期'
};

/**
 * 判断是否成功
 */
export function isSuccess(code) {
  return code === ErrorCode.SUCCESS;
}

/**
 * 获取错误消息
 */
export function getErrorMessage(code, customMessage) {
  return customMessage || ErrorMessages[code] || '未知错误';
}
