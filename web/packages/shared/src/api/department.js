import request from '../utils/request';

/**
 * 获取组织树形结构
 */
export function getDeptTree() {
  return request({ url: '/admin/dept/tree', silent: true, method: 'get' });
}

// PRG-08 新增/编辑组织弹窗「确定」按钮自带 submitLoading 转圈，豁免全局遮罩
export function createDept(data) {
  return request({ url: '/admin/dept', method: 'post', data, processing: false });
}

// PRG-08 新增/编辑组织弹窗「确定」按钮自带 submitLoading 转圈，豁免全局遮罩
export function updateDept(id, data) {
  return request({ url: '/admin/dept/update', method: 'post', data: { ...data, id }, processing: false });
}

// PRG-08 树节点「删除」图标自带行级转圈（确认弹窗关闭后转圈），豁免全局遮罩
export function deleteDept(id) {
  return request({ url: '/admin/dept/delete', method: 'post', data: { id }, processing: false });
}

// ========== 单位批量导入 ==========

// PRG-08 导入弹窗「开始导入」按钮自带 importing 转圈，豁免全局遮罩
// 批量导入单位（multipart 上传 xlsx），支持「上级单位名称」引用同文件中的其他单位
export function importDepts(formData) {
  return request({
    url: '/admin/dept/import',
    method: 'post',
    data: formData,
    processing: false,
    headers: { 'Content-Type': 'multipart/form-data' }
  });
}

// 下载单位导入模板（blob）
export function downloadDeptImportTemplate() {
  return request({
    url: '/admin/dept/import/template',
    method: 'get',
    responseType: 'blob'
  });
}
