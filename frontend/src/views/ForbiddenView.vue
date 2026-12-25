<script setup lang="ts">
import { ElResult } from 'element-plus'
import { RouterLink, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useUiStore } from '@/stores/ui'
import 'element-plus/es/components/result/style/css'

const router = useRouter()
const auth = useAuthStore()
const ui = useUiStore()

async function switchAccount(): Promise<void> {
  await auth.logout()
  ui.toast('已退出登录')
  void router.push({ name: 'login' })
}
</script>

<template>
  <section class="status-page">
    <div class="status-code">403</div>
    <ElResult
      icon="warning"
      title="暂无访问权限"
      sub-title="管理端仅对管理员账号开放，您当前登录的是普通账号。"
    >
      <template #extra>
        <div class="form-actions center">
          <RouterLink class="btn" :to="{ name: 'home' }">返回首页</RouterLink>
          <button class="btn ghost" @click="switchAccount">切换账号</button>
        </div>
      </template>
    </ElResult>
  </section>
</template>
