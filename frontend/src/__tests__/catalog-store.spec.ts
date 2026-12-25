import { beforeEach, describe, expect, it } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import type { ActivityItem, Product } from '@/types/api'
import { useCatalogStore } from '@/stores/catalog'

function product(id: number, name: string, category: string, price: number): Product {
  return {
    id,
    name,
    description: `${name}描述`,
    imageUrl: null,
    category,
    originalPrice: price,
    salesCount: 0,
    status: 'ON_SALE',
  }
}

function item(p: Product, groupPrice: number, sold: number): ActivityItem {
  return {
    activity: {
      id: p.id,
      productId: p.id,
      title: `${p.name}拼团`,
      groupPrice,
      targetSize: 3,
      joinedCount: sold,
      discountType: 'GROUP_PRICE',
      discountValue: 0,
      crowdTag: 'ALL',
      status: 'OPEN',
      startTime: null,
      endTime: null,
    },
    product: p,
    stock: { activityId: p.id, totalStock: 100, availableStock: 50, lockedStock: 0, soldStock: sold },
  }
}

describe('catalog store 筛选与排序', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    const catalog = useCatalogStore()
    const earphone = product(1, '无线耳机', '数码', 59900)
    const chair = product(2, '人体工学椅', '家居', 89900)
    const keyboard = product(3, '机械键盘', '数码', 29900)
    catalog.products = [earphone, chair, keyboard]
    catalog.activities = [item(earphone, 39900, 10), item(chair, 69900, 30), item(keyboard, 19900, 20)]
  })

  it('关键词同时匹配商品名与活动标题', () => {
    const catalog = useCatalogStore()
    catalog.keyword = '耳机'
    expect(catalog.filteredActivities).toHaveLength(1)
    expect(catalog.filteredProducts.map((p) => p.name)).toEqual(['无线耳机'])
  })

  it('分类筛选与分类列表生成', () => {
    const catalog = useCatalogStore()
    expect(catalog.categories).toEqual(['全部', '数码', '家居'])
    catalog.category = '数码'
    expect(catalog.filteredActivities).toHaveLength(2)
  })

  it('按拼团价与已拼件数排序', () => {
    const catalog = useCatalogStore()
    catalog.sortBy = 'priceAsc'
    expect(catalog.filteredActivities.map((i) => i.activity.groupPrice)).toEqual([19900, 39900, 69900])
    catalog.sortBy = 'sales'
    expect(catalog.filteredActivities.map((i) => i.activity.id)).toEqual([2, 3, 1])
  })

  it('清除筛选恢复默认状态', () => {
    const catalog = useCatalogStore()
    catalog.keyword = '耳机'
    catalog.category = '数码'
    catalog.sortBy = 'priceAsc'
    catalog.clearFilters()
    expect(catalog.keyword).toBe('')
    expect(catalog.category).toBe('全部')
    expect(catalog.sortBy).toBe('default')
    expect(catalog.filteredActivities).toHaveLength(3)
  })
})
