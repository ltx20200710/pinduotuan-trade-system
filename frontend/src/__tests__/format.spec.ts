import { describe, expect, it } from 'vitest'
import { fmtTime, maskPhone, toCents, yuan } from '@/utils/format'

describe('金额与展示格式化', () => {
  it('分转元保留两位小数', () => {
    expect(yuan(59900)).toBe('¥599.00')
    expect(yuan(1)).toBe('¥0.01')
    expect(yuan(0)).toBe('¥0.00')
    expect(yuan(null)).toBe('¥0.00')
    expect(yuan(undefined)).toBe('¥0.00')
  })

  it('元转分四舍五入到分', () => {
    expect(toCents('599.00')).toBe(59900)
    expect(toCents(19.999)).toBe(2000)
    expect(toCents('')).toBe(0)
    expect(toCents(null)).toBe(0)
  })

  it('手机号脱敏只处理 11 位号码', () => {
    expect(maskPhone('13812345678')).toBe('138****5678')
    expect(maskPhone('12345')).toBe('12345')
    expect(maskPhone(null)).toBe('')
  })

  it('后端时间字符串格式化为可读时间', () => {
    expect(fmtTime('2026-12-25T10:30:00')).toBe('2026-12-25 10:30:00')
    expect(fmtTime(null)).toBe('—')
  })
})
