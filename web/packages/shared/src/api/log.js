//  函数签名不变、调用点零改动；access/detail 后端预留端点前端无封装，跳过
import request from '../utils/request';

export function getOperationLogPage(params) {
  return request({ url: '/log/operation/page', method: 'get', params });
}

export function getOperationLogDetail(id) {
  return request({ url: '/log/operation/detail', method: 'post', data: { id } });
}

export function getExceptionLogPage(params) {
  return request({ url: '/log/exception/page', method: 'get', params });
}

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

