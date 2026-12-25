<script setup lang="ts">
import { defineAsyncComponent, ref, watch } from 'vue'
import { ElConfigProvider } from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import { RouterView } from 'vue-router'
import { storeToRefs } from 'pinia'
import AppFooter from '@/components/AppFooter.vue'
import AppHeader from '@/components/AppHeader.vue'
import { useTradeStore } from '@/stores/trade'
import { useUiStore } from '@/stores/ui'

// 全局弹窗异步加载且首次打开才挂载：确认订单/收银台/订单详情的
// Element Plus Dialog/Form/Input 代码不进首屏包，打开时再下对应分包。
const CheckoutDialog = defineAsyncComponent(() => import('@/components/CheckoutDialog.vue'))
const CashierDialog = defineAsyncComponent(() => import('@/components/CashierDialog.vue'))
const OrderDetailDialog = defineAsyncComponent(() => import('@/components/OrderDetailDialog.vue'))
const InfoDialog = defineAsyncComponent(() => import('@/components/InfoDialog.vue'))

const trade = useTradeStore()
const ui = useUiStore()
const { checkout, cashier, orderDetail } = storeToRefs(trade)
const { infoOpen } = storeToRefs(ui)

const checkoutMounted = ref(false)
const cashierMounted = ref(false)
const orderDetailMounted = ref(false)
const infoMounted = ref(false)

watch(
  () => checkout.value.open,
  (open) => {
    if (open) checkoutMounted.value = true
  },
)
watch(
  () => cashier.value.open,
  (open) => {
    if (open) cashierMounted.value = true
  },
)
watch(orderDetail, (detail) => {
  if (detail) orderDetailMounted.value = true
})
watch(infoOpen, (open) => {
  if (open) infoMounted.value = true
})
</script>

<template>
  <ElConfigProvider :locale="zhCn">
    <AppHeader />
    <main class="wrap">
      <RouterView />
    </main>
    <AppFooter />
    <!-- 全局弹窗：状态在 Pinia store 中，组件首次打开时才加载 -->
    <CheckoutDialog v-if="checkoutMounted" />
    <CashierDialog v-if="cashierMounted" />
    <OrderDetailDialog v-if="orderDetailMounted" />
    <InfoDialog v-if="infoMounted" />
  </ElConfigProvider>
</template>
