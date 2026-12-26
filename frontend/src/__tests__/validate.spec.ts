import { describe, expect, it } from 'vitest'
import {
  isSafeImageUrl,
  validateNewPassword,
  validatePassword,
  validateReceiverAddress,
  validateReceiverPhone,
  validateUsername,
} from '@/utils/validate'

describe('表单校验规则', () => {
  it('注册用户名须为 3-32 位字母数字下划线，登录只要求非空', () => {
    expect(validateUsername('', 'login')).toBe('请输入用户名')
    expect(validateUsername('ab', 'register')).toContain('3–32')
    expect(validateUsername('bad name!', 'register')).toContain('3–32')
    expect(validateUsername('user_01', 'register')).toBeNull()
    expect(validateUsername('ab', 'login')).toBeNull()
  })

  it('注册密码长度 8-72 位', () => {
    expect(validatePassword('', 'register')).toBe('请输入密码')
    expect(validatePassword('short', 'register')).toContain('8–72')
    expect(validatePassword('long-enough', 'register')).toBeNull()
    expect(validatePassword('short', 'login')).toBeNull()
  })

  it('新密码不能与当前密码相同', () => {
    expect(validateNewPassword('same-password', 'same-password')).toContain('不能与当前密码相同')
    expect(validateNewPassword('new-password', 'old-password')).toBeNull()
  })

  it('收货手机号与地址校验', () => {
    expect(validateReceiverPhone('')).toContain('请填写手机号')
    expect(validateReceiverPhone('12345678901')).toContain('格式不正确')
    expect(validateReceiverPhone('13812345678')).toBeNull()
    expect(validateReceiverAddress('上海')).toContain('太简略')
    expect(validateReceiverAddress('上海市徐汇区漕溪北路 1 号')).toBeNull()
  })

  it('商品图只允许站内图片或 https 外链，拒绝伪协议', () => {
    expect(isSafeImageUrl('')).toBe(true)
    expect(isSafeImageUrl('/images/cup.svg')).toBe(true)
    expect(isSafeImageUrl('/images/cup.webp')).toBe(true)
    expect(isSafeImageUrl('https://cdn.example.com/a.png')).toBe(true)
    expect(isSafeImageUrl('javascript:alert(1)')).toBe(false)
    expect(isSafeImageUrl('data:image/svg+xml;base64,PHNjcmlwdD4=')).toBe(false)
    expect(isSafeImageUrl('http://example.com/a.png')).toBe(false)
  })
})
