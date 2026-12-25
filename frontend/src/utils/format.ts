/** 金额：后端单位为分，前端显示为元。 */
export function yuan(cents: number | null | undefined): string {
  return `¥${((Number(cents) || 0) / 100).toFixed(2)}`
}

/** 元转分（四舍五入到分），用于管理端表单提交。 */
export function toCents(yuanValue: number | string | null | undefined): number {
  return Math.round((Number(yuanValue) || 0) * 100)
}

/** 后端 LocalDateTime 字符串 → "yyyy-MM-dd HH:mm:ss" 展示。 */
export function fmtTime(t: string | null | undefined): string {
  return t ? String(t).replace('T', ' ').slice(0, 19) : '—'
}

/** 手机号脱敏：138****5678，非 11 位原样返回。 */
export function maskPhone(v: string | null | undefined): string {
  return v && v.length === 11 ? `${v.slice(0, 3)}****${v.slice(7)}` : v || ''
}

export function parseTime(t: string | null | undefined): number | null {
  if (!t) return null
  const ms = Date.parse(String(t).replace(' ', 'T'))
  return Number.isNaN(ms) ? null : ms
}

export function sleep(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms))
}

/** 幂等请求号 / 链路 ID：优先 crypto.randomUUID，老浏览器兜底时间戳+随机数。 */
export function newRequestId(): string {
  return window.crypto?.randomUUID
    ? window.crypto.randomUUID()
    : `req-${Date.now()}-${Math.random().toString(16).slice(2)}`
}
