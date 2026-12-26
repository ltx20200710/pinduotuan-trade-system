<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { ElAlert, ElAvatar, ElBreadcrumb, ElBreadcrumbItem, ElSkeleton } from 'element-plus'
import { RouterLink, useRouter } from 'vue-router'
import { storeToRefs } from 'pinia'
import { api } from '@/api'
import type { TrialResult } from '@/types/api'
import { useAuthStore } from '@/stores/auth'
import { useCatalogStore } from '@/stores/catalog'
import { useTradeStore } from '@/stores/trade'
import { useUiStore } from '@/stores/ui'
import { useNow } from '@/composables/useNow'
import {
  activityEnded,
  avatarList,
  availableOf,
  categoryOf,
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
import { fmtTime, yuan } from '@/utils/format'
import NotFoundView from './NotFoundView.vue'
import 'element-plus/es/components/alert/style/css'
import 'element-plus/es/components/avatar/style/css'
import 'element-plus/es/components/breadcrumb/style/css'
import 'element-plus/es/components/breadcrumb-item/style/css'
import 'element-plus/es/components/skeleton/style/css'

const props = defineProps<{ kind: 'activity' | 'product'; id: number }>()

const router = useRouter()
const auth = useAuthStore()
const catalog = useCatalogStore()
const trade = useTradeStore()
const ui = useUiStore()
const { user } = storeToRefs(auth)
const now = useNow()

const detailItem = computed(() => {
  if (props.kind === 'activity') {
    return catalog.activities.find((i) => i.activity.id === props.id) ?? null
  }
  return catalog.activityOfProduct(props.id) ?? null
})
const detailProduct = computed(() =>
  props.kind === 'product' && !detailItem.value ? catalog.productOf(props.id) : null,
)
const productView = computed(() => detailItem.value?.product ?? detailProduct.value)
const missing = computed(
  () => catalog.loaded && !catalog.loading && !detailItem.value && !detailProduct.value,
)
const ended = computed(() => activityEnded(detailItem.value?.activity, now.value))
const soldOut = computed(() => isSoldOut(detailItem.value))

const qty = ref(1)
const trial = ref<TrialResult | null>(null)
const trialErr = ref('')
const trialLoading = ref(false)

async function runTrial(): Promise<void> {
  if (!detailItem.value) return
  if (!user.value) {
    trial.value = null
    trialErr.value = '登录后可查看您的专属优惠试算（新人 / VIP 规则按人群生效）'
    return
  }
  trialLoading.value = true
  try {
    trial.value = await api.trade.trial(detailItem.value.activity.id, qty.value)
    trialErr.value = ''
  } catch (e) {
    trial.value = null
    trialErr.value = e instanceof Error ? e.message : '试算失败，请重试'
  } finally {
    trialLoading.value = false
  }
}

async function changeQty(delta: number): Promise<void> {
  const max = Math.max(1, Math.min(99, availableOf(detailItem.value) ?? 99))
  qty.value = Math.max(1, Math.min(max, qty.value + delta))
  await runTrial()
}

function startCheckout(): void {
  if (!detailItem.value) return
  if (!user.value) {
    ui.toast('请先登录再下单', 'err')
    void router.push({ name: 'login', query: { redirect: `/activity/${props.id}` } })
    return
  }
  if (ended.value) {
    ui.toast('该活动已结束', 'err')
    return
  }
  if (soldOut.value) {
    ui.toast('该商品已售罄', 'err')
    return
  }
  trade.openCheckout(detailItem.value, qty.value, trial.value)
}

watch(
  () => [props.kind, props.id] as const,
  () => {
    qty.value = 1
    trial.value = null
    trialErr.value = ''
    void runTrial()
  },
)
watch(user, () => {
  void runTrial()
})
watch(detailItem, (item, prev) => {
  if (item && !prev) void runTrial()
})
watch(
  () => detailItem.value?.activity.title ?? productView.value?.name,
  (name) => {
    document.title = name ? `${name} · 拼多团` : '商品详情 · 拼多团'
  },
  { immediate: true },
)

onMounted(async () => {
  if (!catalog.activities.length && !catalog.products.length) {
    await catalog.loadCatalog()
  }
  await runTrial()
})
</script>

<template>
  <NotFoundView v-if="missing" />
  <template v-else>
    <ElBreadcrumb class="crumb" separator="/">
      <ElBreadcrumbItem :to="{ name: 'home' }">首页</ElBreadcrumbItem>
      <ElBreadcrumbItem :to="{ name: 'activities' }">拼团活动</ElBreadcrumbItem>
      <ElBreadcrumbItem>{{ detailItem?.activity.title ?? productView?.name }}</ElBreadcrumbItem>
    </ElBreadcrumb>
    <section class="detail-layout">
      <div class="detail-media">
        <img
          loading="lazy"
          decoding="async"
          :src="imageOf(productView)"
          :alt="productView?.name ?? ''"
          @error="onImgError($event, productView)"
        />
        <span v-if="detailItem" class="tag">{{ detailItem.activity.targetSize }} 人团</span>
        <span v-if="detailItem && stockTip(detailItem)" class="tag tag-stock">
          {{ stockTip(detailItem) }}
        </span>
      </div>
      <div class="detail-main">
        <span class="cat-pill">{{ categoryOf(productView) }}</span>
        <h2 class="detail-title">{{ detailItem?.activity.title ?? productView?.name }}</h2>
        <p class="detail-desc">{{ productView?.name }} · {{ productView?.description }}</p>

        <template v-if="detailItem">
          <div class="detail-price">
            <span class="price big">
              <small>拼团价 ¥</small>{{ (detailItem.activity.groupPrice / 100).toFixed(2) }}
            </span>
            <span class="orig">{{ yuan(productView?.originalPrice) }}</span>
            <span v-if="(productView?.originalPrice ?? 0) > detailItem.activity.groupPrice" class="save">
              直降 {{ yuan((productView?.originalPrice ?? 0) - detailItem.activity.groupPrice) }}
            </span>
            <span class="countdown">{{ countdownText(detailItem.activity, now) }}</span>
          </div>
          <div class="kv">
            <span>适用人群</span><span class="v">{{ crowdLabel(detailItem.activity.crowdTag) }}</span>
          </div>
          <div class="kv">
            <span>优惠规则</span><span class="v">{{ discountLabel(detailItem.activity) }}</span>
          </div>
          <div class="kv">
            <span>库存</span>
            <span class="v">
              可用 {{ availableOf(detailItem) ?? '—' }} 件
              <span v-if="stockTip(detailItem)" class="stock-warn">（{{ stockTip(detailItem) }}）</span>
            </span>
          </div>
          <div class="kv">
            <span>已拼件数</span><span class="v">{{ soldOf(detailItem) }} 件</span>
          </div>
          <div v-if="detailItem.activity.endTime" class="kv">
            <span>活动截止</span><span class="v">{{ fmtTime(detailItem.activity.endTime) }}</span>
          </div>

          <div class="group-box">
            <div class="group-head">
              <div class="avatars">
                <ElAvatar
                  v-for="(c, i) in avatarList(detailItem.activity)"
                  :key="i"
                  :size="30"
                  :style="{ background: c }"
                  class="avatar-el"
                >
                  <svg viewBox="0 0 24 24" width="15" height="15" fill="#fff" aria-hidden="true">
                    <circle cx="12" cy="8" r="4" />
                    <path d="M4 21c0-4 3.6-6.5 8-6.5s8 2.5 8 6.5Z" />
                  </svg>
                </ElAvatar>
                <span v-if="detailItem.activity.joinedCount > 5" class="avatar avatar-more">
                  +{{ detailItem.activity.joinedCount - 5 }}
                </span>
                <span v-if="!detailItem.activity.joinedCount" class="avatar avatar-empty">?</span>
              </div>
              <span>
                {{
                  detailItem.activity.joinedCount >= detailItem.activity.targetSize
                    ? '已凑满成团人数，继续参团享拼团价'
                    : `已参团 ${detailItem.activity.joinedCount}/${detailItem.activity.targetSize} 人，还差 ${detailItem.activity.targetSize - detailItem.activity.joinedCount} 人成团`
                }}
              </span>
            </div>
            <div class="progress"><i :style="{ width: progress(detailItem.activity) + '%' }"></i></div>
            <div class="meta">
              <span>拼团进度 {{ progress(detailItem.activity) }}%</span>
              <span class="badge" :class="ended ? 'b-gray' : 'b-green'">
                {{ ended ? '活动已结束' : '拼团进行中' }}
              </span>
            </div>
          </div>

          <div class="kv qty-row">
            <span>购买数量</span>
            <span class="qty">
              <button aria-label="减少数量" @click="changeQty(-1)">−</button><b>{{ qty }}</b>
              <button aria-label="增加数量" @click="changeQty(1)">＋</button>
            </span>
          </div>
          <div v-if="trialLoading" class="trial-box">
            <ElSkeleton :rows="2" animated />
          </div>
          <template v-else-if="trial">
            <div class="kv">
              <span>商品原价</span><span class="v">{{ yuan(trial.originalAmount) }}</span>
            </div>
            <div class="kv">
              <span>优惠金额</span>
              <span class="v" style="color: var(--red)">-{{ yuan(trial.discountAmount) }}</span>
            </div>
            <div class="kv total">
              <span>应付金额</span><span class="v">{{ yuan(trial.payAmount) }}</span>
            </div>
            <div v-if="trial.trace.length" class="trace">
              <h4>优惠试算明细</h4>
              <ul>
                <li v-for="(line, i) in trial.trace" :key="i">{{ line }}</li>
              </ul>
            </div>
          </template>
          <ElAlert
            v-else-if="trialErr"
            class="trial-alert"
            :title="trialErr"
            type="warning"
            :closable="false"
            show-icon
          />

          <div class="form-actions detail-actions">
            <button class="btn cta big-btn" :disabled="soldOut || ended" @click="startCheckout">
              {{ soldOut ? '已售罄' : ended ? '活动已结束' : user ? '立即开团 / 参团' : '登录后下单' }}
            </button>
            <RouterLink class="btn gray" :to="{ name: 'activities' }">继续逛逛</RouterLink>
          </div>
          <ul class="rule-list">
            <li>凑满 {{ detailItem.activity.targetSize }} 人即成团，成团后尽快发货</li>
            <li>下单后请在支付截止前完成支付，超时自动关闭并释放库存</li>
            <li>已支付订单可在「我的订单」申请退款，款项原路退回</li>
          </ul>
        </template>

        <template v-else-if="productView">
          <div class="detail-price">
            <span class="price big">
              <small>¥</small>{{ ((productView.originalPrice || 0) / 100).toFixed(2) }}
            </span>
            <span class="badge" :class="productView.status === 'ON_SALE' ? 'b-green' : 'b-gray'">
              {{ productView.status === 'ON_SALE' ? '在售' : '已下架' }}
            </span>
          </div>
          <div class="empty detail-empty">
            <p>该商品暂未开启拼团活动，看看其他热门拼团吧</p>
            <RouterLink class="btn small" :to="{ name: 'activities' }">去看拼团活动</RouterLink>
          </div>
        </template>
      </div>
    </section>
  </template>
</template>
