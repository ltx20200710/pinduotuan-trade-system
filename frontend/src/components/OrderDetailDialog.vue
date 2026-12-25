<script setup lang="ts">
import { computed } from 'vue'
import { ElDialog, ElTimeline, ElTimelineItem } from 'element-plus'
import { storeToRefs } from 'pinia'
import { useCatalogStore } from '@/stores/catalog'
import { useTradeStore } from '@/stores/trade'
import type { Order } from '@/types/api'
import { eventLabel, groupBadge, imageOf, onImgError, statusBadge } from '@/utils/catalog'
import { fmtTime, maskPhone, yuan } from '@/utils/format'
import 'element-plus/es/components/dialog/style/css'
import 'element-plus/es/components/timeline/style/css'
import 'element-plus/es/components/timeline-item/style/css'

const trade = useTradeStore()
const catalog = useCatalogStore()
const { orderDetail } = storeToRefs(trade)

const open = computed({
  get: () => !!orderDetail.value,
  set: (v: boolean) => {
    if (!v) orderDetail.value = null
  },
})

function pay(order: Order): void {
  orderDetail.value = null
  trade.openCashier(order)
}
</script>

<template>
  <ElDialog v-model="open" title="订单详情" width="min(560px, 94vw)" class="pdt-dialog">
    <template v-if="orderDetail">
      <div class="checkout-product">
        <img
          loading="lazy"
          decoding="async"
          :src="imageOf(catalog.productOf(orderDetail.order.productId))"
          :alt="catalog.productName(orderDetail.order.productId)"
          @error="onImgError($event, catalog.productOf(orderDetail.order.productId))"
        />
        <div>
          <b>{{ catalog.productName(orderDetail.order.productId) }} × {{ orderDetail.order.quantity }}</b>
          <p class="mut">订单号 {{ orderDetail.order.orderNo }}</p>
          <span class="badge" :class="statusBadge(orderDetail.order.status)[1]">
            {{ statusBadge(orderDetail.order.status)[0] }}
          </span>
          <span class="badge" :class="groupBadge(orderDetail.order.groupStatus)[1]" style="margin-left: 6px">
            {{ groupBadge(orderDetail.order.groupStatus)[0] }}
          </span>
        </div>
      </div>
      <div class="kv">
        <span>商品原价 / 优惠</span>
        <span class="v">
          {{ yuan(orderDetail.order.originalAmount) }} / -{{ yuan(orderDetail.order.discountAmount) }}
        </span>
      </div>
      <div class="kv total">
        <span>实付金额</span><span class="v">{{ yuan(orderDetail.order.payAmount) }}</span>
      </div>
      <div class="kv">
        <span>下单时间</span><span>{{ fmtTime(orderDetail.order.createdAt) }}</span>
      </div>
      <div v-if="orderDetail.order.expireAt" class="kv">
        <span>支付截止</span><span>{{ fmtTime(orderDetail.order.expireAt) }}</span>
      </div>
      <div v-if="orderDetail.order.receiverName" class="kv">
        <span>收货信息</span>
        <span>
          {{ orderDetail.order.receiverName }} {{ maskPhone(orderDetail.order.receiverPhone) }}
          {{ orderDetail.order.receiverAddress || '' }}
        </span>
      </div>
      <h3 class="modal-sub">订单动态</h3>
      <ElTimeline v-if="orderDetail.events.length" class="order-timeline">
        <ElTimelineItem
          v-for="(ev, i) in orderDetail.events"
          :key="ev.id ?? i"
          :timestamp="fmtTime(ev.createdAt)"
          placement="top"
          color="#e02e24"
        >
          <b>{{ eventLabel(ev.eventType) }}</b>
          <p class="mut">{{ ev.detail }}</p>
        </ElTimelineItem>
      </ElTimeline>
      <p v-else class="mut" style="padding: 10px 0">暂无订单动态</p>
      <div class="form-actions" style="margin-top: 18px">
        <button
          v-if="orderDetail.order.status === 'LOCKED'"
          class="btn small"
          @click="pay(orderDetail.order)"
        >
          去支付
        </button>
        <button
          v-if="orderDetail.order.status === 'PAY_FAILED'"
          class="btn small"
          @click="pay(orderDetail.order)"
        >
          重新支付
        </button>
        <button
          v-if="orderDetail.order.status === 'LOCKED' || orderDetail.order.status === 'PAY_FAILED'"
          class="btn gray small"
          @click="trade.cancelOrder(orderDetail.order)"
        >
          取消订单
        </button>
        <button
          v-if="orderDetail.order.status === 'PAID'"
          class="btn ghost small"
          @click="trade.refundOrder(orderDetail.order)"
        >
          申请退款
        </button>
        <button class="btn gray small" @click="orderDetail = null">关闭</button>
      </div>
    </template>
  </ElDialog>
</template>
