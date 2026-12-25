<script setup lang="ts">
import { ElOption, ElSelect } from 'element-plus'
import { storeToRefs } from 'pinia'
import { useCatalogStore, type SortBy } from '@/stores/catalog'
import 'element-plus/es/components/select/style/css'
import 'element-plus/es/components/option/style/css'

withDefaults(defineProps<{ showCategories?: boolean }>(), { showCategories: true })

const catalog = useCatalogStore()
const { categories, category, sortBy } = storeToRefs(catalog)

const SORT_OPTIONS: Array<{ value: SortBy; label: string }> = [
  { value: 'default', label: '综合推荐' },
  { value: 'priceAsc', label: '价格从低到高' },
  { value: 'priceDesc', label: '价格从高到低' },
  { value: 'sales', label: '已拼件数优先' },
  { value: 'stock', label: '库存优先' },
]
</script>

<template>
  <div class="toolbar">
    <div v-if="showCategories" class="cat-row">
      <button
        v-for="c in categories"
        :key="c"
        class="cat-chip"
        :class="{ on: category === c }"
        @click="category = c"
      >
        {{ c }}
      </button>
    </div>
    <slot />
    <div class="toolbar-right">
      <label class="sort-label">
        排序
        <ElSelect v-model="sortBy" class="sort-select" aria-label="排序方式">
          <ElOption v-for="o in SORT_OPTIONS" :key="o.value" :value="o.value" :label="o.label" />
        </ElSelect>
      </label>
    </div>
  </div>
</template>
