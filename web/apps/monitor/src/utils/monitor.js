// @AI-GEN:2026-11-24 [NEW] by [Codex] vue_developer - 监控展示口径与 V1/ mock 字段归一（ADV-118）
import { formatDateTime } from '@web/shared/src/format'
import { patterns } from '@web/shared/src/validators'

export const ALERT_LEVELS = [
  { value: 'LOW', label: '一般', tone: 'info' },
  { value: 'MEDIUM', label: '重要', tone: 'warning' },
  { value: 'HIGH', label: '紧急', tone: 'danger' }
]

const LEVEL_ALIAS = {
  CRITICAL: 'HIGH',
  MAJOR: 'MEDIUM',
  MINOR: 'LOW',
  WARNING: 'LOW'
}

export function normalizeLevel(level) {
  return LEVEL_ALIAS[level] || level || 'MEDIUM'
}

export function levelLabel(level) {
  const hit = ALERT_LEVELS.find((item) => item.value === normalizeLevel(level))
  return hit?.label || level || '-'
}

export function levelTone(level) {
  const hit = ALERT_LEVELS.find((item) => item.value === normalizeLevel(level))
  return hit?.tone || 'neutral'
}

export function alertTypeLabel(type) {
  return type === 'SYSTEM' ? '系统预置告警' : '自定义数据集指标'
}

const METHOD_LABELS = {
  SITE_POPUP: '站内弹窗通知',
  SITE_GLOBAL: '站内全局提示',
  SITE: '站内通知',
  EMAIL: '邮箱通知'
}

export function methodLabel(method) {
  return METHOD_LABELS[method] || method || '-'
}

const POSITION_LABELS = {
  TOP: '顶部提示条',
  TOP_RIGHT: '右上角弹窗',
  BOTTOM_RIGHT: '右下角弹窗',
  CENTER: '居中弹窗'
}

export function positionLabel(position) {
  return POSITION_LABELS[position] || position || '-'
}

const CHANNEL_TYPE_LABELS = {
  DINGTALK: '钉钉机器人',
  WECHAT: '企业微信',
  SMS: '阿里云 SMS',
  EMAIL: '邮箱推送',
  SYSTEM_MESSAGE: '系统消息',
  WEBHOOK: 'Webhook'
}

export function channelTypeLabel(type) {
  return CHANNEL_TYPE_LABELS[type] || type || '-'
}

export function channelTypeTone(type) {
  const map = { DINGTALK: 'warning', WECHAT: 'success', SMS: 'info', EMAIL: 'info', SYSTEM_MESSAGE: 'danger', WEBHOOK: 'ai' }
  return map[type] || 'neutral'
}

const SEND_STATUS_LABELS = {
  SENT: '已发送',
  SUCCESS: '已发送',
  PENDING: '待发送',
  FAILED: '失败',
  RETRY: '重试中'
}

export function sendStatusLabel(status) {
  return SEND_STATUS_LABELS[status] || status || '-'
}

export function sendStatusTone(status) {
  const map = { SENT: 'success', SUCCESS: 'success', PENDING: 'warning', FAILED: 'danger', RETRY: 'info' }
  return map[status] || 'neutral'
}

export function formatTime(value) {
  return formatDateTime(value || '')
}

export function parseJsonArray(value) {
  if (Array.isArray(value)) return value
  if (value === null || value === undefined || value === '') return []
  if (typeof value !== 'string') return [value]
  const text = value.trim()
  if (!text) return []
  try {
    const parsed = JSON.parse(text)
    return Array.isArray(parsed) ? parsed : [parsed]
  } catch {
    return text.split(',').map((item) => item.trim()).filter(Boolean)
  }
}

export function parseAlertMethods(value) {
  const list = parseJsonArray(value)
  if (!list.length) return ['EMAIL']
  return list.map((item) => (item === 'SITE' ? 'SITE_POPUP' : item))
}

export function parseChannelIds(value) {
  return parseJsonArray(value).map(String)
}

export function parseMetricFields(value) {
  const list = parseJsonArray(value)
  return list.map((item) => {
    if (typeof item === 'string') return { metricName: item, operator: '', threshold: '' }
    return {
      metricName: item.metricName || item.field || '',
      operator: item.operator || '',
      threshold: item.threshold ?? ''
    }
  })
}

export function metricText(metric) {
  if (typeof metric === 'string') return metric
  const name = metric.metricName || metric.field || '-'
  return `${name} ${metric.operator || ''} ${metric.threshold ?? ''}`.trim()
}

export function normalizeRule(row = {}) {
  const metrics = row.metrics || parseMetricFields(row.metricFields)
  return {
    ...row,
    alertType: row.alertType || 'DATASET',
    alertLevel: normalizeLevel(row.alertLevel),
    alertMethods: parseAlertMethods(row.alertMethods),
    channelIds: parseChannelIds(row.channelIds),
    notificationCount: Number(row.notificationCount ?? row.notifiedCount ?? 0),
    notificationLimit: Number(row.notificationLimit ?? 0),
    lastRunTime: row.lastRunTime ?? row.lastExecuteTime ?? '',
    nextRunTime: row.nextRunTime ?? row.nextExecuteTime ?? '',
    metricFields: row.metricFields || (metrics.length ? JSON.stringify(metrics) : ''),
    metrics,
    enabled: Number(row.enabled ?? 1),
    systemPreset: Number(row.systemPreset ?? 0)
  }
}

export function parseChannelConfig(config) {
  if (!config) return {}
  if (typeof config === 'object') return config
  try {
    return JSON.parse(config)
  } catch {
    return {}
  }
}

export function inferChannelRole(row = {}) {
  const config = parseChannelConfig(row.config)
  if (row.channelRole) return row.channelRole
  if (row.type === 'SYSTEM_MESSAGE') return 'RECEIVE'
  if (config.channelRole) return config.channelRole
  if (row.type === 'EMAIL') return config.toEmails || config.toEmail || row.emails ? 'RECEIVE' : 'SEND'
  return 'SEND'
}

export function normalizeChannel(row = {}) {
  const config = parseChannelConfig(row.config)
  const emails = Array.isArray(config.toEmails)
    ? config.toEmails.join('\n')
    : String(config.toEmails || config.toEmail || row.emails || '').replaceAll(',', '\n')
  return {
    ...row,
    config,
    channelRole: inferChannelRole(row),
    emails,
    smtpHost: config.smtpHost || config.host || row.smtpHost || '',
    smtpPort: Number(config.smtpPort || config.port || row.smtpPort || 465),
    username: config.username || row.username || '',
    password: config.password || '',
    phoneNumber: config.phoneNumber || row.phoneNumber || '',
    targetUserIds: (config.targetUserIds || row.targetUserIds || []).map(String),
    enabled: Number(row.enabled ?? 1)
  }
}

function inferChannelType(row = {}) {
  if (row.channelType) return row.channelType
  const name = String(row.channelName || '')
  if (name.includes('短信')) return 'SMS'
  if (name.includes('微信')) return 'WECHAT'
  if (name.toLowerCase().includes('webhook')) return 'WEBHOOK'
  if (name.includes('邮件')) return 'EMAIL'
  return row.channelName ? 'EMAIL' : '-'
}

export function normalizeAlert(row = {}) {
  const status = String(row.status || '').toUpperCase()
  return {
    ...row,
    alertType: row.alertType || 'DATASET',
    alertLevel: normalizeLevel(row.alertLevel),
    alertMethods: parseAlertMethods(row.alertMethods || ['EMAIL']),
    metricName: row.metricName || row.ruleName || '-',
    metricField: row.metricField || '',
    triggerValue: row.triggerValue ?? status ?? '-',
    operator: row.operator || '',
    expectedValue: row.expectedValue ?? '',
    siteRead: Number(row.siteRead ?? (status === 'FAILED' ? 0 : 1)),
    triggerTime: row.triggerTime || row.createTime || '',
    notificationContent: row.notificationContent || row.errorMessage || '',
    channelName: row.channelName || '-'
  }
}

export function normalizeHistory(row = {}) {
  const status = String(row.sendStatus || '').toUpperCase()
  return {
    ...row,
    channelType: inferChannelType(row),
    notificationContent: row.notificationContent || row.content || '',
    triggerTime: row.triggerTime || row.createTime || row.sendTime || '',
    sendStatus: status === 'SUCCESS' ? 'SENT' : row.sendStatus || 'PENDING'
  }
}

export function normalizeLog(row = {}) {
  const level = String(row.level || '').toUpperCase()
  return {
    ...row,
    ruleName: row.ruleName || row.module || '监控任务',
    runTime: row.runTime || row.createTime || '',
    status: row.status || (level === 'ERROR' ? 'TRIGGERED' : 'NORMAL'),
    durationMs: row.durationMs ?? '-',
    errorMessage: row.errorMessage || row.message || '',
    traceId: row.traceId || ''
  }
}

const SENSITIVE_CONFIG_KEY = /(secret|password|pwd|token|webhookurl)/i

function maskValue(value) {
  const text = String(value ?? '')
  if (!text) return ''
  if (text.length <= 8) return '******'
  return `${text.slice(0, 4)}****${text.slice(-4)}`
}

export function maskConfig(config) {
  if (!config || (typeof config === 'object' && !Object.keys(config).length)) return '无配置'
  if (typeof config !== 'object') return '已配置（敏感内容已隐藏）'
  const masked = {}
  Object.entries(config).forEach(([key, value]) => {
    if (value !== null && typeof value === 'object') {
      masked[key] = value
      return
    }
    masked[key] = SENSITIVE_CONFIG_KEY.test(key) ? maskValue(value) : value
  })
  return JSON.stringify(masked)
}

export function isValidEmail(value) {
  return patterns.email.test(String(value || '').trim())
}

export function isValidCron(value) {
  const text = String(value || '').trim()
  if (!text) return false
  const fields = text.split(/\s+/)
  return fields.length === 6 || fields.length === 7
}

export function isValidPhoneList(value) {
  const list = String(value || '').split(/[,，;；\n]+/).map((item) => item.trim()).filter(Boolean)
  return list.length > 0 && list.every((item) => patterns.phone.test(item))
}

export function emailListOf(value) {
  return String(value || '').split(/[\n,;]+/).map((item) => item.trim()).filter(Boolean)
}
