<script setup lang="ts">
import { ElButton, ElDialog } from 'element-plus'
import { storeToRefs } from 'pinia'
import { useUiStore } from '@/stores/ui'
import 'element-plus/es/components/dialog/style/css'
import 'element-plus/es/components/button/style/css'

const ui = useUiStore()
const { infoOpen, infoPage } = storeToRefs(ui)
</script>

<template>
  <ElDialog v-model="infoOpen" :title="infoPage.title" width="min(480px, 94vw)" class="pdt-dialog">
    <p v-for="(line, i) in infoPage.lines" :key="i" class="info-line">{{ line }}</p>
    <template #footer>
      <ElButton type="primary" class="pdt-primary-btn" @click="infoOpen = false">知道了</ElButton>
    </template>
  </ElDialog>
</template>
