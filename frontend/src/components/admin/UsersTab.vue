<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElButton, ElTable, ElTableColumn, ElTag } from 'element-plus'
import { storeToRefs } from 'pinia'
import type { AdminUser } from '@/types/api'
import { useAdminStore } from '@/stores/admin'
import { useAuthStore } from '@/stores/auth'
import { crowdLabel } from '@/utils/catalog'
import { tableRow } from '@/utils/table'
import AdminPagination from './AdminPagination.vue'
import 'element-plus/es/components/button/style/css'
import 'element-plus/es/components/table/style/css'
import 'element-plus/es/components/table-column/style/css'
import 'element-plus/es/components/tag/style/css'

const asUser = tableRow<AdminUser>

const admin = useAdminStore()
const auth = useAuthStore()
const { users } = storeToRefs(admin)
const { user: currentUser } = storeToRefs(auth)

const page = ref(1)
const pageSize = 10
const pagedUsers = computed(() => users.value.slice((page.value - 1) * pageSize, page.value * pageSize))
</script>

<template>
  <section class="panel">
    <h3>用户管理（{{ users.length }}）</h3>
    <p class="mut" style="margin-bottom: 12px">
      禁用后该账号将立即退出登录且无法再次登录；启用后需重新登录。
    </p>
    <ElTable :data="pagedUsers" class="admin-table" empty-text="暂无用户">
      <ElTableColumn prop="id" label="ID" width="64" />
      <ElTableColumn prop="username" label="用户名" min-width="140" />
      <ElTableColumn label="昵称" min-width="140">
        <template #default="{ row }">{{ asUser(row).nickname || '—' }}</template>
      </ElTableColumn>
      <ElTableColumn label="角色" width="110">
        <template #default="{ row }">
          {{ asUser(row).role === 'ADMIN' ? '管理员' : '普通用户' }}
        </template>
      </ElTableColumn>
      <ElTableColumn label="人群" width="110">
        <template #default="{ row }">{{ crowdLabel(asUser(row).crowdTag) }}</template>
      </ElTableColumn>
      <ElTableColumn label="状态" width="100">
        <template #default="{ row }">
          <ElTag :type="asUser(row).status === 'DISABLED' ? 'danger' : 'success'">
            {{ asUser(row).status === 'DISABLED' ? '已禁用' : '正常' }}
          </ElTag>
        </template>
      </ElTableColumn>
      <ElTableColumn label="操作" width="130" fixed="right">
        <template #default="{ row }">
          <ElTag v-if="asUser(row).id === currentUser?.userId" type="primary">当前账号</ElTag>
          <ElButton
            v-else-if="asUser(row).status !== 'DISABLED'"
            size="small"
            type="danger"
            plain
            @click="admin.toggleUserDisabled(asUser(row))"
          >
            禁用
          </ElButton>
          <ElButton v-else size="small" @click="admin.toggleUserDisabled(asUser(row))">启用</ElButton>
        </template>
      </ElTableColumn>
    </ElTable>
    <AdminPagination v-model="page" :total="users.length" :page-size="pageSize" />
  </section>
</template>
