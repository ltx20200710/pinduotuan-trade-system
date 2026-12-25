<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElTable, ElTableColumn } from 'element-plus'
import { storeToRefs } from 'pinia'
import type { Stock } from '@/types/api'
import { useAdminStore } from '@/stores/admin'
import { useCatalogStore } from '@/stores/catalog'
import { tableRow } from '@/utils/table'
import AdminPagination from './AdminPagination.vue'
import 'element-plus/es/components/table/style/css'
import 'element-plus/es/components/table-column/style/css'

const asStock = tableRow<Stock>

const admin = useAdminStore()
const catalog = useCatalogStore()
const { stock } = storeToRefs(admin)
const { activities } = storeToRefs(catalog)

const page = ref(1)
const pageSize = 10
const pagedStock = computed(() => stock.value.slice((page.value - 1) * pageSize, page.value * pageSize))

function activityTitle(activityId: number): string {
  return activities.value.find((i) => i.activity.id === activityId)?.activity.title ?? `活动 #${activityId}`
}
</script>

<template>
  <section class="panel">
    <h3>库存总览</h3>
    <ElTable :data="pagedStock" class="admin-table" empty-text="暂无库存数据">
      <ElTableColumn label="活动" min-width="220">
        <template #default="{ row }">{{ activityTitle(asStock(row).activityId) }}</template>
      </ElTableColumn>
      <ElTableColumn prop="totalStock" label="总库存" width="100" />
      <ElTableColumn prop="availableStock" label="可用" width="100" />
      <ElTableColumn prop="lockedStock" label="锁定" width="100" />
      <ElTableColumn prop="soldStock" label="已售" width="100" />
    </ElTable>
    <AdminPagination v-model="page" :total="stock.length" :page-size="pageSize" />
  </section>
</template>
