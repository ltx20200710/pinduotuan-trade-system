<script setup lang="ts">
import { onMounted } from 'vue'
import { ElButton, ElTabPane, ElTabs } from 'element-plus'
import { storeToRefs } from 'pinia'
import ActivitiesTab from '@/components/admin/ActivitiesTab.vue'
import MessagesTab from '@/components/admin/MessagesTab.vue'
import OrdersTab from '@/components/admin/OrdersTab.vue'
import OverviewTab from '@/components/admin/OverviewTab.vue'
import ProductsTab from '@/components/admin/ProductsTab.vue'
import RateLimitTab from '@/components/admin/RateLimitTab.vue'
import StockTab from '@/components/admin/StockTab.vue'
import UsersTab from '@/components/admin/UsersTab.vue'
import { useAdminStore } from '@/stores/admin'
import 'element-plus/es/components/tabs/style/css'
import 'element-plus/es/components/tab-pane/style/css'
import 'element-plus/es/components/button/style/css'

const admin = useAdminStore()
const { tab, loading } = storeToRefs(admin)

onMounted(() => {
  void admin.loadAdmin()
})
</script>

<template>
  <h2 class="sec-title">管理端</h2>
  <p class="sec-sub">数据看板 / 商品 / 活动 / 订单 / 库存 / 限流 / 用户 / 消息，一站式运营管理</p>
  <div class="admin-tabs-wrap">
    <ElTabs v-model="tab" class="admin-tabs">
      <ElTabPane label="概览" name="overview" lazy><OverviewTab /></ElTabPane>
      <ElTabPane label="商品管理" name="products" lazy><ProductsTab /></ElTabPane>
      <ElTabPane label="活动管理" name="activities" lazy><ActivitiesTab /></ElTabPane>
      <ElTabPane label="订单" name="orders" lazy><OrdersTab /></ElTabPane>
      <ElTabPane label="库存" name="stock" lazy><StockTab /></ElTabPane>
      <ElTabPane label="限流配置" name="ratelimit" lazy><RateLimitTab /></ElTabPane>
      <ElTabPane label="用户管理" name="users" lazy><UsersTab /></ElTabPane>
      <ElTabPane label="消息 / 死信" name="messages" lazy><MessagesTab /></ElTabPane>
    </ElTabs>
    <ElButton class="admin-refresh" :loading="loading" @click="admin.loadAdmin">
      {{ loading ? '刷新中…' : '刷新数据' }}
    </ElButton>
  </div>
</template>
