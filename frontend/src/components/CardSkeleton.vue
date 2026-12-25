<script setup lang="ts">
import { ElSkeleton, ElSkeletonItem } from 'element-plus'
import 'element-plus/es/components/skeleton/style/css'
import 'element-plus/es/components/skeleton-item/style/css'

withDefaults(defineProps<{ count?: number }>(), { count: 8 })
</script>

<template>
  <div class="grid" aria-label="加载中" aria-busy="true">
    <div v-for="n in count" :key="n" class="card skeleton-card">
      <ElSkeleton animated>
        <template #template>
          <ElSkeletonItem variant="image" class="sk-thumb" />
          <div class="card-body">
            <ElSkeletonItem variant="h3" style="width: 70%" />
            <ElSkeletonItem variant="text" style="width: 90%" />
            <ElSkeletonItem variant="text" style="width: 50%" />
            <ElSkeletonItem variant="button" class="sk-btn-item" />
          </div>
        </template>
      </ElSkeleton>
    </div>
  </div>
</template>
