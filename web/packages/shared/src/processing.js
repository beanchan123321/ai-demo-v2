import { reactive } from 'vue'

/**
 * 全局"处理中"反馈（同步 V1 PRG-01/03/06/07/08）
 * - 写请求 300ms 内完成不弹遮罩，超过阈值才显示（防闪烁）
 * - 并发计数，多请求只保留一个遮罩
 * - 查询类 POST（page/list/tree/detail/vo/current）不触发遮罩，由表格局部 loading 承担
 * - 触发点已有 loading 的写操作传 processing:false 豁免
 */
export const processingState = reactive({ count: 0, visible: false, text: '' })

let timer = null

const QUERY_PATTERNS = [/\/page$/, /\/list$/, /\/tree$/, /\/detail$/, /\/vo$/, /\/current$/, /\/enabled$/, /\/unread-count$/, /\/public$/]

export function isQueryRequest(url = '') {
  return QUERY_PATTERNS.some((pattern) => pattern.test(url))
}

export function shouldShowProcessing(method, url, config) {
  const verb = String(method || 'get').toLowerCase()
  if (!['post', 'put', 'delete', 'patch'].includes(verb)) return false
  if (config?.processing === false) return false
  if (isQueryRequest(url)) return false
  return true
}

export function resolveProcessingText(url = '') {
  if (/\/(delete|remove|clear)/.test(url)) return '删除中，请稍候…'
  if (/\/export/.test(url)) return '导出中，请稍候…'
  if (/\/(import|upload)/.test(url)) return '上传导入中，请稍候…'
  if (/\/test/.test(url)) return '连接测试中，请稍候…'
  if (/\/sync|\/start|\/stop|\/restart/.test(url)) return '同步任务处理中，请稍候…'
  if (/\/(publish|refresh)/.test(url)) return '发布/刷新中，请稍候…'
  if (/\/(save|update|create)/.test(url)) return '保存中，请稍候…'
  return '处理中，请稍候…'
}

export function beginProcessing(text = '处理中，请稍候…') {
  processingState.count += 1
  processingState.text = text
  if (timer || processingState.visible) return
  timer = setTimeout(() => {
    timer = null
    if (processingState.count > 0) processingState.visible = true
  }, 300)
}

export function endProcessing() {
  processingState.count = Math.max(0, processingState.count - 1)
  if (processingState.count === 0) {
    if (timer) clearTimeout(timer)
    timer = null
    processingState.visible = false
    processingState.text = ''
  }
}
