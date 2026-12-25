<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import type { ActivityItem } from '@/types/api'
import {
  activityEnded,
  availableOf,
  countdownText,
  crowdLabel,
  discountLabel,
  imageOf,
  isSoldOut,
  onImgError,
  progress,
  soldOf,
  stockTip,
} from '@/utils/catalog'
import { yuan } from '@/utils/format'
import { useNow } from '@/composables/useNow'

const props = withDefaults(defineProps<{ item: ActivityItem; variant?: 'home' | 'list' }>(), {
  variant: 'home',
})

const router = useRouter()
const now = useNow()

const ended = computed(() => activityEnded(props.item.activity, now.value))
const soldOut = computed(() => isSoldOut(props.item))
const disabled = computed(() => soldOut.value || ended.value)
const buttonText = computed(() => {
  if (soldOut.value) return '已售罄'
  if (ended.value) return '活动已结束'
  return props.variant === 'home' ? '去开团 / 参团' : '查看详情 · 下单'
})
const saveAmount = computed(() => {
  const original = props.item.product?.originalPrice ?? 0
  return original > props.item.activity.groupPrice ? original - props.item.activity.groupPrice : 0
})

function openDetail(): void {
  void router.push({ name: 'activity-detail', params: { id: props.item.activity.id } })
}
</script>

<template>
  <article
    class="card"
    tabindex="0"
    role="link"
    :aria-label="item.activity.title"
    @click="openDetail"
    @keydown.enter="openDetail"
    @keydown.space.prevent="openDetail"
  >
    <div class="thumb">
      <img
        :src="imageOf(item.product)"
        :alt="item.product?.name ?? item.activity.title"
        loading="lazy"
        decoding="async"
        @error="onImgError($event, item.product)"
      />
      <span class="tag">{{
        variant === 'home' ? `${item.activity.targetSize} 人团` : crowdLabel(item.activity.crowdTag)
      }}</span>
      <span v-if="stockTip(item)" class="tag tag-stock">{{ stockTip(item) }}</span>
      <span class="tag tag-time">{{ countdownText(item.activity, now) }}</span>
    </div>
    <div class="card-body">
      <h3>{{ item.activity.title }}</h3>
      <p class="desc">
        <template v-if="variant === 'home'">{{ item.product?.name }} · </template
        >{{ item.product?.description }}
      </p>
      <div v-if="variant === 'home'" class="meta">
        <span class="save">{{ crowdLabel(item.activity.crowdTag) }}</span>
        <span>{{ discountLabel(item.activity) }}</span>
      </div>
      <div v-else class="meta">
        <span>{{ discountLabel(item.activity) }}</span>
        <span>库存 {{ availableOf(item) ?? '—' }} 件</span>
      </div>
      <div class="progress"><i :style="{ width: progress(item.activity) + '%' }"></i></div>
      <div class="meta">
        <span>
          已参团 {{ item.activity.joinedCount }}/{{ item.activity.targetSize }} 人<template
            v-if="variant === 'list'"
          >
            · 已拼 {{ soldOf(item) }} 件</template
          >
        </span>
        <span v-if="variant === 'home'">已拼 {{ soldOf(item) }} 件</span>
        <span v-else class="badge" :class="ended ? 'b-gray' : 'b-green'">{{
          ended ? '已结束' : '进行中'
        }}</span>
      </div>
      <div class="price-row">
        <span class="price">
          <small>{{ variant === 'home' ? '拼团价 ¥' : '¥' }}</small>{{
            (item.activity.groupPrice / 100).toFixed(2)
          }}
        </span>
        <span class="orig">{{ yuan(item.product?.originalPrice) }}</span>
        <span v-if="variant === 'list' && saveAmount" class="save">省 {{ yuan(saveAmount) }}</span>
      </div>
      <button class="btn" :disabled="disabled" @click.stop="openDetail">{{ buttonText }}</button>
    </div>
  </article>
</template>
