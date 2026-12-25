import { createApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import { router } from './router'
import { setTokenProvider, setUnauthorizedHandler } from './api/http'
import { useAuthStore } from './stores/auth'
import './styles/main.css'

// Element Plus 按需引入：组件命名导入（tree-shaking）+ 样式随使用组件分包导入，见各组件。

const pinia = createPinia()
const app = createApp(App)
app.use(pinia)
app.use(router)

// Axios 拦截器与登录态解耦：token 由 auth store 提供，401 统一清态并跳登录（带回跳）。
setTokenProvider(() => useAuthStore(pinia).token)
setUnauthorizedHandler(() => {
  const auth = useAuthStore(pinia)
  const wasLoggedIn = auth.isLoggedIn
  auth.clear()
  const current = router.currentRoute.value
  if (wasLoggedIn && current.meta.requiresAuth && current.name !== 'login') {
    void router.push({ name: 'login', query: { redirect: current.fullPath } })
  }
})

app.mount('#app')
