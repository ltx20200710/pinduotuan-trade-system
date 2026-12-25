import { onBeforeUnmount, onMounted, ref, type Ref } from 'vue'

/** 全局共享的秒级时钟：所有活动倒计时共用一个定时器，引用计数归零时自动停止。 */
const now = ref(Date.now())
let timer: ReturnType<typeof setInterval> | null = null
let subscribers = 0

export function useNow(): Ref<number> {
  onMounted(() => {
    subscribers += 1
    if (!timer) {
      now.value = Date.now()
      timer = setInterval(() => {
        now.value = Date.now()
      }, 1000)
    }
  })
  onBeforeUnmount(() => {
    subscribers -= 1
    if (subscribers <= 0 && timer) {
      clearInterval(timer)
      timer = null
      subscribers = 0
    }
  })
  return now
}
