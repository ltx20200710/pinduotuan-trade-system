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
import type { ActivityItem, ActivityStatus, CrowdTag, DiscountType } from '@/types/api'
import { useAdminStore } from '@/stores/admin'
import { useCatalogStore } from '@/stores/catalog'
import { useUiStore } from '@/stores/ui'
import { availableOf, crowdLabel, discountLabel } from '@/utils/catalog'
import { fmtTime, toCents, yuan } from '@/utils/format'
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

const asItem = tableRow<ActivityItem>

const admin = useAdminStore()
const catalog = useCatalogStore()
const ui = useUiStore()
const { products, activities } = storeToRefs(catalog)

interface ActivityForm {
  id: number | null
  productId: number | null
  title: string
  priceYuan: number | null
  targetSize: number
  discountType: DiscountType
  discountValue: number
  crowdTag: CrowdTag
  status: ActivityStatus
  stock: number
  endTime: string
}

function blankForm(): ActivityForm {
  return {
    id: null,
    productId: null,
    title: '',
    priceYuan: null,
    targetSize: 3,
    discountType: 'GROUP_PRICE',
    discountValue: 0,
    crowdTag: 'ALL',
    status: 'OPEN',
    stock: 100,
    endTime: '',
  }
}

const form = reactive<ActivityForm>(blankForm())
const formRef = ref<FormInstance>()
const stockForm = reactive<{ activityId: number | null; quantity: number }>({
  activityId: null,
  quantity: 10,
})

const rules: FormRules<ActivityForm> = {
  productId: [{ required: true, message: '请选择所属商品', trigger: 'change' }],
  title: [{ required: true, message: '请填写活动标题', trigger: 'blur' }],
  priceYuan: [
    {
      validator: (_rule: unknown, value: number | null, callback: (error?: Error) => void) =>
        callback(value != null && value > 0 ? undefined : new Error('请填写正确的拼团价')),
      trigger: 'blur',
    },
  ],
}

function editActivity(item: ActivityItem): void {
  const a = item.activity
  Object.assign(form, {
    id: a.id,
    productId: a.productId,
    title: a.title,
    priceYuan: a.groupPrice / 100,
    targetSize: a.targetSize,
    discountType: a.discountType,
    discountValue: a.discountValue,
    crowdTag: a.crowdTag,
    status: a.status,
    stock: item.stock?.availableStock ?? 0,
    endTime: a.endTime ? a.endTime.slice(0, 16) : '',
  })
  window.scrollTo({ top: 0 })
}

function resetForm(): void {
  Object.assign(form, blankForm())
  formRef.value?.clearValidate()
}

async function saveActivity(): Promise<void> {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid || form.productId == null) return
  const ok = await admin.saveActivity(form.id, {
    productId: form.productId,
    title: form.title.trim(),
    groupPrice: toCents(form.priceYuan),
    targetSize: form.targetSize,
    discountType: form.discountType,
    discountValue: form.discountValue || 0,
    crowdTag: form.crowdTag,
    status: form.status,
    stock: form.stock || 0,
    ...(form.endTime ? { endTime: form.endTime } : {}),
  })
  if (ok) resetForm()
}

async function addStock(): Promise<void> {
  if (stockForm.activityId == null) {
    ui.toast('请选择活动', 'err')
    return
  }
  if (!(stockForm.quantity > 0)) {
    ui.toast('补充数量须大于 0', 'err')
    return
  }
  await admin.addStock(stockForm.activityId, stockForm.quantity)
}

const page = ref(1)
const pageSize = 10
const pagedActivities = computed(() =>
  activities.value.slice((page.value - 1) * pageSize, page.value * pageSize),
)
</script>

<template>
  <section class="panel">
    <h3>{{ form.id ? `编辑活动 #${form.id}` : '新增拼团活动' }}</h3>
    <ElForm
      ref="formRef"
      :model="form"
      :rules="rules"
      label-position="top"
      class="pdt-form"
      @submit.prevent="saveActivity"
    >
      <div class="form-grid">
        <ElFormItem label="所属商品" prop="productId">
          <ElSelect v-model="form.productId" placeholder="请选择商品">
            <ElOption v-for="p in products" :key="p.id" :value="p.id" :label="p.name" />
          </ElSelect>
        </ElFormItem>
        <ElFormItem label="活动标题" prop="title">
          <ElInput v-model="form.title" placeholder="如：耳机 3 人团" />
        </ElFormItem>
        <ElFormItem label="拼团价（元）" prop="priceYuan">
          <ElInputNumber
            v-model="form.priceYuan"
            :min="0"
            :precision="2"
            :step="1"
            controls-position="right"
          />
        </ElFormItem>
        <ElFormItem label="成团人数" prop="targetSize">
          <ElInputNumber v-model="form.targetSize" :min="1" controls-position="right" />
        </ElFormItem>
        <ElFormItem label="优惠类型" prop="discountType">
          <ElSelect v-model="form.discountType">
            <ElOption value="GROUP_PRICE" label="拼团价直降" />
            <ElOption value="PERCENT_OFF" label="百分比再减" />
            <ElOption value="FIXED_OFF" label="固定金额再减" />
          </ElSelect>
        </ElFormItem>
        <ElFormItem label="优惠值（% 或 分）" prop="discountValue">
          <ElInputNumber v-model="form.discountValue" :min="0" controls-position="right" />
        </ElFormItem>
        <ElFormItem label="人群标签" prop="crowdTag">
          <ElSelect v-model="form.crowdTag">
            <ElOption value="ALL" label="全部人群" />
            <ElOption value="NEW_USER" label="新人专享" />
            <ElOption value="VIP" label="VIP 专享" />
          </ElSelect>
        </ElFormItem>
        <ElFormItem label="状态" prop="status">
          <ElSelect v-model="form.status">
            <ElOption value="OPEN" label="进行中" />
            <ElOption value="CLOSED" label="已关闭" />
          </ElSelect>
        </ElFormItem>
        <ElFormItem label="初始库存（新建时）" prop="stock">
          <ElInputNumber v-model="form.stock" :min="0" controls-position="right" />
        </ElFormItem>
        <ElFormItem label="活动截止时间（选填）" prop="endTime">
          <ElInput v-model="form.endTime" type="datetime-local" clearable />
        </ElFormItem>
      </div>
      <div class="form-actions">
        <ElButton type="primary" native-type="submit" class="pdt-primary-btn">
          {{ form.id ? '保存修改' : '创建活动' }}
        </ElButton>
        <ElButton v-if="form.id" @click="resetForm">取消编辑</ElButton>
      </div>
    </ElForm>
  </section>

  <section class="panel">
    <h3>补充库存</h3>
    <ElForm label-position="top" class="pdt-form" @submit.prevent="addStock">
      <div class="form-grid">
        <ElFormItem label="活动">
          <ElSelect v-model="stockForm.activityId" placeholder="请选择活动">
            <ElOption
              v-for="i in activities"
              :key="i.activity.id"
              :value="i.activity.id"
              :label="`${i.activity.title}（可用 ${availableOf(i) ?? '—'}）`"
            />
          </ElSelect>
        </ElFormItem>
        <ElFormItem label="补充数量">
          <ElInputNumber v-model="stockForm.quantity" :min="1" controls-position="right" />
        </ElFormItem>
      </div>
      <div class="form-actions">
        <ElButton type="primary" native-type="submit" class="pdt-primary-btn">补充库存</ElButton>
      </div>
    </ElForm>
  </section>

  <section class="panel">
    <h3>活动列表（{{ activities.length }}）</h3>
    <ElTable :data="pagedActivities" class="admin-table" empty-text="暂无活动">
      <ElTableColumn label="ID" width="64">
        <template #default="{ row }">{{ asItem(row).activity.id }}</template>
      </ElTableColumn>
      <ElTableColumn label="活动" min-width="200">
        <template #default="{ row }">
          {{ asItem(row).activity.title }}
          <div class="mut">{{ asItem(row).product?.name }}</div>
        </template>
      </ElTableColumn>
      <ElTableColumn label="拼团价" width="100">
        <template #default="{ row }">
          {{ yuan(asItem(row).activity.groupPrice) }}
        </template>
      </ElTableColumn>
      <ElTableColumn label="参团" width="80">
        <template #default="{ row }">
          {{ asItem(row).activity.joinedCount }}/{{ asItem(row).activity.targetSize }}
        </template>
      </ElTableColumn>
      <ElTableColumn label="优惠" min-width="130">
        <template #default="{ row }">
          {{ discountLabel(asItem(row).activity) }}
        </template>
      </ElTableColumn>
      <ElTableColumn label="人群" width="100">
        <template #default="{ row }">
          {{ crowdLabel(asItem(row).activity.crowdTag) }}
        </template>
      </ElTableColumn>
      <ElTableColumn label="库存(可用/锁定/已售)" width="150">
        <template #default="{ row }">
          {{ availableOf(asItem(row)) ?? '—' }}/{{ asItem(row).stock?.lockedStock ?? '—' }}/{{
            asItem(row).stock?.soldStock ?? '—'
          }}
        </template>
      </ElTableColumn>
      <ElTableColumn label="截止时间" width="160">
        <template #default="{ row }">
          {{ asItem(row).activity.endTime ? fmtTime(asItem(row).activity.endTime) : '长期有效' }}
        </template>
      </ElTableColumn>
      <ElTableColumn label="状态" width="90">
        <template #default="{ row }">
          <ElTag :type="asItem(row).activity.status === 'OPEN' ? 'success' : 'info'">
            {{ asItem(row).activity.status === 'OPEN' ? '进行中' : '已关闭' }}
          </ElTag>
        </template>
      </ElTableColumn>
      <ElTableColumn label="操作" width="150" fixed="right">
        <template #default="{ row }">
          <ElButton size="small" @click="editActivity(asItem(row))">编辑</ElButton>
          <ElButton size="small" type="danger" plain @click="admin.removeActivity(asItem(row))">
            删除
          </ElButton>
        </template>
      </ElTableColumn>
    </ElTable>
    <AdminPagination v-model="page" :total="activities.length" :page-size="pageSize" />
  </section>
</template>
