/**
 * 纯校验函数：返回错误文案，校验通过返回 null。
 * 登录 / 注册 / 改密 / 收货信息表单与单元测试共用同一套规则，避免两处漂移。
 */

export type AuthMode = 'login' | 'register'

export function validateUsername(username: string, mode: AuthMode): string | null {
  const v = username.trim()
  if (!v) return '请输入用户名'
  if (mode === 'register' && !/^[A-Za-z0-9_]{3,32}$/.test(v)) return '用户名须为 3–32 位字母、数字或下划线'
  return null
}

export function validatePassword(password: string, mode: AuthMode): string | null {
  if (!password) return '请输入密码'
  if (mode === 'register' && (password.length < 8 || password.length > 72)) return '密码长度须为 8–72 位'
  return null
}

export function validateNickname(nickname: string): string | null {
  return nickname.trim().length > 20 ? '昵称不能超过 20 个字符' : null
}

export function validateNewPassword(newPassword: string, oldPassword: string): string | null {
  if (!newPassword) return '请输入新密码'
  if (newPassword.length < 8 || newPassword.length > 72) return '新密码长度须为 8–72 位'
  if (newPassword === oldPassword) return '新密码不能与当前密码相同'
  return null
}

export function validateReceiverName(name: string): string | null {
  return name.trim() ? null : '请填写收货人姓名'
}

export function validateReceiverPhone(phone: string): string | null {
  const v = phone.trim()
  if (!v) return '请填写手机号'
  if (!/^1[3-9]\d{9}$/.test(v)) return '手机号格式不正确，请填写 11 位手机号'
  return null
}

export function validateReceiverAddress(address: string): string | null {
  const v = address.trim()
  if (!v) return '请填写收货地址'
  if (v.length < 6) return '收货地址太简略，请填写详细地址'
  return null
}

/**
 * 商品图地址白名单：仅允许站内 /images/ 资源或 https 外链。
 * 拒绝 javascript: / data: 等伪协议，避免管理端误填引入 XSS / 混合内容。
 */
export function isSafeImageUrl(url: string): boolean {
  const v = url.trim()
  if (!v) return true
  return v.startsWith('/images/') || v.startsWith('https://')
}
