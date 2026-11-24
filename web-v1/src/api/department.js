//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID - dept/detail 翻转对接：GET id → POST body IdSo，函数签名不变、调用点零改动（tree/list 无 ID 类参数保持 GET 豁免）
//@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 存量清偿：按钮触发动作自带转圈+豁免全局遮罩
import request from '@/utils/request';

/**
 * 获取组织树形结构
 */
export function getDeptTree() {
  return request({ url: '/admin/dept/tree', silent: true, method: 'get' });
}

// PRG-08 新增/编辑组织弹窗「确定」按钮自带 submitLoading 转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function createDept(data) {
  return request({ url: '/admin/dept', method: 'post', data, processing: false });
}

// PRG-08 新增/编辑组织弹窗「确定」按钮自带 submitLoading 转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function updateDept(id, data) {
  return request({ url: '/admin/dept/update', method: 'post', data: { ...data, id }, processing: false });
}

// PRG-08 树节点「删除」图标自带行级转圈（确认弹窗关闭后转圈），豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function deleteDept(id) {
  return request({ url: '/admin/dept/delete', method: 'post', data: { id }, processing: false });
}

// ========== 单位批量导入 ==========

// PRG-08 导入弹窗「开始导入」按钮自带 importing 转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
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
