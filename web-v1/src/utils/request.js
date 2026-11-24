// @AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S7746/S6582：then 内 reject 改 throw、判空调用改可选链（语义不变）
//@AI-GEN:2026-11-17 [FIX] by [GLM] CHB - OCR：业务失败 reject 统一走 apiError 工厂（含 blob 兜底普通对象），形状一致不再逐处手写
//@AI-GEN:2026-11-17 [FIX] by [GLM] CHB - Sonar S6671：3 处业务失败 reject 改 Error 实例承载，code/data/isApiError 属性保留，下游判别逻辑不变
//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB - 清空全量告警 clear-all 放宽超时到 120s（服务端 2000 行/批循环逻辑删除，量大时超过默认 15s）
//@AI-GEN:2026-10-23 [MOD] by [GLM] CHB
//@AI-GEN:2026-11-16 [NEW] by [GLM] ZCH - 写请求（删除/保存/连接测试等用户动作）统一"处理中"全屏特效，防慢网/慢服务重复提交
import axios from 'axios';
import { ElMessage } from 'element-plus';
import { ErrorCode, isSuccess } from '@/utils/errorCode';
import {
  encryptRequestConfig,
  decryptResponseData,
  isSm4EncryptedResponse,
  RESPONSE_DECRYPT_ENABLED
} from '@/utils/sm4';
import { getToken, clearAuth, isTokenExpired } from '@/utils/authStorage';
import { beginProcessing, endProcessing, shouldShowProcessing, resolveProcessingText } from '@/utils/processing';

// 超时配置：按请求类型区分
const TIMEOUT_CONFIG = {
  DEFAULT: 15000, // 普通 API 请求: 15s，远程共享环境（192.168.1.29）下仓库服务偶发 GC 停顿，5s 会误报超时
  AUTH: 15000, // 登录/登出: 15s，登录内含 last_login_time 更新等写库操作，远程共享库高负载时单行 UPDATE 可达 10s+
  FILE_UPLOAD: 120000, // 文件上传: 120s
  PANEL_SAVE: 60000, // 大屏保存/更新: 60s，大看板含 html2canvas 快照（数百 KB body）服务端处理波动 1~5s+，默认 5s 会误报超时
  AI_GENERATE: 600000, // AI 生成类请求: 600s，需为数十个字段逐个生成元数据且服务端含重试
  LOG_EXPORT: 120000, // 日志导出: 120s，远程共享库大结果集查询+Excel 生成
  VIDEO_EXPORT: 120000, // 视频检测导出: 120s，告警导出含截图缩略图生成，大勾选集服务端耗时波动大
  CLEAR_ALL: 120000, // 清空全量告警: 120s，服务端按 2000 行/批循环逻辑删除（上限 50 万行），数据量大时远超默认 15s
  //@AI-GEN:2026-11-19 [NEW] by [GLM] CHB 数据同步控制档：CDC 启动/重启=停等旧作业终态（上限60s）+TRUNCATE 目标表+引擎提交，实测 18~20s+，15s 默认档会"前端报超时失败、服务端随后成功"（sync 页启停开关与作业页重启均中招）
  SYNC_CONTROL: 120000
};

// 根据 URL 判断请求类型，返回对应超时时间
function getTimeoutByUrl(url) {
  if (!url) return TIMEOUT_CONFIG.DEFAULT;

  //AI-GEN:2026-10-21 [FIX] by [GLM] ZR 大屏保存超时档
  // 大屏保存/更新：body 含 panelData + html2canvas 快照（数百 KB），服务端耗时波动大，放宽到 60s
  if (url.includes('/bi/panel/save') || url.includes('/bi/panel/update')) {
    return TIMEOUT_CONFIG.PANEL_SAVE;
  }

  //AI-GEN:2026-10-14 [NEW] by [GLM] ZR 登录超时档
  // 登录/登出/刷新令牌：跨服务写库链路对共享库负载敏感，放宽到 15s
  if (
    url.includes('/user/login') ||
    url.includes('/user/logout') ||
    url.includes('/user/refresh') ||
    url.includes('/auth/login') ||
    url.includes('/auth/logout') ||
    url.includes('/auth/refresh')
  ) {
    return TIMEOUT_CONFIG.AUTH;
  }

  // 文件上传类请求
  if (
    url.includes('/upload') ||
    url.includes('/batch/import') ||
    url.includes('/import-excel') ||
    url.includes('/multimodal/upload')
  ) {
    return TIMEOUT_CONFIG.FILE_UPLOAD;
  }

  //AI-GEN:2026-10-30 [NEW] by [GLM] ZR 日志导出档：远程共享库大结果集查询+Excel 生成，耗时波动大
  if (url.includes('/log/operation/export')) {
    return TIMEOUT_CONFIG.LOG_EXPORT;
  }

  // AI 生成配置类请求（字段多、逐字段生成慢，且服务端含最多 3 次重试）
  if (url.includes('/warehouse/ai/generate-config')) {
    return TIMEOUT_CONFIG.AI_GENERATE;
  }

  //AI-GEN:2026-11-10 [NEW] by [GLM] CHB 视频检测导出档：告警导出嵌截图缩略图，耗时随勾选量波动
  if (url.includes('/video-detection/') && url.includes('/export')) {
    return TIMEOUT_CONFIG.VIDEO_EXPORT;
  }

  //@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 清空全量告警档：服务端分批循环 UPDATE，数据量大时可达数十秒，默认 15s 会误报超时
  //（页面已配全屏"清空中"特效，超时会导致遮罩下的真实结果丢失，必须放宽）
  if (url.includes('/video-detection/alarms/clear-all')) {
    return TIMEOUT_CONFIG.CLEAR_ALL;
  }

  //@AI-GEN:2026-11-19 [NEW] by [GLM] CHB 数据同步控制档（sync 页启停开关/新建/编辑/重启全部CDC + 作业页停止/重启）：
  //start/restart/create/update 服务端同步执行停等终态+TRUNCATE+提交，实测 18~20s+（停等上限 60s），15s 默认档会假失败
  if (
    url.includes('/warehouse/sync/start') ||
    url.includes('/warehouse/sync/stop') ||
    url.includes('/warehouse/sync/restart') ||
    url.includes('/warehouse/sync/create') ||
    url.includes('/warehouse/sync/update') ||
    url.includes('/warehouse/seatunnel/jobs/stop') ||
    url.includes('/warehouse/seatunnel/jobs/restart')
  ) {
    return TIMEOUT_CONFIG.SYNC_CONTROL;
  }

  return TIMEOUT_CONFIG.DEFAULT;
}

// 创建axios实例
const request = axios.create({
  baseURL: '/api', // 通过vite代理转发到admin-gateway
  timeout: TIMEOUT_CONFIG.DEFAULT
});

// 请求拦截器
request.interceptors.request.use(
  config => {
    // Axios 会先合并实例默认值 5000ms，不能只判断 timeout 是否为空。
    // 只有调用方明确传入非默认值时才保留调用方配置，否则按 URL 使用对应超时。
    if (!config.timeout || config.timeout === TIMEOUT_CONFIG.DEFAULT) {
      config.timeout = getTimeoutByUrl(config.url);
    }

    // 认证信息统一走 authStorage（等保2.0 B3-24 收敛读写入口）
    const token = getToken();
    if (token) {
      config.headers.Authorization = `Bearer ${token}`;
    }

    // 网关要求所有写请求（POST/PUT/带体 DELETE/PATCH）携带 SM4 标识并对请求体解密，
    // 否则强制加密模式下返回 400。登录/登出等白名单请求明文；空请求体只需透传标识。
    encryptRequestConfig(config);

    // Token 过期检测：统一走 authStorage.isTokenExpired（与路由守卫同口径）
    if (token && isTokenExpired(token)) {
      // Token 已过期，清除并跳转登录
      clearAuth();
      // @AI-GEN:2026-11-24 [FIX] by [Codex] ADV-129 整页跳转会让登录页反复 401 闪屏，改为 SPA 内跳转
      if (window.location.pathname !== '/login') window.location.assign('/login');
      // isApiError：跳转前该 reject 若冒泡到 ErrorBoundary，不应闪现整页错误页
      const expiredError = new Error('Token 已过期，请重新登录');
      expiredError.isApiError = true;
      return Promise.reject(expiredError);
    }

    // 写请求统一"处理中"特效：放在本拦截器最后（前面任一 reject 都不能已开遮罩），
    // 关闭在响应拦截器两个入口兜底；自动轮询类在 processing.js SKIP 清单豁免
    if (shouldShowProcessing(config.method, config.url, config)) {
      config.__processing = true;
      beginProcessing(resolveProcessingText(config.url));
    }

    return config;
  },
  error => {
    return Promise.reject(error);
  }
);

/** SM4 解密后若明文是 JSON（对象/数组）则解析，否则原样返回字符串 */
function tryParseJson(text) {
  if (typeof text !== 'string') return text;
  const t = text.trim();
  if (!t.startsWith('{') && !t.startsWith('[')) return text;
  try {
    return JSON.parse(t);
  } catch {
    return text;
  }
}

// 【渗透测试-错误信息泄露整改】HTTP 状态/网络层错误 → 友好提示。
// 页面不得出现 "Request failed with status code 502"、网关默认错误报文（含内部 path/服务名）等原始信息；
// 后端异常已由 GlobalExceptionHandler / 网关 GatewayExceptionHandler 转换为友好 message，这里是网络层兜底。
const HTTP_ERROR_MESSAGES = {
  400: '请求参数有误',
  403: '没有操作权限',
  404: '请求的资源不存在',
  405: '请求方法不支持',
  408: '请求超时，请稍后重试',
  429: '请求过于频繁，请稍后重试',
  500: '系统繁忙，请稍后重试',
  502: '服务暂时不可用，请稍后重试',
  503: '服务暂时不可用，请稍后重试',
  504: '服务响应超时，请稍后重试'
};

function getFriendlyErrorMessage(error) {
  if (error?.code === 'ECONNABORTED' || error?.message?.includes('timeout')) {
    return '请求超时，请检查网络后重试';
  }
  if (!error?.response) {
    return '网络连接异常，请检查网络后重试';
  }
  return HTTP_ERROR_MESSAGES[error.response.status] || '网络异常，请稍后重试';
}

/**
 * 统一构造业务错误拒绝值：Error 实例 + code/data/isApiError 属性。
 * 全文件所有业务失败 reject 必须走本工厂，保证形状一致（下游按 e.code / e.isApiError / e.message 判别，
 * ErrorBoundary 依赖 isApiError 防止整页替换）；新增分支不要再手写对象或样板。
 */
const apiError = (code, message, data) => {
  const err = new Error(message || '请求失败');
  err.code = code;
  err.data = data;
  err.isApiError = true;
  return err;
};

// 响应拦截器
// 注意：后端所有请求都返回HTTP 200，通过响应体中的code字段判断业务状态
request.interceptors.response.use(
  response => {
    // "处理中"特效计数回收：必须在最前，后面任何分支 reject 都不能漏关遮罩
    if (response.config?.__processing) {
      endProcessing();
    }
    // 网关开启下行加密时（Nacos aidemo.security.sm4-response-encryption=true），
    // 响应头带 X-Encrypt-Type: SM4+BASE64，先解密再进业务判断；无该头的响应（SSE 之外的
    // 网关短路 401/400、旧网关）保持明文流程，构建期可用 VITE_SM4_RESPONSE_DECRYPT=false 关闭。
    const encrypted = RESPONSE_DECRYPT_ENABLED && isSm4EncryptedResponse(response.headers?.['x-encrypt-type']);
    if (encrypted && typeof response.data === 'string') {
      try {
        response.data = tryParseJson(decryptResponseData(response.data));
      } catch (e) {
        console.error('SM4响应解密失败:', e);
        ElMessage.error('响应数据解密失败');
        return Promise.reject(apiError(-1, '响应数据解密失败', null));
      }
    }

    const res = response.data;

    // Binary / blob responses (file exports) — return raw data directly
    if (res instanceof Blob) {
      // 二进制下载网关不加密；但下载接口报错时下游返回的是加密 JSON（text/plain），
      // 需解密后按统一 Result 处理，避免把密文当文件保存
      if (encrypted) {
        return res
          .text()
          .then(text => {
            const obj = tryParseJson(decryptResponseData(text));
            if (obj && !isSuccess(obj.code)) {
              ElMessage.error(obj.message || '请求失败');
              // isApiError：业务失败已 toast，ErrorBoundary 不再整页替换
              throw apiError(obj.code, obj.message, obj.data);
            }
            return res;
          })
          .catch(e => {
            if (e?.code) throw e;
            console.error('SM4响应解密失败(blob):', e);
            ElMessage.error('响应数据解密失败');
            throw apiError(-1, '响应数据解密失败', null);
          });
      }
      return res;
    }

    // 部分只读目录接口直接返回数组而非统一 Result 包装。
    // 这类响应没有 code，不能被统一响应拦截器误判为失败；原样交给调用方处理。
    if (Array.isArray(res)) {
      return res;
    }

    // 通过业务状态码判断是否成功（不是HTTP状态码）
    if (!isSuccess(res.code)) {
      // silent：页面骨架级公共接口（消息轮询/下拉/看板解析）失败时不打扰用户，
      // 否则 403「权限不足」会在任意页面弹出，掩盖用户真实操作结果
      if (!response.config?.silent) {
        ElMessage.error(res.message || '请求失败');
      }

      // 仅身份失效时跳转登录；403 是权限拒绝，不应清除有效登录态。
      if (
        res.code === ErrorCode.UNAUTHORIZED ||
        res.code === ErrorCode.TOKEN_EXPIRED ||
        res.code === ErrorCode.TOKEN_INVALID
      ) {
        clearAuth();
        if (window.location.pathname !== '/login') window.location.assign('/login');
      }

      // 返回错误对象，包含完整的响应数据
      //AI-GEN:2026-11-11 [FIX] by [GLM] ZR 业务失败标记 isApiError：此前该普通对象无此标记，
      // 无 catch 时被 ErrorBoundary 误判为组件错误，把整页替换成"页面出错了"（如角色描述超500字符）
      return Promise.reject(apiError(res.code, res.message, res.data));
    }

    return res;
  },
  error => {
    // "处理中"特效计数回收（超时/断网/HTTP 错误同样要关遮罩）
    if (error?.config?.__processing) {
      endProcessing();
    }
    // 统一转换为友好提示并覆写 error.message：页面 catch 中的 e.message 展示的也是友好文案，
    // 不再泄露 axios 原始英文报错或网关内部错误细节（超时/断网/各 HTTP 状态均已在 getFriendlyErrorMessage 归类）
    // 优先使用后端/网关返回的 message（GlobalExceptionHandler 已做脱敏），
    // 避免把「系统繁忙」「无可用实例」等真实原因统一替换成同一句话，导致排查无据可依
    const backendMessage = error?.response?.data?.message;
    const friendly =
      typeof backendMessage === 'string' && backendMessage.trim()
        ? backendMessage.trim()
        : getFriendlyErrorMessage(error);
    error.message = friendly;
    // 标记为「接口层错误」：已由本拦截器统一提示，不应再触发整页错误页
    error.isApiError = true;

    // HTTP 403 表示当前登录用户无权访问，保留登录态。
    if (error.response?.status === 403) {
      if (!error.config?.silent) {
        ElMessage.error(friendly);
      }
      return Promise.reject(error);
    }

    // HTTP 401: 未授权，跳转登录
    if (error.response?.status === 401) {
      clearAuth();
      if (window.location.pathname !== '/login') window.location.assign('/login');
      return Promise.reject(error);
    }

    if (!error.config?.silent) {
      ElMessage.error(friendly);
    }
    return Promise.reject(error);
  }
);

// 导出超时配置常量，供外部使用
export { TIMEOUT_CONFIG };

export default request;
