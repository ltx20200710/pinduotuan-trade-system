import { ref } from 'vue'
import { defineStore } from 'pinia'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError } from '@/api/http'
import 'element-plus/es/components/message/style/css'
import 'element-plus/es/components/message-box/style/css'

/**
 * 全局 UI store：消息提示（Element Plus ElMessage）、二次确认（ElMessageBox）、
 * 页脚信息弹窗。组件统一经此 store 触发，不各自拼提示逻辑。
 */

export type ToastType = 'ok' | 'err'

export interface InfoPage {
  title: string
  lines: string[]
}

const INFO_PAGES: Record<string, InfoPage> = {
  rules: {
    title: '拼团规则',
    lines: [
      '选择心仪商品，点击「去开团 / 参团」即可参与拼团，凑满目标人数即成团。',
      '下单后库存将被锁定，请在支付截止时间前完成支付，超时订单将自动关闭并释放库存。',
      '新人专享、VIP 专享等活动按账号人群生效，优惠金额在下单前可通过价格试算查看明细。',
      '成团后订单进入发货流程；未成团或已取消的订单，款项将原路退回。',
    ],
  },
  refund: {
    title: '退款说明',
    lines: [
      '已支付订单可在「我的订单」中申请退款。',
      '退款审核通过后，款项将原路退回至支付账户，到账时间以支付渠道为准。',
      '拼团订单退款后将退出本次拼团，库存同步释放。',
    ],
  },
  shipping: {
    title: '配送说明',
    lines: [
      '成团后我们将尽快安排发货，物流信息可在订单详情中查看。',
      '下单时请填写准确的收货人、手机号与地址，以免影响配送。',
      '如需修改收货信息，请在发货前联系客服处理。',
    ],
  },
  service: {
    title: '联系客服',
    lines: [
      '客服热线：400-800-2026（工作日 9:00–18:00）',
      '客服邮箱：service@pinduotuan.example',
      '也可在订单详情页查看订单状态与处理进度。',
    ],
  },
  privacy: {
    title: '隐私政策',
    lines: [
      '我们仅收集完成交易与配送所必需的信息，如账号、订单与收货信息。',
      '未经您的同意，我们不会将个人信息提供给无关第三方。',
      '您可随时退出登录，登录凭证将从本机清除。',
    ],
  },
  about: {
    title: '关于拼多团',
    lines: [
      '拼多团是一家专注多人拼团的购物平台，主张「拼着买，更便宜」。',
      '通过开团、参团汇聚需求，让每一位用户都能享受到更实惠的拼团价。',
      '正品保障、极速退款、成团发货、售后无忧，是我们对每一单的承诺。',
    ],
  },
}

export interface ConfirmOptions {
  title: string
  message: string
  confirmText?: string
  danger?: boolean
}

export const useUiStore = defineStore('ui', () => {
  const infoOpen = ref(false)
  const infoPage = ref<InfoPage>(INFO_PAGES.about as InfoPage)

  function toast(msg: string, type: ToastType = 'ok'): void {
    ElMessage({
      message: msg,
      type: type === 'ok' ? 'success' : 'error',
      duration: 3400,
      offset: 76,
      showClose: true,
      customClass: 'pdt-message',
    })
  }

  /** 错误提示低调带排查编号（链路 ID 前 8 位），客服/日志可凭此定位，不外露内部信息。 */
  function showError(e: unknown): void {
    if (e instanceof ApiError) {
      const rid = e.requestId ? `（排查编号 ${e.requestId.slice(0, 8)}）` : ''
      toast(e.message + rid, 'err')
    } else if (e instanceof Error) {
      toast(e.message || '操作失败，请重试', 'err')
    } else {
      toast('操作失败，请重试', 'err')
    }
  }

  /** 二次确认：用户确认返回 true，取消/关闭返回 false（不抛错）。 */
  async function confirm(options: ConfirmOptions): Promise<boolean> {
    try {
      await ElMessageBox.confirm(options.message, options.title, {
        confirmButtonText: options.confirmText ?? '确认',
        cancelButtonText: '再想想',
        type: options.danger ? 'warning' : 'info',
        customClass: 'pdt-confirm',
        confirmButtonClass: options.danger ? 'el-button--danger' : '',
        closeOnClickModal: false,
      })
      return true
    } catch {
      return false
    }
  }

  function openInfo(key: string): void {
    infoPage.value = INFO_PAGES[key] ?? (INFO_PAGES.about as InfoPage)
    infoOpen.value = true
  }

  return { infoOpen, infoPage, toast, showError, confirm, openInfo }
})
