<script setup lang="ts">
import { ElPagination } from 'element-plus'
import 'element-plus/es/components/pagination/style/css'

defineProps<{ total: number; pageSize?: number }>()
const page = defineModel<number>({ required: true })
</script>

<template>
  <div v-if="total > (pageSize ?? 10)" class="admin-pagination">
    <ElPagination
      v-model:current-page="page"
      :total="total"
      :page-size="pageSize ?? 10"
      layout="total, prev, pager, next"
      background
    />
  </div>
</template>
