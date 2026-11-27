import request from '../../utils/request'

/**
 * 查询动态模型配置列表
 * @param {{ modelType?: string, keyword?: string }} [params]
 */
export function listAiModels(params) {
  return request.get('/ai-gateway/models', { params })
}

/**
 * 新增模型配置
 * @param {object} data
 */
export function createAiModel(data) {
  return request.post('/ai-gateway/models', data)
}

/**
 * 更新模型配置（兼容网关白名单 POST 别名）
 * @param {string|number} id
 * @param {object} data
 */
export function updateAiModel(id, data) {
  return request.post(`/ai-gateway/models/${id}/update`, data)
}

/**
 * 启停模型配置
 * @param {string|number} id
 * @param {number} isEnabled
 */
export function toggleAiModelStatus(id, isEnabled) {
  return request.post(`/ai-gateway/models/${id}/status`, { isEnabled })
}

/**
 * 删除模型配置（兼容网关白名单 POST 别名）
 * @param {string|number} id
 */
export function deleteAiModel(id) {
  return request.post(`/ai-gateway/models/${id}/delete`)
}
