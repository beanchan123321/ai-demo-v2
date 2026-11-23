const TOKEN_KEY = 'ai-demo-token'
const REFRESH_KEY = 'ai-demo-refresh-token'
const USER_KEY = 'ai-demo-user'
const PERM_KEY = 'ai-demo-perm-codes'

export function getToken() {
  return localStorage.getItem(TOKEN_KEY) || ''
}

export function setAuth(payload = {}) {
  const { token, refreshToken, user, permCodes } = payload
  if (token) localStorage.setItem(TOKEN_KEY, token)
  if (refreshToken) localStorage.setItem(REFRESH_KEY, refreshToken)
  if (user) localStorage.setItem(USER_KEY, JSON.stringify(user))
  if (Array.isArray(permCodes)) localStorage.setItem(PERM_KEY, JSON.stringify(permCodes))
}

export function clearAuth() {
  localStorage.removeItem(TOKEN_KEY)
  localStorage.removeItem(REFRESH_KEY)
  localStorage.removeItem(USER_KEY)
  localStorage.removeItem(PERM_KEY)
}

export function getUser() {
  try {
    return JSON.parse(localStorage.getItem(USER_KEY) || 'null')
  } catch {
    return null
  }
}

export function getPermCodes() {
  try {
    return JSON.parse(localStorage.getItem(PERM_KEY) || '[]')
  } catch {
    return []
  }
}

export function isTokenExpired(token = getToken()) {
  if (!token) return true
  try {
    const payload = JSON.parse(atob(token.split('.')[1]))
    return Boolean(payload.exp && payload.exp * 1000 < Date.now())
  } catch {
    // mock token 不是 JWT 时视为有效，避免本地演示被踢回登录页
    return false
  }
}
