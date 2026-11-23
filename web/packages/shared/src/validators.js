/** 统一校验函数（同步 V1 FV-01~FV-10；组件 rules 必须挂 form-item 的 prop） */

export function charLength(value) {
  return String(value ?? '').length
}

/** 中文按 2 字节口径（与 V1 既有字节校验一致） */
export function byteLength(value) {
  let total = 0
  for (const ch of String(value ?? '')) {
    total += ch.codePointAt(0) > 0xff ? 2 : 1
  }
  return total
}

export const patterns = {
  username: /^[a-zA-Z][a-zA-Z0-9_-]{2,31}$/,
  code: /^[a-zA-Z][a-zA-Z0-9_-]{1,63}$/,
  phone: /^1[3-9]\d{9}$/,
  email: /^[\w.+-]+@[\w-]+(\.[\w-]+)+$/,
  urlPath: /^\/(?!\/)[\w\-./]*$/,
  ip: /^((25[0-5]|2[0-4]\d|1?\d?\d)\.){3}(25[0-5]|2[0-4]\d|1?\d?\d)$/
}

export function requiredRule(label, trigger = 'blur') {
  return { required: true, message: '请输入' + label, trigger }
}

export function lengthRule(label, max, { byte = false, trigger = 'blur' } = {}) {
  const unit = byte ? '字节' : '个字符'
  const measure = byte ? byteLength : charLength
  return {
    trigger,
    validator: (_rule, value, callback) => {
      if (value === undefined || value === null || value === '') return callback()
      if (measure(value) > max) return callback(new Error(label + '不能超过 ' + max + ' ' + unit))
      return callback()
    }
  }
}

export function patternRule(label, pattern, message, trigger = 'blur') {
  return {
    trigger,
    validator: (_rule, value, callback) => {
      if (!value) return callback()
      return pattern.test(value) ? callback() : callback(new Error(message || label + '格式不正确'))
    }
  }
}

export function portRule() {
  return {
    trigger: 'blur',
    validator: (_rule, value, callback) => {
      if (value === '' || value === undefined || value === null) return callback()
      const port = Number(value)
      if (!Number.isInteger(port) || port < 1 || port > 65535) return callback(new Error('端口需为 1-65535 的整数'))
      return callback()
    }
  }
}

export const validators = {
  username: (label = '用户名') => patternRule(label, patterns.username, '需以字母开头，3-32 位字母/数字/下划线/连字符'),
  code: (label = '编码') => patternRule(label, patterns.code, '需以字母开头，2-64 位字母/数字/下划线/连字符'),
  phone: () => patternRule('手机号', patterns.phone, '请输入 11 位有效手机号'),
  email: () => patternRule('邮箱', patterns.email, '请输入有效邮箱地址'),
  routePath: () => patternRule('路由前缀', patterns.urlPath, '需以 / 开头，例如 /system'),
  ip: () => patternRule('主机地址', patterns.ip, '请输入有效 IPv4 地址')
}
