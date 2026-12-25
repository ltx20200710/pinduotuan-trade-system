<script setup lang="ts">
import { reactive, watch } from 'vue'
import { ElButton, ElForm, ElFormItem, ElInput, ElInputNumber } from 'element-plus'
import { storeToRefs } from 'pinia'
import { useAdminStore } from '@/stores/admin'
import 'element-plus/es/components/button/style/css'
import 'element-plus/es/components/form/style/css'
import 'element-plus/es/components/form-item/style/css'
import 'element-plus/es/components/input/style/css'
import 'element-plus/es/components/input-number/style/css'

const admin = useAdminStore()
const { rateLimit } = storeToRefs(admin)

const form = reactive({ threshold: 100, windowSeconds: 60, blacklistText: '' })

watch(
  rateLimit,
  (v) => {
    if (!v) return
    form.threshold = v.threshold
    form.windowSeconds = v.windowSeconds
    form.blacklistText = (v.blacklist ?? []).join('\n')
  },
  { immediate: true },
)

const CHANNEL_LABEL: Record<string, string> = {
  'redis-pubsub': 'Redis Pub/Sub',
  'local-event-bus': '本地事件总线',
  local: '本地通道',
}

async function save(): Promise<void> {
  const blacklist = form.blacklistText
    .split(/[\n,，]/)
    .map((s) => s.trim())
    .filter(Boolean)
  await admin.saveRateLimit({
    threshold: form.threshold,
    windowSeconds: form.windowSeconds,
    blacklist,
  })
}
</script>

<template>
  <section class="panel">
    <h3>
      限流配置
      <span class="mut">
        配置版本 {{ rateLimit?.version ?? '—' }} · 下发通道
        {{ rateLimit ? (CHANNEL_LABEL[rateLimit.channel] ?? rateLimit.channel) : '—' }}
      </span>
    </h3>
    <ElForm label-position="top" class="pdt-form" @submit.prevent="save">
      <div class="form-grid">
        <ElFormItem label="窗口内阈值（次）">
          <ElInputNumber v-model="form.threshold" :min="1" controls-position="right" />
        </ElFormItem>
        <ElFormItem label="窗口（秒）">
          <ElInputNumber v-model="form.windowSeconds" :min="1" controls-position="right" />
        </ElFormItem>
        <ElFormItem label="黑名单（每行一个用户 ID / 标识）" style="grid-column: span 2">
          <ElInput
            v-model="form.blacklistText"
            type="textarea"
            :rows="4"
            placeholder="每行填写一个用户标识"
          />
        </ElFormItem>
      </div>
      <div class="form-actions">
        <ElButton type="primary" native-type="submit" class="pdt-primary-btn"> 保存并下发配置 </ElButton>
      </div>
    </ElForm>
  </section>
</template>
