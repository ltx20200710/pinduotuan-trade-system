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
      <span class="hero-badge">限时拼团 · 新人专享价</span>
      <h1>拼着买，更便宜！<br />开团参团，立享拼团价</h1>
      <p>新人专享、VIP 特惠、满人成团 —— 优惠规则透明试算，下单前先看清每一分钱。</p>
      <div class="hero-actions">
        <button class="btn white" @click="router.push({ name: 'activities' })">去拼团</button>
        <button class="btn hero-ghost" @click="ui.openInfo('rules')">拼团规则</button>
      </div>
      <div class="hero-stats">
        <span
          ><b>{{ stats.productCount }}</b> 在售商品</span
        >
        <span
          ><b>{{ stats.activityCount }}</b> 进行中活动</span
        >
        <span
          ><b>{{ stats.joinedTotal }}</b> 人已参团</span
        >
      </div>
    </div>
    <div class="hero-visual">
      <img src="/images/hero.svg" alt="拼多团精选好物" />
    </div>
  </section>

  <section class="trust-bar" aria-label="服务保障">
    <span><i class="trust-ic">保</i>正品保障</span>
    <span><i class="trust-ic">退</i>极速退款</span>
    <span><i class="trust-ic">团</i>成团发货</span>
    <span><i class="trust-ic">服</i>售后无忧</span>
  </section>

  <CatalogToolbar />

  <h2 class="sec-title">热门拼团</h2>
  <p class="sec-sub">已参团人数实时更新，凑满目标人数即成团</p>
  <CardSkeleton v-if="loading && !activities.length" :count="8" />
  <div v-else-if="!filteredActivities.length" class="empty">
    <img src="/images/product.svg" alt="" class="empty-img" />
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
    <img src="/images/product.svg" alt="" class="empty-img" />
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
