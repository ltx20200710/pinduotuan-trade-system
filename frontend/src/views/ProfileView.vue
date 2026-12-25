<script setup lang="ts">
import { reactive, ref } from 'vue'
import {
  ElButton,
  ElDescriptions,
  ElDescriptionsItem,
  ElForm,
  ElFormItem,
  ElInput,
  type FormInstance,
  type FormRules,
} from 'element-plus'
import { RouterLink, useRouter } from 'vue-router'
import { storeToRefs } from 'pinia'
import { useAuthStore } from '@/stores/auth'
import { useTradeStore } from '@/stores/trade'
import { useUiStore } from '@/stores/ui'
import { crowdLabel } from '@/utils/catalog'
import { validateNewPassword } from '@/utils/validate'
import 'element-plus/es/components/descriptions/style/css'
import 'element-plus/es/components/descriptions-item/style/css'
import 'element-plus/es/components/form/style/css'
import 'element-plus/es/components/form-item/style/css'
import 'element-plus/es/components/input/style/css'
import 'element-plus/es/components/button/style/css'

const router = useRouter()
const auth = useAuthStore()
const trade = useTradeStore()
const ui = useUiStore()
const { user, isAdmin } = storeToRefs(auth)

const pwdForm = reactive({ oldPassword: '', newPassword: '', confirm: '' })
const pwdBusy = ref(false)
const formRef = ref<FormInstance>()

const rules: FormRules<typeof pwdForm> = {
  oldPassword: [
    {
      validator: (_rule: unknown, value: string, callback: (error?: Error) => void) =>
        callback(value ? undefined : new Error('请输入当前密码')),
      trigger: 'blur',
    },
  ],
  newPassword: [
    {
      validator: (_rule: unknown, value: string, callback: (error?: Error) => void) => {
        const err = validateNewPassword(value ?? '', pwdForm.oldPassword)
        callback(err ? new Error(err) : undefined)
      },
      trigger: 'blur',
    },
  ],
  confirm: [
    {
      validator: (_rule: unknown, value: string, callback: (error?: Error) => void) =>
        callback(value !== pwdForm.newPassword ? new Error('两次输入的新密码不一致') : undefined),
      trigger: 'blur',
    },
  ],
}

async function submitChangePassword(): Promise<void> {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  pwdBusy.value = true
  try {
    await auth.changePassword(pwdForm.oldPassword, pwdForm.newPassword)
    pwdForm.oldPassword = ''
    pwdForm.newPassword = ''
    pwdForm.confirm = ''
    formRef.value?.clearValidate()
    ui.toast('密码已修改，其他设备上的登录已失效')
  } catch (e) {
    ui.showError(e)
  } finally {
    pwdBusy.value = false
  }
}

async function logout(): Promise<void> {
  await auth.logout()
  trade.orderDetail = null
  ui.toast('已退出登录')
  void router.push({ name: 'home' })
}
</script>

<template>
  <template v-if="user">
    <h2 class="sec-title">个人中心</h2>
    <p class="sec-sub">账号信息与安全设置</p>
    <div class="profile-grid">
      <section class="panel">
        <h3>账号信息</h3>
        <ElDescriptions :column="1" class="profile-desc">
          <ElDescriptionsItem label="用户名">{{ user.username }}</ElDescriptionsItem>
          <ElDescriptionsItem label="昵称">{{ user.nickname || user.username }}</ElDescriptionsItem>
          <ElDescriptionsItem label="人群标签">{{ crowdLabel(user.crowdTag) }}</ElDescriptionsItem>
          <ElDescriptionsItem label="账号角色">{{ isAdmin ? '管理员' : '普通用户' }}</ElDescriptionsItem>
        </ElDescriptions>
        <div class="form-actions">
          <RouterLink class="btn ghost small" :to="{ name: 'orders' }">我的订单</RouterLink>
          <button class="btn gray small" @click="logout">退出登录</button>
        </div>
        <p class="mut profile-note">
          退出登录后，当前登录凭证将立即失效；修改密码后，其他设备上的登录也会失效。
        </p>
      </section>
      <section class="panel">
        <h3>修改密码</h3>
        <ElForm
          ref="formRef"
          :model="pwdForm"
          :rules="rules"
          label-position="top"
          class="pdt-form"
          @submit.prevent="submitChangePassword"
        >
          <ElFormItem label="当前密码" prop="oldPassword">
            <ElInput
              v-model="pwdForm.oldPassword"
              type="password"
              show-password
              placeholder="请输入当前密码"
              autocomplete="current-password"
            />
          </ElFormItem>
          <ElFormItem label="新密码" prop="newPassword">
            <ElInput
              v-model="pwdForm.newPassword"
              type="password"
              show-password
              placeholder="8–72 位"
              autocomplete="new-password"
            />
          </ElFormItem>
          <ElFormItem label="确认新密码" prop="confirm">
            <ElInput
              v-model="pwdForm.confirm"
              type="password"
              show-password
              placeholder="请再次输入新密码"
              autocomplete="new-password"
            />
          </ElFormItem>
          <div class="form-actions">
            <ElButton type="primary" native-type="submit" class="pdt-primary-btn" :loading="pwdBusy">
              {{ pwdBusy ? '提交中…' : '确认修改密码' }}
            </ElButton>
          </div>
        </ElForm>
      </section>
    </div>
  </template>
</template>
