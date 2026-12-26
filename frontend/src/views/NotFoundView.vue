<script setup lang="ts">
import { ElResult } from 'element-plus'
import { RouterLink } from 'vue-router'
import 'element-plus/es/components/result/style/css'
</script>

<template>
  <section class="status-page">
    <img src="/images/product.webp" alt="" class="empty-img big" />
    <div class="status-code">404</div>
    <ElResult icon="error" title="页面不存在" sub-title="您访问的页面可能已下架或链接有误。">
      <template #extra>
        <div class="form-actions center">
          <RouterLink class="btn" :to="{ name: 'home' }">返回首页</RouterLink>
          <RouterLink class="btn ghost" :to="{ name: 'activities' }">去看拼团</RouterLink>
        </div>
      </template>
    </ElResult>
  </section>
</template>
