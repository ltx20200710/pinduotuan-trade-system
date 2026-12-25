<script setup lang="ts">
import { RouterLink } from 'vue-router'
import { useUiStore } from '@/stores/ui'

const ui = useUiStore()
</script>

<template>
  <footer class="footer">
    <div class="footer-in">
      <div class="footer-brand">
        <div class="logo footer-logo">
          <img class="logo-img" src="/images/favicon.svg" alt="拼多团" /><span>拼多团</span>
        </div>
        <p>多人拼团更便宜，正品保障、极速退款、成团发货、售后无忧。</p>
      </div>
      <nav class="footer-col" aria-label="购物指南">
        <h4>购物指南</h4>
        <button class="text-link" @click="ui.openInfo('rules')">拼团规则</button>
        <button class="text-link" @click="ui.openInfo('shipping')">配送说明</button>
        <RouterLink class="text-link" :to="{ name: 'activities' }">热门拼团</RouterLink>
      </nav>
      <nav class="footer-col" aria-label="售后服务">
        <h4>售后服务</h4>
        <button class="text-link" @click="ui.openInfo('refund')">退款说明</button>
        <button class="text-link" @click="ui.openInfo('service')">联系客服</button>
        <RouterLink class="text-link" :to="{ name: 'orders' }">我的订单</RouterLink>
      </nav>
      <nav class="footer-col" aria-label="关于我们">
        <h4>关于我们</h4>
        <button class="text-link" @click="ui.openInfo('about')">公司介绍</button>
        <button class="text-link" @click="ui.openInfo('privacy')">隐私政策</button>
      </nav>
    </div>
    <p class="foot">拼多团 · 多人拼团更便宜 © 2026 · 正品保障 · 极速退款 · 成团发货 · 售后无忧</p>
  </footer>
</template>
