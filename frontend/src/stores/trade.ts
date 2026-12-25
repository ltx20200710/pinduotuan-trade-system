import { reactive, ref } from 'vue'
import { defineStore } from 'pinia'
import { api } from '@/api'
import type { ActivityItem, Order, OrderDetail, PayChannel, TrialResult } from '@/types/api'
import { newRequestId, sleep, yuan } from '@/utils/format'
import { useCatalogStore } from './catalog'
import { useUiStore } from './ui'

export type CashierState = 'idle' | 'processing' | 'success' | 'failed'

export interface Receiver {
  receiverName: string
  receiverPhone: string
  receiverAddress: string
}

/**
 * 交易 store：确认订单（收货信息）→ 锁单 → 收银台 → 订单详情弹窗的跨页面状态。
 * 弹窗组件挂在 App 壳层，详情页 / 订单页都能打开同一套收银台与订单详情。
 */
export const useTradeStore = defineStore('trade', () => {
  const ui = useUiStore()
  const catalog = useCatalogStore()

  /** 订单数据版本：支付/取消/退款后自增，订单页监听后刷新列表。 */
  const ordersRevision = ref(0)

  // ===== 确认订单 =====
  const checkout = reactive<{
    open: boolean
    item: ActivityItem | null
    qty: number
    trial: TrialResult | null
    ordering: boolean
  }>({ open: false, item: null, qty: 1, trial: null, ordering: false })

  function openCheckout(item: ActivityItem, qty: number, trial: TrialResult | null): void {
    checkout.item = item
    checkout.qty = qty
    checkout.trial = trial
    checkout.open = true
  }

  async function placeOrder(receiver: Receiver): Promise<void> {
    if (!checkout.item) return
    checkout.ordering = true
    try {
      const order = await api.trade.createOrder({
        activityId: checkout.item.activity.id,
        quantity: checkout.qty,
        requestId: newRequestId(),
        receiverName: receiver.receiverName.trim(),
        receiverPhone: receiver.receiverPhone.trim(),
        receiverAddress: receiver.receiverAddress.trim(),
      })
      checkout.open = false
      ui.toast('下单成功，库存已锁定，请尽快支付')
      void catalog.loadCatalog()
      openCashier(order)
    } catch (e) {
      ui.showError(e)
    } finally {
      checkout.ordering = false
    }
  }

  // ===== 收银台 =====
  const cashier = reactive<{
    open: boolean
    order: Order | null
    method: PayChannel
    state: CashierState
    error: string
  }>({ open: false, order: null, method: 'WECHAT', state: 'idle', error: '' })

  function openCashier(order: Order): void {
    cashier.order = order
    cashier.method = 'WECHAT'
    cashier.state = 'idle'
    cashier.error = ''
    cashier.open = true
  }

  function closeCashier(): void {
    if (cashier.state === 'processing') return
    cashier.open = false
  }

  async function confirmPay(): Promise<void> {
    const order = cashier.order
    if (!order || cashier.state === 'processing') return
    cashier.state = 'processing'
    cashier.error = ''
    try {
      const [updated] = await Promise.all([api.trade.pay(order.orderNo, true, cashier.method), sleep(700)])
      cashier.order = updated ?? order
      if (cashier.order.status === 'PAY_FAILED') {
        cashier.state = 'failed'
        cashier.error = '支付未完成，款项未扣除，请重新支付或更换支付方式。'
      } else {
        cashier.state = 'success'
        ui.toast('支付成功')
      }
    } catch (e) {
      cashier.state = 'failed'
      cashier.error = e instanceof Error ? e.message : '支付未完成，款项未扣除，请重新支付。'
    } finally {
      void catalog.loadCatalog()
      ordersRevision.value += 1
      if (orderDetail.value?.order.orderNo === order.orderNo) {
        void openOrderDetail(order.orderNo)
      }
    }
  }

  // ===== 订单详情弹窗 =====
  const orderDetail = ref<OrderDetail | null>(null)

  async function openOrderDetail(orderNo: string): Promise<void> {
    try {
      orderDetail.value = await api.trade.orderDetail(orderNo)
    } catch (e) {
      ui.showError(e)
    }
  }

  function refreshAfterOrderChange(orderNo: string): void {
    void catalog.loadCatalog()
    ordersRevision.value += 1
    if (orderDetail.value?.order.orderNo === orderNo) void openOrderDetail(orderNo)
  }

  async function cancelOrder(order: Order): Promise<void> {
    const ok = await ui.confirm({
      title: '取消订单',
      message: `确认取消订单 ${order.orderNo} 吗？取消后锁定的库存将被释放。`,
      confirmText: '确认取消',
      danger: true,
    })
    if (!ok) return
    try {
      await api.trade.cancelOrder(order.orderNo)
      ui.toast('订单已取消')
      refreshAfterOrderChange(order.orderNo)
    } catch (e) {
      ui.showError(e)
    }
  }

  async function refundOrder(order: Order): Promise<void> {
    const ok = await ui.confirm({
      title: '申请退款',
      message: `确认对订单 ${order.orderNo} 申请退款吗？退款金额 ${yuan(order.payAmount)} 将原路退回。`,
      confirmText: '确认退款',
    })
    if (!ok) return
    try {
      await api.trade.refund(order.orderNo)
      ui.toast('退款申请已提交')
      refreshAfterOrderChange(order.orderNo)
    } catch (e) {
      ui.showError(e)
    }
  }

  return {
    ordersRevision,
    checkout,
    openCheckout,
    placeOrder,
    cashier,
    openCashier,
    closeCashier,
    confirmPay,
    orderDetail,
    openOrderDetail,
    cancelOrder,
    refundOrder,
  }
})
