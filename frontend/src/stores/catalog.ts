import { computed, ref, watch } from 'vue'
import { defineStore } from 'pinia'
import { api } from '@/api'
import type { ActivityItem, Product } from '@/types/api'
import { activityEnded, availableOf, categoryOf, CATEGORY_ORDER, soldOf } from '@/utils/catalog'
import { useUiStore } from './ui'

export type SortBy = 'default' | 'priceAsc' | 'priceDesc' | 'sales' | 'stock'

/**
 * 商品 / 活动目录 store：首页、活动页、详情页、管理端共用同一份数据与筛选状态，
 * 顶栏搜索与页面筛选天然同步（升级前靠单文件共享变量，现在显式建模）。
 */
export const useCatalogStore = defineStore('catalog', () => {
  const products = ref<Product[]>([])
  const activities = ref<ActivityItem[]>([])
  const loading = ref(true)
  const loaded = ref(false)

  const keyword = ref('')
  const category = ref('全部')
  const sortBy = ref<SortBy>('default')
  const visibleCount = ref(8)
  const productVisible = ref(8)

  watch([keyword, category, sortBy], () => {
    visibleCount.value = 8
    productVisible.value = 8
  })

  async function loadCatalog(): Promise<void> {
    loading.value = true
    try {
      const [p, a] = await Promise.allSettled([api.catalog.products(), api.catalog.activities()])
      if (p.status === 'fulfilled') products.value = p.value ?? []
      if (a.status === 'fulfilled') activities.value = a.value ?? []
      const ui = useUiStore()
      if (p.status === 'rejected') ui.showError(p.reason)
      else if (a.status === 'rejected') ui.showError(a.reason)
      loaded.value = true
    } finally {
      loading.value = false
    }
  }

  const categories = computed<string[]>(() => {
    const present = new Set(products.value.map((p) => categoryOf(p)))
    activities.value.forEach((i) => present.add(categoryOf(i.product)))
    return [
      '全部',
      ...CATEGORY_ORDER.filter((c) => present.has(c)),
      ...[...present].filter((c) => !(CATEGORY_ORDER as readonly string[]).includes(c)),
    ]
  })

  function matchKeyword(product: Product | null, title = ''): boolean {
    const kw = keyword.value.trim().toLowerCase()
    if (!kw) return true
    return `${product?.name ?? ''} ${product?.description ?? ''} ${title}`.toLowerCase().includes(kw)
  }

  function activityOfProduct(productId: number): ActivityItem | undefined {
    return activities.value.find((i) => i.product?.id === productId || i.activity.productId === productId)
  }

  function productOf(id: number): Product | null {
    return products.value.find((p) => p.id === id) ?? null
  }

  function productName(id: number): string {
    return productOf(id)?.name ?? `商品 #${id}`
  }

  const filteredActivities = computed<ActivityItem[]>(() => {
    const list = activities.value.filter(
      (i) =>
        (category.value === '全部' || categoryOf(i.product) === category.value) &&
        matchKeyword(i.product, i.activity.title),
    )
    const comparators: Record<SortBy, (x: ActivityItem, y: ActivityItem) => number> = {
      priceAsc: (x, y) => x.activity.groupPrice - y.activity.groupPrice,
      priceDesc: (x, y) => y.activity.groupPrice - x.activity.groupPrice,
      sales: (x, y) => soldOf(y) - soldOf(x) || y.activity.joinedCount - x.activity.joinedCount,
      stock: (x, y) => (availableOf(y) ?? 0) - (availableOf(x) ?? 0),
      default: (x, y) => x.activity.id - y.activity.id, // 综合推荐按运营排期顺序
    }
    return [...list].sort(comparators[sortBy.value])
  })

  const filteredProducts = computed<Product[]>(() => {
    const list = products.value.filter(
      (p) => (category.value === '全部' || categoryOf(p) === category.value) && matchKeyword(p),
    )
    const comparators: Record<SortBy, (x: Product, y: Product) => number> = {
      priceAsc: (x, y) => x.originalPrice - y.originalPrice,
      priceDesc: (x, y) => y.originalPrice - x.originalPrice,
      sales: (x, y) => soldOf(activityOfProduct(y.id)) - soldOf(activityOfProduct(x.id)),
      stock: (x, y) =>
        (availableOf(activityOfProduct(y.id)) ?? 0) - (availableOf(activityOfProduct(x.id)) ?? 0),
      default: () => 0,
    }
    return [...list].sort(comparators[sortBy.value])
  })

  const visibleActivities = computed(() => filteredActivities.value.slice(0, visibleCount.value))
  const visibleProducts = computed(() => filteredProducts.value.slice(0, productVisible.value))

  const stats = computed(() => ({
    productCount: products.value.length,
    activityCount: activities.value.filter((i) => !activityEnded(i.activity)).length,
    joinedTotal: activities.value.reduce((s, i) => s + i.activity.joinedCount, 0),
  }))

  function clearFilters(): void {
    keyword.value = ''
    category.value = '全部'
    sortBy.value = 'default'
  }

  return {
    products,
    activities,
    loading,
    loaded,
    keyword,
    category,
    sortBy,
    visibleCount,
    productVisible,
    categories,
    filteredActivities,
    filteredProducts,
    visibleActivities,
    visibleProducts,
    stats,
    loadCatalog,
    clearFilters,
    activityOfProduct,
    productOf,
    productName,
  }
})
