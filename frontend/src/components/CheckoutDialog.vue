<script setup lang="ts">
import { reactive, ref } from 'vue'
import {
  ElButton,
  ElDialog,
  ElForm,
  ElFormItem,
  ElInput,
  type FormInstance,
  type FormRules,
} from 'element-plus'
import { storeToRefs } from 'pinia'
import { useTradeStore, type Receiver } from '@/stores/trade'
import { crowdLabel, imageOf, onImgError } from '@/utils/catalog'
import { yuan } from '@/utils/format'
import { validateReceiverAddress, validateReceiverName, validateReceiverPhone } from '@/utils/validate'
import 'element-plus/es/components/dialog/style/css'
import 'element-plus/es/components/form/style/css'
import 'element-plus/es/components/form-item/style/css'
import 'element-plus/es/components/input/style/css'
import 'element-plus/es/components/button/style/css'

const trade = useTradeStore()
const { checkout } = storeToRefs(trade)

const receiver = reactive<Receiver>({ receiverName: '', receiverPhone: '', receiverAddress: '' })
const formRef = ref<FormInstance>()

function ruleValidator(check: (v: string) => string | null) {
  return (_rule: unknown, value: string, callback: (error?: Error) => void): void => {
    const err = check(value ?? '')
    callback(err ? new Error(err) : undefined)
  }
}

const rules: FormRules<Receiver> = {
  receiverName: [{ validator: ruleValidator(validateReceiverName), trigger: 'blur' }],
  receiverPhone: [{ validator: ruleValidator(validateReceiverPhone), trigger: 'blur' }],
  receiverAddress: [{ validator: ruleValidator(validateReceiverAddress), trigger: 'blur' }],
}

async function submit(): Promise<void> {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  await trade.placeOrder({ ...receiver })
}
</script>

<template>
  <ElDialog
    v-model="checkout.open"
    title="确认订单"
    width="min(560px, 94vw)"
    class="pdt-dialog"
    destroy-on-close
  >
    <template v-if="checkout.item">
      <div class="checkout-product">
        <img
          loading="lazy"
          decoding="async"
          :src="imageOf(checkout.item.product)"
          :alt="checkout.item.product?.name ?? checkout.item.activity.title"
          @error="onImgError($event, checkout.item.product)"
        />
        <div>
          <b>{{ checkout.item.activity.title }}</b>
          <p class="mut">
            {{ checkout.item.product?.name }} × {{ checkout.qty }} ·
            {{ crowdLabel(checkout.item.activity.crowdTag) }}
          </p>
          <span class="price">
            <small>拼团价 ¥</small>{{ (checkout.item.activity.groupPrice / 100).toFixed(2) }}
          </span>
        </div>
      </div>
      <template v-if="checkout.trial">
        <div class="kv">
          <span>商品原价</span><span class="v">{{ yuan(checkout.trial.originalAmount) }}</span>
        </div>
        <div class="kv">
          <span>优惠金额</span>
          <span class="v" style="color: var(--red)">-{{ yuan(checkout.trial.discountAmount) }}</span>
        </div>
        <div class="kv total">
          <span>应付金额</span><span class="v">{{ yuan(checkout.trial.payAmount) }}</span>
        </div>
      </template>
      <h3 class="modal-sub">收货信息</h3>
      <ElForm
        ref="formRef"
        :model="receiver"
        :rules="rules"
        label-position="top"
        class="pdt-form"
        @submit.prevent="submit"
      >
        <ElFormItem label="收货人姓名" prop="receiverName">
          <ElInput v-model="receiver.receiverName" placeholder="请填写收货人姓名" autocomplete="name" />
        </ElFormItem>
        <ElFormItem label="手机号" prop="receiverPhone">
          <ElInput
            v-model="receiver.receiverPhone"
            placeholder="请填写 11 位手机号"
            inputmode="numeric"
            maxlength="11"
            autocomplete="tel"
          />
        </ElFormItem>
        <ElFormItem label="收货地址" prop="receiverAddress">
          <ElInput
            v-model="receiver.receiverAddress"
            type="textarea"
            :rows="2"
            placeholder="省 / 市 / 区 / 街道 / 门牌号"
            autocomplete="street-address"
          />
        </ElFormItem>
        <div class="form-actions" style="margin-top: 8px">
          <ElButton
            type="primary"
            native-type="submit"
            class="pdt-primary-btn"
            style="flex: 1"
            :loading="checkout.ordering"
          >
            {{ checkout.ordering ? '提交中…' : '提交订单' }}
          </ElButton>
          <ElButton @click="checkout.open = false">返回修改</ElButton>
        </div>
      </ElForm>
    </template>
  </ElDialog>
</template>
