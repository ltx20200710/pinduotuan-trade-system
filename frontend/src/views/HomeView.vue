<script setup lang="ts">
import { onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { storeToRefs } from 'pinia'
import ActivityCard from '@/components/ActivityCard.vue'
import CardSkeleton from '@/components/CardSkeleton.vue'
import CatalogToolbar from '@/components/CatalogToolbar.vue'
import ProductCard from '@/components/ProductCard.vue'
import { useCatalogStore } from '@/stores/catalog'
import { useUiStore } from '@/stores/ui'

const router = useRouter()
const catalog = useCatalogStore()
const ui = useUiStore()
const {
  loading,
  activities,
  products,
  keyword,
  category,
  filteredActivities,
  filteredProducts,
  visibleActivities,
  visibleProducts,
  visibleCount,
  productVisible,
  stats,
} = storeToRefs(catalog)

onMounted(() => {
  void catalog.loadCatalog()
})
</script>

<template>
  <section class="hero">
    <div class="hero-copy">
      <h1>多人成团，<br />好物直降。</h1>
      <p>精选数码、家居与日常好物。新人专享与 VIP 规则在下单前透明试算，成团后按序发货。</p>
      <div class="hero-actions">
        <button class="btn" @click="router.push({ name: 'activities' })">去拼团</button>
        <button class="btn ghost" @click="ui.openInfo('rules')">拼团规则</button>
      </div>
      <div class="hero-stats">
        <div class="hero-stat-item">
          <b>{{ stats.productCount }}</b>
          <span>在售商品</span>
        </div>
        <div class="hero-stat-item">
          <b>{{ stats.activityCount }}</b>
          <span>进行中活动</span>
        </div>
        <div class="hero-stat-item">
          <b>{{ stats.joinedTotal }}</b>
          <span>人已参团</span>
        </div>
      </div>
    </div>
    <div class="hero-visual">
      <img src="/images/hero-editorial.webp" alt="精选数码与家居桌面好物" />
    </div>
  </section>

  <section class="trust-bar" aria-label="服务保障">
    <div class="trust-item">
      <span class="trust-icon" aria-hidden="true">
        <svg
          viewBox="0 0 24 24"
          width="17"
          height="17"
          fill="none"
          stroke="currentColor"
          stroke-width="1.75"
          stroke-linecap="round"
          stroke-linejoin="round"
        >
          <path d="M12 3 5 6v6c0 4.5 3 7.5 7 9 4-1.5 7-4.5 7-9V6l-7-3Z" />
          <path d="m9 12 2 2 4-4" />
        </svg>
      </span>
      <span class="trust-text"><strong>正品保障</strong><small>严选货源可追溯</small></span>
    </div>
    <div class="trust-item">
      <span class="trust-icon" aria-hidden="true">
        <svg
          viewBox="0 0 24 24"
          width="17"
          height="17"
          fill="none"
          stroke="currentColor"
          stroke-width="1.75"
          stroke-linecap="round"
          stroke-linejoin="round"
        >
          <path d="M3 12a9 9 0 1 0 3-6.7L3 8" />
          <path d="M3 3v5h5" />
          <path d="M12 7v5l3 2" />
        </svg>
      </span>
      <span class="trust-text"><strong>极速退款</strong><small>取消未成团原路退</small></span>
    </div>
    <div class="trust-item">
      <span class="trust-icon" aria-hidden="true">
        <svg
          viewBox="0 0 24 24"
          width="17"
          height="17"
          fill="none"
          stroke="currentColor"
          stroke-width="1.75"
          stroke-linecap="round"
          stroke-linejoin="round"
        >
          <path d="M21 8 12 3 3 8v8l9 5 9-5V8Z" />
          <path d="m3 8 9 5 9-5" />
          <path d="M12 13v8" />
        </svg>
      </span>
      <span class="trust-text"><strong>成团发货</strong><small>凑满人数即时出库</small></span>
    </div>
    <div class="trust-item">
      <span class="trust-icon" aria-hidden="true">
        <svg
          viewBox="0 0 24 24"
          width="17"
          height="17"
          fill="none"
          stroke="currentColor"
          stroke-width="1.75"
          stroke-linecap="round"
          stroke-linejoin="round"
        >
          <path d="M4 13a8 8 0 0 1 16 0" />
          <rect x="3" y="13" width="4" height="6" rx="1.5" />
          <rect x="17" y="13" width="4" height="6" rx="1.5" />
          <path d="M19 19a3 3 0 0 1-3 2h-3" />
        </svg>
      </span>
      <span class="trust-text"><strong>售后无忧</strong><small>专属客服全程跟进</small></span>
    </div>
  </section>

  <CatalogToolbar />

  <h2 class="sec-title">热门拼团</h2>
  <p class="sec-sub">已参团人数实时更新，凑满目标人数即成团</p>
  <CardSkeleton v-if="loading && !activities.length" :count="8" />
  <div v-else-if="!filteredActivities.length" class="empty">
    <img src="/images/product.webp" alt="" class="empty-img" />
    <p>{{ keyword || category !== '全部' ? '没有找到符合条件的拼团活动' : '暂无拼团活动，敬请期待' }}</p>
    <button v-if="keyword || category !== '全部'" class="btn ghost small" @click="catalog.clearFilters">
      清除筛选
    </button>
  </div>
  <template v-else>
    <div class="grid">
      <ActivityCard v-for="item in visibleActivities" :key="item.activity.id" :item="item" />
    </div>
    <div class="load-more">
      <span class="mut">已显示 {{ visibleActivities.length }} / {{ filteredActivities.length }} 个活动</span>
      <button
        v-if="visibleCount < filteredActivities.length"
        class="btn ghost small"
        @click="visibleCount += 8"
      >
        加载更多
      </button>
    </div>
  </template>

  <h2 class="sec-title">全部商品</h2>
  <p class="sec-sub">精选好物，原价与拼团价一目了然，点击查看详情</p>
  <CardSkeleton v-if="loading && !products.length" :count="4" />
  <div v-else-if="!filteredProducts.length" class="empty">
    <img src="/images/product.webp" alt="" class="empty-img" />
    <p>没有找到符合条件的商品</p>
    <button class="btn ghost small" @click="catalog.clearFilters">清除筛选</button>
  </div>
  <template v-else>
    <div class="grid">
      <ProductCard v-for="p in visibleProducts" :key="p.id" :product="p" />
    </div>
    <div class="load-more">
      <span class="mut">已显示 {{ visibleProducts.length }} / {{ filteredProducts.length }} 件商品</span>
      <button
        v-if="productVisible < filteredProducts.length"
        class="btn ghost small"
        @click="productVisible += 8"
      >
        加载更多
      </button>
    </div>
  </template>
</template>
