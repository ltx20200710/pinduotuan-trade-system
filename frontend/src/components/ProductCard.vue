<script setup lang="ts">
import { useRouter } from 'vue-router'
import type { Product } from '@/types/api'
import { categoryOf, imageOf, onImgError } from '@/utils/catalog'
import { useCatalogStore } from '@/stores/catalog'

const props = defineProps<{ product: Product }>()

const router = useRouter()
const catalog = useCatalogStore()

function openProduct(): void {
  const item = catalog.activityOfProduct(props.product.id)
  if (item) {
    void router.push({ name: 'activity-detail', params: { id: item.activity.id } })
  } else {
    void router.push({ name: 'product-detail', params: { id: props.product.id } })
  }
}
</script>

<template>
  <article
    class="card"
    tabindex="0"
    role="link"
    :aria-label="product.name"
    @click="openProduct"
    @keydown.enter="openProduct"
    @keydown.space.prevent="openProduct"
  >
    <div class="thumb">
      <img
        :src="imageOf(product)"
        :alt="product.name"
        loading="lazy"
        decoding="async"
        @error="onImgError($event, product)"
      />
      <span class="tag tag-cat">{{ categoryOf(product) }}</span>
    </div>
    <div class="card-body">
      <h3>{{ product.name }}</h3>
      <p class="desc">{{ product.description }}</p>
      <div class="price-row">
        <span class="price"><small>¥</small>{{ (product.originalPrice / 100).toFixed(2) }}</span>
        <span class="badge" :class="product.status === 'ON_SALE' ? 'b-green' : 'b-gray'">
          {{ product.status === 'ON_SALE' ? '在售' : '已下架' }}
        </span>
      </div>
      <button class="btn ghost" @click.stop="openProduct">查看详情</button>
    </div>
  </article>
</template>
