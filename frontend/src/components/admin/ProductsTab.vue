<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import {
  ElButton,
  ElForm,
  ElFormItem,
  ElInput,
  ElInputNumber,
  ElOption,
  ElSelect,
  ElTable,
  ElTableColumn,
  ElTag,
  type FormInstance,
  type FormRules,
} from 'element-plus'
import { storeToRefs } from 'pinia'
import type { Product, ProductStatus } from '@/types/api'
import { useAdminStore } from '@/stores/admin'
import { useCatalogStore } from '@/stores/catalog'
import { useUiStore } from '@/stores/ui'
import { categoryOf, CATEGORY_ORDER, imageOf, localImageOf, onImgError } from '@/utils/catalog'
import { toCents, yuan } from '@/utils/format'
import { isSafeImageUrl } from '@/utils/validate'
import { tableRow } from '@/utils/table'
import AdminPagination from './AdminPagination.vue'
import 'element-plus/es/components/button/style/css'
import 'element-plus/es/components/form/style/css'
import 'element-plus/es/components/form-item/style/css'
import 'element-plus/es/components/input/style/css'
import 'element-plus/es/components/input-number/style/css'
import 'element-plus/es/components/select/style/css'
import 'element-plus/es/components/option/style/css'
import 'element-plus/es/components/table/style/css'
import 'element-plus/es/components/table-column/style/css'
import 'element-plus/es/components/tag/style/css'

const asProduct = tableRow<Product>

const admin = useAdminStore()
const catalog = useCatalogStore()
const ui = useUiStore()
const { products } = storeToRefs(catalog)

const LOCAL_IMAGES = [
  'headphone',
  'keyboard',
  'cup',
  'chair',
  'watch',
  'backpack',
  'lamp',
  'kettle',
  'shoes',
  'skincare',
  'toy',
  'food',
  'product',
].map((n) => `/images/${n}.webp`)

interface ProductForm {
  id: number | null
  name: string
  description: string
  category: string
  imageUrl: string
  priceYuan: number | null
  status: ProductStatus
}

function blankForm(): ProductForm {
  return {
    id: null,
    name: '',
    description: '',
    category: '数码',
    imageUrl: '',
    priceYuan: null,
    status: 'ON_SALE',
  }
}

const form = reactive<ProductForm>(blankForm())
const formRef = ref<FormInstance>()

const rules: FormRules<ProductForm> = {
  name: [{ required: true, message: '请填写商品名称', trigger: 'blur' }],
  priceYuan: [
    {
      validator: (_rule: unknown, value: number | null, callback: (error?: Error) => void) =>
        callback(value != null && value > 0 ? undefined : new Error('请填写正确的商品原价')),
      trigger: 'blur',
    },
  ],
  imageUrl: [
    {
      validator: (_rule: unknown, value: string, callback: (error?: Error) => void) =>
        callback(isSafeImageUrl(value ?? '') ? undefined : new Error('商品图仅允许站内图片或 https 外链')),
      trigger: 'change',
    },
  ],
}

function editProduct(p: Product): void {
  Object.assign(form, {
    id: p.id,
    name: p.name,
    description: p.description ?? '',
    category: categoryOf(p),
    imageUrl: p.imageUrl ?? '',
    priceYuan: p.originalPrice / 100,
    status: p.status,
  })
  window.scrollTo({ top: 0 })
}

function resetForm(): void {
  Object.assign(form, blankForm())
  formRef.value?.clearValidate()
}

async function saveProduct(): Promise<void> {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  if (!isSafeImageUrl(form.imageUrl)) {
    ui.toast('商品图仅允许站内图片或 https 外链', 'err')
    return
  }
  const ok = await admin.saveProduct(form.id, {
    name: form.name.trim(),
    description: form.description,
    category: form.category,
    imageUrl: form.imageUrl || localImageOf({ name: form.name, category: form.category }),
    originalPrice: toCents(form.priceYuan),
    status: form.status,
  })
  if (ok) resetForm()
}

const page = ref(1)
const pageSize = 10
const pagedProducts = computed(() => products.value.slice((page.value - 1) * pageSize, page.value * pageSize))
</script>

<template>
  <section class="panel">
    <h3>{{ form.id ? `编辑商品 #${form.id}` : '新增商品' }}</h3>
    <ElForm
      ref="formRef"
      :model="form"
      :rules="rules"
      label-position="top"
      class="pdt-form"
      @submit.prevent="saveProduct"
    >
      <div class="form-grid">
        <ElFormItem label="商品名称" prop="name">
          <ElInput v-model="form.name" placeholder="如：无线降噪耳机" />
        </ElFormItem>
        <ElFormItem label="商品分类" prop="category">
          <ElSelect v-model="form.category">
            <ElOption v-for="c in CATEGORY_ORDER" :key="c" :value="c" :label="c" />
          </ElSelect>
        </ElFormItem>
        <ElFormItem label="原价（元）" prop="priceYuan">
          <ElInputNumber
            v-model="form.priceYuan"
            :min="0"
            :precision="2"
            :step="1"
            controls-position="right"
            placeholder="599.00"
          />
        </ElFormItem>
        <ElFormItem label="状态" prop="status">
          <ElSelect v-model="form.status">
            <ElOption value="ON_SALE" label="在售" />
            <ElOption value="OFF_SALE" label="下架" />
          </ElSelect>
        </ElFormItem>
        <ElFormItem label="商品图" prop="imageUrl">
          <ElSelect v-model="form.imageUrl">
            <ElOption value="" label="按名称自动匹配" />
            <ElOption v-for="img in LOCAL_IMAGES" :key="img" :value="img" :label="img" />
          </ElSelect>
        </ElFormItem>
        <ElFormItem label="描述" prop="description" style="grid-column: span 2">
          <ElInput v-model="form.description" placeholder="商品卖点描述" />
        </ElFormItem>
      </div>
      <div class="form-actions">
        <img
          class="form-preview"
          loading="lazy"
          :src="form.imageUrl || localImageOf({ name: form.name, category: form.category })"
          alt="商品图预览"
        />
        <ElButton type="primary" native-type="submit" class="pdt-primary-btn">
          {{ form.id ? '保存修改' : '创建商品' }}
        </ElButton>
        <ElButton v-if="form.id" @click="resetForm">取消编辑</ElButton>
      </div>
    </ElForm>
  </section>

  <section class="panel">
    <h3>商品列表（{{ products.length }}）</h3>
    <ElTable :data="pagedProducts" class="admin-table" empty-text="暂无商品">
      <ElTableColumn prop="id" label="ID" width="64" />
      <ElTableColumn label="商品" min-width="240">
        <template #default="{ row }">
          <span class="table-product">
            <img
              loading="lazy"
              decoding="async"
              :src="imageOf(asProduct(row))"
              :alt="asProduct(row).name"
              @error="onImgError($event, asProduct(row))"
            />
            <span
              >{{ asProduct(row).name }}
              <div class="mut">{{ asProduct(row).description }}</div></span
            >
          </span>
        </template>
      </ElTableColumn>
      <ElTableColumn label="分类" width="90">
        <template #default="{ row }">{{ categoryOf(asProduct(row)) }}</template>
      </ElTableColumn>
      <ElTableColumn label="原价" width="110">
        <template #default="{ row }">{{ yuan(asProduct(row).originalPrice) }}</template>
      </ElTableColumn>
      <ElTableColumn label="状态" width="90">
        <template #default="{ row }">
          <ElTag :type="asProduct(row).status === 'ON_SALE' ? 'success' : 'info'">
            {{ asProduct(row).status === 'ON_SALE' ? '在售' : '已下架' }}
          </ElTag>
        </template>
      </ElTableColumn>
      <ElTableColumn label="操作" width="150" fixed="right">
        <template #default="{ row }">
          <ElButton size="small" @click="editProduct(asProduct(row))">编辑</ElButton>
          <ElButton size="small" type="danger" plain @click="admin.removeProduct(asProduct(row))">
            删除
          </ElButton>
        </template>
      </ElTableColumn>
    </ElTable>
    <AdminPagination v-model="page" :total="products.length" :page-size="pageSize" />
  </section>
</template>
