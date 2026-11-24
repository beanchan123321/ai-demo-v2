import axios from 'axios'
import { ElMessage } from 'element-plus'
import { getToken, clearAuth } from './utils/authStorage'
import { beginProcessing, endProcessing, resolveProcessingText, shouldShowProcessing } from './utils/processing'

// 超时口径对齐 V1：普通 15s，上传/导出 120s，AI 生成 600s
export const TIMEOUT_CONFIG = {
  DEFAULT: 15000,
  UPLOAD: 120000,
  AI: 600000
}

function timeoutFor(url = '') {
  if (/upload|import|export/.test(url)) return TIMEOUT_CONFIG.UPLOAD
  if (/\/ai\/|generate/.test(url)) return TIMEOUT_CONFIG.AI
  return TIMEOUT_CONFIG.DEFAULT
}

const request = axios.create({ baseURL: '/api', timeout: TIMEOUT_CONFIG.DEFAULT })

request.interceptors.request.use((config) => {
  if (!config.timeout || config.timeout === TIMEOUT_CONFIG.DEFAULT) {
    config.timeout = timeoutFor(config.url)
  }
  const token = getToken()
  if (token) config.headers.Authorization = `Bearer ${token}`
  if (shouldShowProcessing(config.method, config.url, config)) {
    config.__processing = true
    beginProcessing(resolveProcessingText(config.url))
  }
  return config
})

function apiError(code, message, data) {
  const err = new Error(message || '请求失败')
  err.code = code
  err.data = data
  err.isApiError = true
  return err
}

request.interceptors.response.use(
  (response) => {
    if (response.config?.__processing) endProcessing()
    const res = response.data
    if (res instanceof Blob || Array.isArray(res)) return res
    if (res?.code !== 200) {
      if (!response.config?.silent) ElMessage.error(res?.message || '请求失败')
      if (res?.code === 401) {
        clearAuth()
        if (!window.location.pathname.startsWith('/login')) window.location.href = '/login'
      }
      return Promise.reject(apiError(res?.code, res?.message, res?.data))
    }
    return res
  },
  (error) => {
    if (error?.config?.__processing) endProcessing()
    const status = error?.response?.status
    const friendly =
      error?.response?.data?.message ||
      (error?.code === 'ECONNABORTED' ? '请求超时，请稍后重试' : '网络异常，请稍后重试')
    error.message = friendly
    error.isApiError = true
    if (status === 401) {
      clearAuth()
      if (!window.location.pathname.startsWith('/login')) window.location.href = '/login'
    } else if (status === 403) {
      if (!error.config?.silent) ElMessage.error(friendly)
    } else if (!error.config?.silent) {
      ElMessage.error(friendly)
    }
    return Promise.reject(error)
  }
)

export default request
