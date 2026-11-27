//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID - 详情端点翻转对接：路径变量拼接消除，GET /operation/{id}、/exception/{id} → POST /operation/detail、/exception/detail + body {id}（IdSo）；
//  函数签名不变、调用点零改动；access/detail 后端预留端点前端无封装，跳过
import request from '@/utils/request';

export function getOperationLogPage(params) {
  return request({ url: '/log/operation/page', method: 'get', params });
}

//@AI-GEN:2026-11-07 [NEW] by [GLM] CHB 列表页已去 TEXT 大字段，详情弹窗按 id 取全列
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET /operation/{id} 路径拼接 → POST /operation/detail body {id}）
export function getOperationLogDetail(id) {
  return request({ url: '/log/operation/detail', method: 'post', data: { id } });
}

export function getExceptionLogPage(params) {
  return request({ url: '/log/exception/page', method: 'get', params });
}

//@AI-GEN:2026-11-07 [NEW] by [GLM] CHB 详情按 id 取全列
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET /exception/{id} 路径拼接 → POST /exception/detail body {id}）
export function getExceptionLogDetail(id) {
  return request({ url: '/log/exception/detail', method: 'post', data: { id } });
}

export function getAccessAuditLogPage(params) {
  return request({ url: '/log/access/page', method: 'get', params });
}

// 导出操作日志 Excel（blob）
export function exportOperationLogs(params) {
  return request({ url: '/log/operation/export', method: 'get', params, responseType: 'blob' });
}
