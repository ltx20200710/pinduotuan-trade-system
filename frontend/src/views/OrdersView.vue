<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { ElSkeleton } from 'element-plus'
import { RouterLink } from 'vue-router'
import { storeToRefs } from 'pinia'
import { api } from '@/api'
import type { Order } from '@/types/api'
import { useCatalogStore } from '@/stores/catalog'
import { useTradeStore } from '@/stores/trade'
import { useUiStore } from '@/stores/ui'
import { groupBadge, imageOf, onImgError, statusBadge } from '@/utils/catalog'
import { fmtTime, maskPhone, yuan } from '@/utils/format'
import 'element-plus/es/components/skeleton/style/css'

const catalog = useCatalogStore()
const trade = useTradeStore()
const ui = useUiStore()
const { ordersRevision } = storeToRefs(trade)

const orders = ref<Order[]>([])
const loading = ref(false)

async function loadMyOrders(): Promise<void> {
  loading.value = true
  try {
    orders.value = (await api.trade.myOrders()) ?? []
  } catch (e) {
    ui.showError(e)
  } finally {
    loading.value = false
  }
}

watch(ordersRevision, () => {
  void loadMyOrders()
})

onMounted(() => {
  if (!catalog.products.length) void catalog.loadCatalog()
  void loadMyOrders()
})
</script>

<template>
  <h2 class="sec-title">我的订单</h2>
  <p class="sec-sub">待支付订单请尽快完成支付，已支付订单可申请退款</p>
  <div v-if="loading && !orders.length" aria-busy="true">
    <div v-for="n in 3" :key="n" class="order-card">
      <ElSkeleton :rows="3" animated />
    </div>
  </div>
  <div v-else-if="!orders.length" class="empty">
    <img src="/images/product.webp" alt="" class="empty-img" />
    <p>暂无订单，去拼一单吧</p>
    <RouterLink class="btn small" :to="{ name: 'activities' }">去拼团</RouterLink>
  </div>
  <div v-for="o in orders" :key="o.orderNo" class="order-card">
    <div class="order-head">
      <img
        class="order-thumb"
        loading="lazy"
        decoding="async"
        :src="imageOf(catalog.productOf(o.productId))"
        :alt="catalog.productName(o.productId)"
        @error="onImgError($event, catalog.productOf(o.productId))"
      />
      <div class="order-head-main">
        <span class="order-no">
          {{ catalog.productName(o.productId) }} <span class="mut">× {{ o.quantity }}</span>
        </span>
        <span class="mut">订单号 {{ o.orderNo }}</span>
      </div>
      <span class="order-badges">
        <span class="badge" :class="statusBadge(o.status)[1]">{{ statusBadge(o.status)[0] }}</span>
        <span class="badge" :class="groupBadge(o.groupStatus)[1]">{{ groupBadge(o.groupStatus)[0] }}</span>
      </span>
    </div>
    <div class="kv">
      <span>商品原价 / 优惠</span>
      <span class="v">{{ yuan(o.originalAmount) }} / -{{ yuan(o.discountAmount) }}</span>
    </div>
    <div class="kv total">
      <span>实付金额</span><span class="v">{{ yuan(o.payAmount) }}</span>
    </div>
    <div class="kv">
      <span>下单时间</span><span>{{ fmtTime(o.createdAt) }}</span>
    </div>
    <div v-if="o.expireAt && (o.status === 'LOCKED' || o.status === 'PAY_FAILED')" class="kv">
      <span>支付截止</span><span class="stock-warn">{{ fmtTime(o.expireAt) }}</span>
    </div>
    <div v-if="o.receiverName" class="kv">
      <span>收货信息</span>
      <span>{{ o.receiverName }} {{ maskPhone(o.receiverPhone) }} {{ o.receiverAddress || '' }}</span>
    </div>
    <div class="form-actions">
      <button v-if="o.status === 'LOCKED'" class="btn small" @click="trade.openCashier(o)">去支付</button>
      <button v-if="o.status === 'PAY_FAILED'" class="btn small" @click="trade.openCashier(o)">
        重新支付
      </button>
      <button
        v-if="o.status === 'LOCKED' || o.status === 'PAY_FAILED'"
        class="btn gray small"
        @click="trade.cancelOrder(o)"
      >
        取消订单
      </button>
      <button v-if="o.status === 'PAID'" class="btn ghost small" @click="trade.refundOrder(o)">
        申请退款
      </button>
      <button class="btn gray small" @click="trade.openOrderDetail(o.orderNo)">订单详情</button>
    </div>
  </div>
</template>
