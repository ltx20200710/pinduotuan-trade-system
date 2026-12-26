<script setup lang="ts">
import { ElDialog } from 'element-plus'
import { storeToRefs } from 'pinia'
import { useRouter } from 'vue-router'
import { useTradeStore } from '@/stores/trade'
import type { PayChannel } from '@/types/api'
import { fmtTime, yuan } from '@/utils/format'
import 'element-plus/es/components/dialog/style/css'

const trade = useTradeStore()
const router = useRouter()
const { cashier } = storeToRefs(trade)

const PAY_METHODS: Array<{
  value: PayChannel
  label: string
  desc: string
  badge: string
  color: string
}> = [
  { value: 'WECHAT', label: '微信支付', desc: '推荐使用微信扫码 / 免密支付', badge: '微', color: '#15803d' },
  { value: 'ALIPAY', label: '支付宝', desc: '使用支付宝账户余额或花呗', badge: '支', color: '#1d4ed8' },
  { value: 'BANK_CARD', label: '银行卡', desc: '储蓄卡 / 信用卡快捷支付', badge: '卡', color: '#18181b' },
]

function toOrders(): void {
  cashier.value.open = false
  void router.push({ name: 'orders' })
}

function continueShopping(): void {
  cashier.value.open = false
  void router.push({ name: 'activities' })
}
</script>

<template>
  <ElDialog
    v-model="cashier.open"
    title="收银台"
    width="min(560px, 94vw)"
    class="pdt-dialog"
    :close-on-click-modal="cashier.state !== 'processing'"
    :close-on-press-escape="cashier.state !== 'processing'"
    :show-close="cashier.state !== 'processing'"
    @close="trade.closeCashier"
  >
    <template v-if="cashier.order">
      <template v-if="cashier.state === 'success'">
        <div class="pay-result">
          <div class="pay-icon ok" aria-hidden="true">
            <svg
              viewBox="0 0 24 24"
              width="28"
              height="28"
              fill="none"
              stroke="currentColor"
              stroke-width="2.4"
              stroke-linecap="round"
              stroke-linejoin="round"
            >
              <path d="m5 12 5 5L20 7" />
            </svg>
          </div>
          <h3>支付成功</h3>
          <p class="mut">
            订单 {{ cashier.order.orderNo }} 已支付
            {{ yuan(cashier.order.payAmount) }}，凑满人数后将尽快发货。
          </p>
        </div>
        <div class="form-actions center">
          <button class="btn" @click="toOrders">查看我的订单</button>
          <button class="btn ghost" @click="continueShopping">继续拼团</button>
        </div>
      </template>

      <template v-else-if="cashier.state === 'failed'">
        <div class="pay-result">
          <div class="pay-icon fail" aria-hidden="true">
            <svg
              viewBox="0 0 24 24"
              width="28"
              height="28"
              fill="none"
              stroke="currentColor"
              stroke-width="2.4"
              stroke-linecap="round"
              stroke-linejoin="round"
            >
              <path d="M12 7v6" />
              <circle cx="12" cy="17" r="0.8" fill="currentColor" stroke="none" />
            </svg>
          </div>
          <h3>支付未完成</h3>
          <p class="mut">{{ cashier.error }}</p>
          <p class="mut">订单 {{ cashier.order.orderNo }} · 应付 {{ yuan(cashier.order.payAmount) }}</p>
        </div>
        <div class="form-actions center">
          <button class="btn" @click="cashier.state = 'idle'">重新支付</button>
          <button class="btn gray" @click="toOrders">稍后支付</button>
        </div>
      </template>

      <template v-else>
        <div class="cashier-amount">
          <span>应付金额</span>
          <b>{{ yuan(cashier.order.payAmount) }}</b>
          <span class="mut">订单号 {{ cashier.order.orderNo }}</span>
          <span v-if="cashier.order.expireAt" class="mut">
            请在 {{ fmtTime(cashier.order.expireAt) }} 前完成支付
          </span>
        </div>
        <h3 class="modal-sub">选择支付方式</h3>
        <div class="pay-methods" role="radiogroup" aria-label="支付方式">
          <label
            v-for="m in PAY_METHODS"
            :key="m.value"
            class="pay-method"
            :class="{ on: cashier.method === m.value }"
          >
            <input
              v-model="cashier.method"
              type="radio"
              :value="m.value"
              :disabled="cashier.state === 'processing'"
            />
            <span class="pay-badge" :style="{ background: m.color }">{{ m.badge }}</span>
            <span class="pay-method-main"
              ><b>{{ m.label }}</b
              ><small>{{ m.desc }}</small></span
            >
            <span class="pay-radio" :class="{ on: cashier.method === m.value }"></span>
          </label>
        </div>
        <button
          class="btn cta cashier-btn"
          :disabled="cashier.state === 'processing'"
          @click="trade.confirmPay"
        >
          <span v-if="cashier.state === 'processing'" class="spinner"></span>
          {{
            cashier.state === 'processing'
              ? '正在处理支付，请勿关闭…'
              : `确认支付 ${yuan(cashier.order.payAmount)}`
          }}
        </button>
        <p class="cashier-safe">支付环境安全加密 · 款项将原路退回至支付账户</p>
      </template>
    </template>
  </ElDialog>
</template>
