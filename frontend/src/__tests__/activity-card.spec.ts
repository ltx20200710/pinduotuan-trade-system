import { describe, expect, it } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import type { ActivityItem } from '@/types/api'
import ActivityCard from '@/components/ActivityCard.vue'

const item: ActivityItem = {
  activity: {
    id: 7,
    productId: 1,
    title: '无线耳机 3 人团',
    groupPrice: 39900,
    targetSize: 3,
    joinedCount: 2,
    discountType: 'GROUP_PRICE',
    discountValue: 0,
    crowdTag: 'NEW_USER',
    status: 'OPEN',
    startTime: null,
    endTime: null,
  },
  product: {
    id: 1,
    name: '无线降噪耳机',
    description: '主动降噪，长续航',
    imageUrl: null,
    category: '数码',
    originalPrice: 59900,
    salesCount: 120,
    status: 'ON_SALE',
  },
  stock: { activityId: 7, totalStock: 100, availableStock: 3, lockedStock: 2, soldStock: 95 },
}

function mountCard(data: ActivityItem) {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'home', component: { template: '<div />' } },
      { path: '/activity/:id', name: 'activity-detail', component: { template: '<div />' } },
    ],
  })
  const wrapper = mount(ActivityCard, {
    props: { item: data },
    global: { plugins: [createPinia(), router] },
  })
  return { wrapper, router }
}

describe('ActivityCard 活动卡片', () => {
  it('展示标题、拼团价、参团进度与库存提示', () => {
    const { wrapper } = mountCard(item)
    const text = wrapper.text()
    expect(text).toContain('无线耳机 3 人团')
    expect(text).toContain('399.00')
    expect(text).toContain('¥599.00')
    expect(text).toContain('已参团 2/3 人')
    expect(text).toContain('仅剩 3 件')
    expect(text).toContain('新人专享')
  })

  it('售罄时按钮禁用并显示已售罄', () => {
    const soldOut: ActivityItem = {
      ...item,
      stock: { activityId: 7, totalStock: 100, availableStock: 0, lockedStock: 0, soldStock: 100 },
    }
    const { wrapper } = mountCard(soldOut)
    const button = wrapper.get('button.btn')
    expect(button.text()).toBe('已售罄')
    expect((button.element as HTMLButtonElement).disabled).toBe(true)
  })

  it('点击卡片跳转活动详情路由', async () => {
    const { wrapper, router } = mountCard(item)
    await router.isReady()
    await wrapper.trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.name).toBe('activity-detail')
    expect(router.currentRoute.value.params.id).toBe('7')
  })
})
