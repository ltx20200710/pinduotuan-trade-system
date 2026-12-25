import { ref } from 'vue'
import { defineStore } from 'pinia'
import { api } from '@/api'
import type {
  ActivityItem,
  ActivityRequest,
  AdminMetrics,
  AdminUser,
  DeadLetter,
  LocalMessage,
  Order,
  Product,
  ProductRequest,
  RateLimitConfig,
  RateLimitRequest,
  Stock,
  SystemInfo,
} from '@/types/api'
import { useCatalogStore } from './catalog'
import { useUiStore } from './ui'

export type AdminTab =
  'overview' | 'products' | 'activities' | 'orders' | 'stock' | 'ratelimit' | 'users' | 'messages'

/** 管理端 store：看板指标、订单/库存/消息/用户与限流配置，各 tab 组件共享。 */
export const useAdminStore = defineStore('admin', () => {
  const ui = useUiStore()
  const catalog = useCatalogStore()

  const tab = ref<AdminTab>('overview')
  const loading = ref(false)
  const health = ref<SystemInfo | null>(null)
  const metrics = ref<AdminMetrics | null>(null)
  const orders = ref<Order[]>([])
  const stock = ref<Stock[]>([])
  const messages = ref<LocalMessage[]>([])
  const deadLetters = ref<DeadLetter[]>([])
  const users = ref<AdminUser[]>([])
  const rateLimit = ref<RateLimitConfig | null>(null)

  async function loadAdmin(): Promise<void> {
    loading.value = true
    const jobs: Array<Promise<unknown>> = [
      api.admin.system().then((v) => (health.value = v)),
      api.admin.orders().then((v) => (orders.value = v ?? [])),
      api.admin.stock().then((v) => (stock.value = v ?? [])),
      api.admin.messages().then((v) => (messages.value = v ?? [])),
      api.admin.deadLetters().then((v) => (deadLetters.value = v ?? [])),
      api.admin.metrics().then((v) => (metrics.value = v)),
      api.admin.users().then((v) => (users.value = v ?? [])),
      api.admin.getRateLimit().then((v) => (rateLimit.value = v)),
    ]
    const results = await Promise.allSettled(jobs)
    const bad = results.find((r) => r.status === 'rejected')
    if (bad && bad.status === 'rejected') ui.showError(bad.reason)
    loading.value = false
    void catalog.loadCatalog()
  }

  async function saveProduct(id: number | null, payload: ProductRequest): Promise<boolean> {
    try {
      if (id) {
        await api.admin.updateProduct(id, payload)
        ui.toast('商品已更新')
      } else {
        await api.admin.createProduct(payload)
        ui.toast('商品已创建')
      }
      void catalog.loadCatalog()
      return true
    } catch (e) {
      ui.showError(e)
      return false
    }
  }

  async function removeProduct(product: Product): Promise<void> {
    const ok = await ui.confirm({
      title: '删除商品',
      message: `确认删除商品「${product.name}」吗？此操作不可恢复。`,
      confirmText: '确认删除',
      danger: true,
    })
    if (!ok) return
    try {
      await api.admin.deleteProduct(product.id)
      ui.toast('商品已删除')
      void catalog.loadCatalog()
    } catch (e) {
      ui.showError(e)
    }
  }

  async function saveActivity(id: number | null, payload: ActivityRequest): Promise<boolean> {
    try {
      if (id) {
        await api.admin.updateActivity(id, payload)
        ui.toast('活动已更新')
      } else {
        await api.admin.createActivity(payload)
        ui.toast('活动已创建')
      }
      await loadAdmin()
      return true
    } catch (e) {
      ui.showError(e)
      return false
    }
  }

  async function removeActivity(item: ActivityItem): Promise<void> {
    const ok = await ui.confirm({
      title: '删除活动',
      message: `确认删除活动「${item.activity.title}」吗？此操作不可恢复。`,
      confirmText: '确认删除',
      danger: true,
    })
    if (!ok) return
    try {
      await api.admin.deleteActivity(item.activity.id)
      ui.toast('活动已删除')
      await loadAdmin()
    } catch (e) {
      ui.showError(e)
    }
  }

  async function addStock(activityId: number, quantity: number): Promise<boolean> {
    try {
      await api.admin.addStock(activityId, quantity)
      ui.toast('库存已补充')
      await loadAdmin()
      return true
    } catch (e) {
      ui.showError(e)
      return false
    }
  }

  async function saveRateLimit(payload: RateLimitRequest): Promise<void> {
    try {
      rateLimit.value = await api.admin.putRateLimit(payload)
      ui.toast('限流配置已下发，免重启生效')
    } catch (e) {
      ui.showError(e)
    }
  }

  async function dispatchMessages(): Promise<void> {
    try {
      await api.admin.dispatch()
      ui.toast('消息投递已触发')
      await loadAdmin()
    } catch (e) {
      ui.showError(e)
    }
  }

  async function replayDead(message: DeadLetter): Promise<void> {
    try {
      await api.admin.replay(message.messageId)
      ui.toast('死信已重放')
      await loadAdmin()
    } catch (e) {
      ui.showError(e)
    }
  }

  async function toggleUserDisabled(user: AdminUser): Promise<void> {
    const disabling = user.status !== 'DISABLED'
    const ok = await ui.confirm({
      title: disabling ? '禁用用户' : '启用用户',
      message: disabling
        ? `确认禁用用户「${user.nickname || user.username}」吗？禁用后该账号将立即退出登录且无法再次登录。`
        : `确认启用用户「${user.nickname || user.username}」吗？启用后该账号可重新登录。`,
      confirmText: disabling ? '确认禁用' : '确认启用',
      danger: disabling,
    })
    if (!ok) return
    try {
      if (disabling) await api.admin.disableUser(user.id)
      else await api.admin.enableUser(user.id)
      ui.toast(disabling ? '用户已禁用' : '用户已启用')
      await loadAdmin()
    } catch (e) {
      ui.showError(e)
    }
  }

  return {
    tab,
    loading,
    health,
    metrics,
    orders,
    stock,
    messages,
    deadLetters,
    users,
    rateLimit,
    loadAdmin,
    saveProduct,
    removeProduct,
    saveActivity,
    removeActivity,
    addStock,
    saveRateLimit,
    dispatchMessages,
    replayDead,
    toggleUserDisabled,
  }
})
