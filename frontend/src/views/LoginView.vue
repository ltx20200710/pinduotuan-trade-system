<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElButton, ElForm, ElFormItem, ElInput, type FormInstance, type FormRules } from 'element-plus'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useCatalogStore } from '@/stores/catalog'
import { useUiStore } from '@/stores/ui'
import { validateNickname, validatePassword, validateUsername, type AuthMode } from '@/utils/validate'
import 'element-plus/es/components/form/style/css'
import 'element-plus/es/components/form-item/style/css'
import 'element-plus/es/components/input/style/css'
import 'element-plus/es/components/button/style/css'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const catalog = useCatalogStore()
const ui = useUiStore()

const authMode = ref<AuthMode>('login')
const form = reactive({ username: '', password: '', confirm: '', nickname: '' })
const busy = ref(false)
const formRef = ref<FormInstance>()

// 体验账号一键填充（仅填入表单，不在页面展示密码）
const EXPERIENCE = {
  user: { username: 'user', password: 'user123', label: '普通用户' },
  vip: { username: 'vip', password: 'user123', label: 'VIP 用户' },
  admin: { username: 'admin', password: 'admin123', label: '管理员' },
} as const

function fillExperience(key: keyof typeof EXPERIENCE): void {
  const acc = EXPERIENCE[key]
  authMode.value = 'login'
  form.username = acc.username
  form.password = acc.password
  form.confirm = ''
  form.nickname = ''
  formRef.value?.clearValidate()
  ui.toast(`已填入${acc.label}体验账号，点击登录即可`)
}

function ruleValidator(check: (v: string) => string | null) {
  return (_rule: unknown, value: string, callback: (error?: Error) => void): void => {
    const err = check(value ?? '')
    callback(err ? new Error(err) : undefined)
  }
}

const rules: FormRules<typeof form> = {
  username: [{ validator: ruleValidator((v) => validateUsername(v, authMode.value)), trigger: 'blur' }],
  nickname: [{ validator: ruleValidator(validateNickname), trigger: 'blur' }],
  password: [{ validator: ruleValidator((v) => validatePassword(v, authMode.value)), trigger: 'blur' }],
  confirm: [
    {
      validator: (_rule: unknown, value: string, callback: (error?: Error) => void) => {
        callback(
          authMode.value === 'register' && value !== form.password
            ? new Error('两次输入的密码不一致')
            : undefined,
        )
      },
      trigger: 'blur',
    },
  ],
}

function switchAuth(mode: AuthMode): void {
  authMode.value = mode
  formRef.value?.clearValidate()
}

async function submit(): Promise<void> {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  busy.value = true
  try {
    const data =
      authMode.value === 'login'
        ? await auth.login({ username: form.username.trim(), password: form.password })
        : await auth.register({
            username: form.username.trim(),
            password: form.password,
            nickname: form.nickname.trim(),
          })
    ui.toast(`欢迎，${data.nickname || data.username}！`)
    void catalog.loadCatalog()
    const redirect = route.query.redirect
    if (typeof redirect === 'string' && redirect.startsWith('/')) {
      void router.push(redirect)
    } else {
      void router.push({ name: auth.isAdmin ? 'admin' : 'home' })
    }
  } catch (e) {
    ui.showError(e)
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div class="auth-layout">
    <section class="auth-brand">
      <img src="/images/hero-editorial.webp" alt="拼多团精选好物" />
      <div class="auth-brand-copy">
        <h2>多人成团，好物直降</h2>
        <p>新人专享团价 · VIP 特惠 · 满人成团发货</p>
        <div class="auth-points">
          <span class="auth-point">
            <svg
              viewBox="0 0 24 24"
              width="14"
              height="14"
              fill="none"
              stroke="currentColor"
              stroke-width="2.2"
              stroke-linecap="round"
              stroke-linejoin="round"
              aria-hidden="true"
            >
              <path d="m5 12 5 5L20 7" />
            </svg>
            正品保障
          </span>
          <span class="auth-point">
            <svg
              viewBox="0 0 24 24"
              width="14"
              height="14"
              fill="none"
              stroke="currentColor"
              stroke-width="2.2"
              stroke-linecap="round"
              stroke-linejoin="round"
              aria-hidden="true"
            >
              <path d="m5 12 5 5L20 7" />
            </svg>
            极速退款
          </span>
          <span class="auth-point">
            <svg
              viewBox="0 0 24 24"
              width="14"
              height="14"
              fill="none"
              stroke="currentColor"
              stroke-width="2.2"
              stroke-linecap="round"
              stroke-linejoin="round"
              aria-hidden="true"
            >
              <path d="m5 12 5 5L20 7" />
            </svg>
            售后无忧
          </span>
        </div>
      </div>
    </section>
    <section class="auth-box">
      <div class="auth-tabs" role="tablist" aria-label="登录或注册">
        <button :class="{ on: authMode === 'login' }" @click="switchAuth('login')">登录</button>
        <button :class="{ on: authMode === 'register' }" @click="switchAuth('register')">注册</button>
      </div>
      <p class="sub">{{ authMode === 'login' ? '登录后参与拼团，享受专属优惠' : '注册即享新人专享团价' }}</p>
      <ElForm
        ref="formRef"
        :model="form"
        :rules="rules"
        label-position="top"
        class="pdt-form"
        @submit.prevent="submit"
      >
        <ElFormItem label="用户名" prop="username">
          <ElInput v-model="form.username" placeholder="请输入用户名" autocomplete="username" />
        </ElFormItem>
        <ElFormItem v-if="authMode === 'register'" label="昵称" prop="nickname">
          <ElInput v-model="form.nickname" placeholder="请输入昵称（选填）" />
        </ElFormItem>
        <ElFormItem label="密码" prop="password">
          <ElInput
            v-model="form.password"
            type="password"
            show-password
            placeholder="请输入密码"
            :autocomplete="authMode === 'login' ? 'current-password' : 'new-password'"
          />
        </ElFormItem>
        <ElFormItem v-if="authMode === 'register'" label="确认密码" prop="confirm">
          <ElInput
            v-model="form.confirm"
            type="password"
            show-password
            placeholder="请再次输入密码"
            autocomplete="new-password"
          />
        </ElFormItem>
        <ElButton type="primary" native-type="submit" class="pdt-primary-btn auth-submit" :loading="busy">
          {{ busy ? '处理中…' : authMode === 'login' ? '登 录' : '注 册' }}
        </ElButton>
      </ElForm>
      <p class="switch">
        <template v-if="authMode === 'login'">
          还没有账号？<button class="text-link" @click="switchAuth('register')">立即注册</button>
        </template>
        <template v-else>
          已有账号？<button class="text-link" @click="switchAuth('login')">去登录</button>
        </template>
      </p>
      <div class="experience">
        <span class="experience-title">体验账号（一键填充）</span>
        <div class="experience-btns">
          <button class="btn ghost small" @click="fillExperience('user')">普通用户</button>
          <button class="btn ghost small" @click="fillExperience('vip')">VIP 用户</button>
          <button class="btn ghost small" @click="fillExperience('admin')">管理员</button>
        </div>
      </div>
    </section>
  </div>
</template>
