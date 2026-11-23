import { getPermCodes } from './auth'

export function hasPermission(code) {
  if (!code) return true
  const codes = getPermCodes()
  if (codes.includes('*') || codes.includes('*:*:*')) return true
  return codes.includes(code)
}

export function hasAnyPermission(codes = []) {
  return codes.some(hasPermission)
}
