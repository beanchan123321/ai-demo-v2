export function formatDateTime(value) {
  if (!value) return '-'
  const d = new Date(value)
  if (Number.isNaN(d.getTime())) return String(value)
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
}

export function formatDate(value) {
  return formatDateTime(value).slice(0, 10)
}

export function formatNumber(value) {
  const n = Number(value)
  if (Number.isNaN(n)) return '0'
  return n.toLocaleString('zh-CN')
}

export function ellipsis(value, len = 24) {
  const s = String(value ?? '')
  return s.length > len ? `${s.slice(0, len)}…` : s
}
