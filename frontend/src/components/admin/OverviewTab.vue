<script setup lang="ts">
import { computed } from 'vue'
import { ElSkeleton, ElStatistic } from 'element-plus'
import { storeToRefs } from 'pinia'
import { useAdminStore } from '@/stores/admin'
import { statusBadge } from '@/utils/catalog'
import { fmtTime } from '@/utils/format'
import 'element-plus/es/components/skeleton/style/css'
import 'element-plus/es/components/statistic/style/css'

const admin = useAdminStore()
const { metrics, health, loading } = storeToRefs(admin)

const MODE_LABEL: Record<string, string> = {
  UP: '运行正常',
  'local-atomic': '本地原子库存',
  'redis-lua': 'Redis + Lua',
  'local-broker': '本地消息队列',
  'local-event-bus': '本地事件总线',
  'redis-pubsub': 'Redis Pub/Sub',
  'redis-pubsub+sync': 'Redis Pub/Sub + 定时对账',
  redis: 'Redis',
  mysql: 'MySQL',
  h2: 'H2 数据库',
  rabbitmq: 'RabbitMQ',
  local: '本地通道',
  'in-memory': '本地内存计数',
  'in-memory-sliding': '本地滑动窗口',
  'redis-lua-sliding': 'Redis Lua 滑动窗口',
}

function modeLabel(v: string | null | undefined): string {
  if (!v) return '—'
  return MODE_LABEL[v] ?? MODE_LABEL[v.toLowerCase()] ?? v
}

// 数据看板派生：订单状态分布条形图（纯 CSS 宽度）、支付成功率环形图（SVG stroke-dasharray）
const statusBars = computed(() => {
  const by = metrics.value?.ordersByStatus ?? {}
  const max = Math.max(1, ...Object.values(by))
  return Object.entries(by).map(([status, count]) => ({
    status,
    count,
    label: statusBadge(status)[0],
    badge: statusBadge(status)[1],
    pct: Math.round((count / max) * 100),
  }))
})
const paySuccessPct = computed(() => Math.round((metrics.value?.payment.successRate ?? 0) * 1000) / 10)
const payRingDash = computed(() => {
  const c = 2 * Math.PI * 34
  return `${(c * (metrics.value?.payment.successRate ?? 0)).toFixed(1)} ${c.toFixed(1)}`
})
</script>

<template>
  <div v-if="metrics" class="stat-grid">
    <div class="stat-card"><ElStatistic title="累计订单" :value="metrics.totalOrders" /></div>
    <div class="stat-card"><ElStatistic title="今日订单" :value="metrics.todayOrders" /></div>
    <div class="stat-card">
      <ElStatistic title="支付成功率" :value="paySuccessPct" :precision="1" suffix="%" />
    </div>
    <div class="stat-card"><ElStatistic title="待处理死信" :value="metrics.deadLetters" /></div>
    <div class="stat-card"><ElStatistic title="待投递消息" :value="metrics.pendingMessages" /></div>
    <div class="stat-card">
      <ElStatistic title="限流拦截（累计）" :value="metrics.rateLimitRejected" />
    </div>
  </div>
  <div v-else class="stat-grid" aria-label="指标加载中" aria-busy="true">
    <div v-for="n in 6" :key="n" class="stat-card">
      <ElSkeleton :rows="1" animated />
    </div>
  </div>

  <div v-if="metrics" class="dashboard-grid">
    <section class="panel">
      <h3>订单状态分布</h3>
      <div v-for="b in statusBars" :key="b.status" class="bar-row">
        <span class="bar-label"
          ><span class="badge" :class="b.badge">{{ b.label }}</span></span
        >
        <span class="bar-track"><i :class="`bar-${b.badge}`" :style="{ width: b.pct + '%' }"></i></span>
        <b class="bar-count">{{ b.count }}</b>
      </div>
      <p class="mut dashboard-note">
        累计 {{ metrics.totalOrders }} 单 · 今日新增 {{ metrics.todayOrders }} 单 · 数据更新于
        {{ fmtTime(metrics.generatedAt) }}
      </p>
    </section>
    <section class="panel">
      <h3>支付概览</h3>
      <div class="pay-overview">
        <svg class="pay-ring" viewBox="0 0 84 84" role="img" :aria-label="`支付成功率 ${paySuccessPct}%`">
          <circle cx="42" cy="42" r="34" fill="none" stroke="#eceae4" stroke-width="8" />
          <circle
            cx="42"
            cy="42"
            r="34"
            fill="none"
            stroke="#166534"
            stroke-width="8"
            stroke-linecap="round"
            :stroke-dasharray="payRingDash"
            transform="rotate(-90 42 42)"
          />
          <text x="42" y="47" text-anchor="middle" class="pay-ring-text">{{ paySuccessPct }}%</text>
        </svg>
        <div class="pay-legend">
          <div class="kv">
            <span>支付单总数</span><span class="v">{{ metrics.payment.total }}</span>
          </div>
          <div class="kv">
            <span>支付成功</span><span class="v">{{ metrics.payment.paid }}</span>
          </div>
          <div class="kv">
            <span>支付失败</span><span class="v">{{ metrics.payment.failed }}</span>
          </div>
          <div class="kv">
            <span>已退款 / 补偿</span>
            <span class="v">{{ metrics.payment.refunded }} / {{ metrics.payment.compensated }}</span>
          </div>
        </div>
      </div>
      <p class="mut dashboard-note">
        限流计数：{{ modeLabel(metrics.rateLimitCounterMode) }} · 累计拦截 {{ metrics.rateLimitRejected }} 次
      </p>
    </section>
  </div>

  <section class="panel">
    <h3>运行模式</h3>
    <div v-if="health" class="mode-grid">
      <div class="mode-item">
        <span>服务状态</span>
        <b><i class="dot" :class="{ up: health.status === 'UP' }"></i>{{ modeLabel(health.status) }}</b>
      </div>
      <div class="mode-item">
        <span>库存服务</span><b>{{ modeLabel(health.stockMode) }}</b>
      </div>
      <div class="mode-item">
        <span>消息服务</span><b>{{ modeLabel(health.brokerMode) }}</b>
      </div>
      <div class="mode-item">
        <span>配置中心</span><b>{{ modeLabel(health.configChannel) }}</b>
      </div>
      <div class="mode-item">
        <span>限流计数</span><b>{{ modeLabel(health.rateLimitCounter) }}</b>
      </div>
    </div>
    <p v-else class="mut">{{ loading ? '正在获取运行状态…' : '暂未获取到运行状态，请刷新重试' }}</p>
  </section>

  <section class="panel">
    <h3>快捷操作</h3>
    <div class="form-actions">
      <button class="btn small" @click="admin.tab = 'products'">新增商品</button>
      <button class="btn ghost small" @click="admin.tab = 'activities'">新增活动</button>
      <button class="btn ghost small" @click="admin.tab = 'orders'">查看订单</button>
      <button class="btn ghost small" @click="admin.tab = 'users'">用户管理</button>
      <button class="btn ghost small" @click="admin.tab = 'messages'">处理消息</button>
    </div>
  </section>
</template>
