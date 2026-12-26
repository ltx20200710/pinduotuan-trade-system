<script setup lang="ts">
import { onMounted } from 'vue'
import { ElInput } from 'element-plus'
import { Search } from '@element-plus/icons-vue'
import { storeToRefs } from 'pinia'
import ActivityCard from '@/components/ActivityCard.vue'
import CardSkeleton from '@/components/CardSkeleton.vue'
import CatalogToolbar from '@/components/CatalogToolbar.vue'
import { useCatalogStore } from '@/stores/catalog'
import 'element-plus/es/components/input/style/css'

const catalog = useCatalogStore()
const {
  loading,
  activities,
  keyword,
  categories,
  category,
  filteredActivities,
  visibleActivities,
  visibleCount,
} = storeToRefs(catalog)

onMounted(() => {
  void catalog.loadCatalog()
})
</script>

<template>
  <h2 class="sec-title">拼团活动</h2>
  <p class="sec-sub">搜索、按分类筛选，点击任意活动查看详情与优惠试算</p>
  <CatalogToolbar :show-categories="false">
    <ElInput
      v-model="keyword"
      class="search-box-el"
      placeholder="搜索商品名称或活动"
      clearable
      :prefix-icon="Search"
      aria-label="搜索活动"
    />
  </CatalogToolbar>
  <div class="cat-row cat-row-page">
    <button
      v-for="c in categories"
      :key="c"
      class="cat-chip"
      :class="{ on: category === c }"
      @click="category = c"
    >
      {{ c }}
    </button>
  </div>
  <CardSkeleton v-if="loading && !activities.length" :count="8" />
  <div v-else-if="!filteredActivities.length" class="empty">
    <img src="/images/product.webp" alt="" class="empty-img" />
    <p>没有找到符合条件的拼团活动，换个关键词试试</p>
    <button class="btn ghost small" @click="catalog.clearFilters">清除筛选</button>
  </div>
  <template v-else>
    <div class="grid">
      <ActivityCard v-for="item in visibleActivities" :key="item.activity.id" :item="item" variant="list" />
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
</template>
