<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { storeToRefs } from 'pinia'
import { useAuthStore } from '@/stores/auth'
import { useCatalogStore } from '@/stores/catalog'
import { useTradeStore } from '@/stores/trade'
import { useUiStore } from '@/stores/ui'
import { crowdLabel } from '@/utils/catalog'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const catalog = useCatalogStore()
const trade = useTradeStore()
const ui = useUiStore()
const { user, isAdmin } = storeToRefs(auth)
const { keyword } = storeToRefs(catalog)

const navOn = computed(() => {
  const name = route.name
  if (name === 'activity-detail' || name === 'product-detail') return 'activities'
  return typeof name === 'string' ? name : ''
})

function submitSearch(): void {
  void router.push({ name: 'activities' })
}

async function logout(): Promise<void> {
  await auth.logout()
  trade.orderDetail = null
  trade.ordersRevision += 1
  ui.toast('已退出登录')
  void router.push({ name: 'home' })
}
</script>

<template>
  <header class="topbar">
    <div class="topbar-in">
      <RouterLink class="logo" :to="{ name: 'home' }" aria-label="拼多团首页">
        <img class="logo-img" src="/images/favicon.svg" alt="" />
        <span>拼多团<small>多人拼团 · 更便宜</small></span>
      </RouterLink>
      <nav class="nav" aria-label="主导航">
        <RouterLink :class="{ on: navOn === 'home' }" :to="{ name: 'home' }">首页</RouterLink>
        <RouterLink :class="{ on: navOn === 'activities' }" :to="{ name: 'activities' }">
          拼团活动
        </RouterLink>
        <RouterLink :class="{ on: navOn === 'orders' }" :to="{ name: 'orders' }">我的订单</RouterLink>
        <RouterLink :class="{ on: navOn === 'admin' }" :to="{ name: 'admin' }">管理端</RouterLink>
      </nav>
      <form class="header-search" role="search" @submit.prevent="submitSearch">
        <svg
          viewBox="0 0 24 24"
          width="16"
          height="16"
          fill="none"
          stroke="currentColor"
          stroke-width="2.4"
          stroke-linecap="round"
          aria-hidden="true"
        >
          <circle cx="11" cy="11" r="7" />
          <path d="m20 20-3.5-3.5" />
        </svg>
        <input v-model="keyword" placeholder="搜索商品，如：耳机" aria-label="搜索商品" />
      </form>
      <div class="userbox">
        <template v-if="user">
          <span
            class="who"
            :title="`${user.nickname || user.username} · ${crowdLabel(user.crowdTag)}${isAdmin ? ' · 管理员' : ''}`"
          >
            {{ user.nickname || user.username }}{{ isAdmin ? ' · 管理员' : '' }}
          </span>
          <RouterLink
            class="btn white small"
            :class="{ 'btn-on': navOn === 'profile' }"
            :to="{ name: 'profile' }"
          >
            个人中心
          </RouterLink>
          <button class="btn white small" @click="logout">退出</button>
        </template>
        <RouterLink v-else class="btn white small" :to="{ name: 'login' }">登录 / 注册</RouterLink>
      </div>
    </div>
  </header>
</template>
