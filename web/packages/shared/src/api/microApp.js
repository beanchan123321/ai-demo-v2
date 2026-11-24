import request from '../utils/request';

export function getMicroAppPage(params) {
  return request({ url: '/admin/micro-app/page', method: 'post', data: params });
}

export function saveMicroApp(data) {
  return request({ url: '/admin/micro-app/save', method: 'post', data });
}

export function updateMicroApp(id, data) {
  return request({ url: '/admin/micro-app/update', method: 'post', data: { ...data, id } });
}

export function deleteMicroApp(id) {
  return request({ url: '/admin/micro-app/delete', method: 'post', data: { id } });
}

export function updateMicroAppStatus(id, status) {
  return request({ url: '/admin/micro-app/status', method: 'post', data: { id, status } });
}
