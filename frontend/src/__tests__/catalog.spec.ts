import { describe, expect, it } from 'vitest'
import type { Activity, ActivityItem, Product } from '@/types/api'
import {
  activityEnded,
  categoryOf,
  countdownText,
  imageOf,
  isSoldOut,
  localImageOf,
  progress,
  statusBadge,
  stockTip,
} from '@/utils/catalog'

function product(partial: Partial<Product>): Product {
  return {
    id: 1,
    name: '无线降噪耳机',
    description: '主动降噪',
    imageUrl: null,
    category: null,
    originalPrice: 59900,
    salesCount: 0,
    status: 'ON_SALE',
    ...partial,
  }
}

function activity(partial: Partial<Activity>): Activity {
  return {
    id: 1,
    productId: 1,
    title: '耳机 3 人团',
    groupPrice: 39900,
    targetSize: 3,
    joinedCount: 2,
    discountType: 'GROUP_PRICE',
    discountValue: 0,
    crowdTag: 'ALL',
    status: 'OPEN',
    startTime: null,
    endTime: null,
    ...partial,
  }
}

function item(availableStock: number): ActivityItem {
  return {
    activity: activity({}),
    product: product({}),
    stock: { activityId: 1, totalStock: 100, availableStock, lockedStock: 0, soldStock: 0 },
  }
}

describe('商品分类与图片兜底', () => {
  it('英文分类别名映射为中文分类', () => {
    expect(categoryOf(product({ category: 'DIGITAL' }))).toBe('数码')
    expect(categoryOf(product({ category: 'HOME' }))).toBe('家居')
  })

  it('无分类时按商品名推断', () => {
    expect(categoryOf(product({ name: '机械键盘' }))).toBe('数码')
    expect(categoryOf(product({ name: '保湿面膜' }))).toBe('美妆')
    expect(categoryOf(product({ name: '神秘物品' }))).toBe('其他')
  })

  it('imageUrl 为空时按名称匹配本地图，有值时优先使用', () => {
    expect(localImageOf(product({ name: '电水壶' }))).toBe('/images/kettle.webp')
    expect(imageOf(product({ imageUrl: '/images/custom.webp' }))).toBe('/images/custom.webp')
    expect(imageOf(product({}))).toBe('/images/headphone.webp')
    expect(imageOf(null)).toBe('/images/product.webp')
  })
})

describe('活动派生状态', () => {
  it('拼团进度按已参团/目标人数计算并封顶 100', () => {
    expect(progress(activity({ joinedCount: 1, targetSize: 3 }))).toBe(33)
    expect(progress(activity({ joinedCount: 9, targetSize: 3 }))).toBe(100)
    expect(progress(null)).toBe(0)
  })

  it('库存提示与售罄判断', () => {
    expect(stockTip(item(0))).toBe('已售罄')
    expect(isSoldOut(item(0))).toBe(true)
    expect(stockTip(item(3))).toBe('仅剩 3 件')
    expect(stockTip(item(50))).toBe('')
  })

  it('活动结束判断：状态关闭或超过截止时间', () => {
    const now = Date.parse('2026-12-25T12:00:00')
    expect(activityEnded(activity({ status: 'CLOSED' }), now)).toBe(true)
    expect(activityEnded(activity({ endTime: '2026-12-25T11:00:00' }), now)).toBe(true)
    expect(activityEnded(activity({ endTime: '2026-12-26T11:00:00' }), now)).toBe(false)
    expect(activityEnded(activity({}), now)).toBe(false)
  })

  it('倒计时文案', () => {
    const now = Date.parse('2026-12-25T12:00:00')
    expect(countdownText(activity({}), now)).toBe('限时拼团')
    expect(countdownText(activity({ endTime: '2026-12-25T11:00:00' }), now)).toBe('活动已结束')
    expect(countdownText(activity({ endTime: '2026-12-25T13:02:03' }), now)).toBe('剩 01:02:03')
    expect(countdownText(activity({ endTime: '2026-12-27T13:00:00' }), now)).toContain('剩 2 天')
  })

  it('订单状态映射为中文徽标，未知状态兜底处理中', () => {
    expect(statusBadge('LOCKED')[0]).toBe('待支付')
    expect(statusBadge('PAID')[0]).toBe('已支付')
    expect(statusBadge('WHATEVER')[0]).toBe('处理中')
    expect(statusBadge(null)[0]).toBe('处理中')
  })
})
