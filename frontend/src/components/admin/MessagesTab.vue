<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElButton, ElTable, ElTableColumn, ElTag } from 'element-plus'
import { storeToRefs } from 'pinia'
import type { DeadLetter, LocalMessage } from '@/types/api'
import { useAdminStore } from '@/stores/admin'
import { fmtTime } from '@/utils/format'
import { tableRow } from '@/utils/table'
import AdminPagination from './AdminPagination.vue'
import 'element-plus/es/components/button/style/css'
import 'element-plus/es/components/table/style/css'
import 'element-plus/es/components/table-column/style/css'
import 'element-plus/es/components/tag/style/css'

const asMessage = tableRow<LocalMessage>
const asDeadLetter = tableRow<DeadLetter>

const admin = useAdminStore()
const { messages, deadLetters } = storeToRefs(admin)

const page = ref(1)
const deadPage = ref(1)
const pageSize = 10
const pagedMessages = computed(() => messages.value.slice((page.value - 1) * pageSize, page.value * pageSize))
const pagedDeadLetters = computed(() =>
  deadLetters.value.slice((deadPage.value - 1) * pageSize, deadPage.value * pageSize),
)
</script>

<template>
  <section class="panel">
    <h3>
      本地消息（{{ messages.length }}）
      <ElButton
        type="primary"
        size="small"
        class="pdt-primary-btn"
        style="float: right"
        @click="admin.dispatchMessages"
      >
        立即投递
      </ElButton>
    </h3>
    <ElTable :data="pagedMessages" class="admin-table" empty-text="暂无消息">
      <ElTableColumn prop="messageId" label="消息 ID" min-width="180" show-overflow-tooltip />
      <ElTableColumn prop="topic" label="主题" min-width="140" />
      <ElTableColumn prop="bizKey" label="业务键" min-width="160" show-overflow-tooltip />
      <ElTableColumn label="状态" width="110">
        <template #default="{ row }">
          <ElTag type="primary">{{ asMessage(row).status }}</ElTag>
        </template>
      </ElTableColumn>
      <ElTableColumn prop="retryCount" label="重试" width="70" />
      <ElTableColumn label="创建时间" width="170">
        <template #default="{ row }">{{ fmtTime(asMessage(row).createdAt) }}</template>
      </ElTableColumn>
      <ElTableColumn prop="payload" label="内容" min-width="200" show-overflow-tooltip />
    </ElTable>
    <AdminPagination v-model="page" :total="messages.length" :page-size="pageSize" />
  </section>

  <section class="panel">
    <h3>死信队列（{{ deadLetters.length }}）</h3>
    <ElTable :data="pagedDeadLetters" class="admin-table" empty-text="暂无死信，消息投递正常">
      <ElTableColumn prop="messageId" label="消息 ID" min-width="180" show-overflow-tooltip />
      <ElTableColumn prop="topic" label="主题" min-width="140" />
      <ElTableColumn prop="reason" label="原因" min-width="160" show-overflow-tooltip />
      <ElTableColumn label="创建时间" width="170">
        <template #default="{ row }">{{ fmtTime(asDeadLetter(row).createdAt) }}</template>
      </ElTableColumn>
      <ElTableColumn prop="payload" label="内容" min-width="200" show-overflow-tooltip />
      <ElTableColumn label="操作" width="100" fixed="right">
        <template #default="{ row }">
          <ElButton size="small" @click="admin.replayDead(asDeadLetter(row))">重放</ElButton>
        </template>
      </ElTableColumn>
    </ElTable>
    <AdminPagination v-model="deadPage" :total="deadLetters.length" :page-size="pageSize" />
  </section>
</template>
