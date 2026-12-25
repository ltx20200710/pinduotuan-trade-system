<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElTable, ElTableColumn, ElTag } from 'element-plus'
import { storeToRefs } from 'pinia'
import type { Order } from '@/types/api'
import { useAdminStore } from '@/stores/admin'
import { useCatalogStore } from '@/stores/catalog'
import { groupBadge, statusBadge } from '@/utils/catalog'
import { fmtTime, yuan } from '@/utils/format'
import { tableRow } from '@/utils/table'
import AdminPagination from './AdminPagination.vue'
import 'element-plus/es/components/table/style/css'
import 'element-plus/es/components/table-column/style/css'
import 'element-plus/es/components/tag/style/css'

const asOrder = tableRow<Order>

const admin = useAdminStore()
const catalog = useCatalogStore()
const { orders } = storeToRefs(admin)

const page = ref(1)
const pageSize = 10
const pagedOrders = computed(() => orders.value.slice((page.value - 1) * pageSize, page.value * pageSize))

function tagType(badge: string): 'success' | 'warning' | 'danger' | 'info' | 'primary' {
  if (badge === 'b-green') return 'success'
  if (badge === 'b-orange') return 'warning'
  if (badge === 'b-red') return 'danger'
  if (badge === 'b-blue' || badge === 'b-purple') return 'primary'
  return 'info'
}
</script>

<template>
  <section class="panel">
    <h3>全部订单（{{ orders.length }}）</h3>
    <ElTable :data="pagedOrders" class="admin-table" empty-text="暂无订单">
      <ElTableColumn prop="orderNo" label="订单号" min-width="180" />
      <ElTableColumn prop="userId" label="用户" width="80" />
      <ElTableColumn label="商品" min-width="160">
        <template #default="{ row }">{{ catalog.productName(asOrder(row).productId) }}</template>
      </ElTableColumn>
      <ElTableColumn prop="quantity" label="数量" width="70" />
      <ElTableColumn label="实付" width="110">
        <template #default="{ row }">{{ yuan(asOrder(row).payAmount) }}</template>
      </ElTableColumn>
      <ElTableColumn label="状态" width="110">
        <template #default="{ row }">
          <ElTag :type="tagType(statusBadge(asOrder(row).status)[1])">{{
            statusBadge(asOrder(row).status)[0]
          }}</ElTag>
        </template>
      </ElTableColumn>
      <ElTableColumn label="拼团" width="110">
        <template #default="{ row }">
          <ElTag :type="tagType(groupBadge(asOrder(row).groupStatus)[1])">
            {{ groupBadge(asOrder(row).groupStatus)[0] }}
          </ElTag>
        </template>
      </ElTableColumn>
      <ElTableColumn label="下单时间" width="170">
        <template #default="{ row }">{{ fmtTime(asOrder(row).createdAt) }}</template>
      </ElTableColumn>
    </ElTable>
    <AdminPagination v-model="page" :total="orders.length" :page-size="pageSize" />
  </section>
</template>
