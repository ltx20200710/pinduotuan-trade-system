import type { Activity, ActivityItem, CrowdTag, Product } from '@/types/api'
import { parseTime, yuan } from './format'

/** 商品分类与本地商品图的匹配规则（后端 imageUrl 为空时按名称/分类兜底）。 */

const IMAGE_RULES: ReadonlyArray<readonly [RegExp, string]> = [
  [/电水壶|热水壶|烧水壶|水壶/, 'kettle.webp'],
  [/耳机|耳塞|音箱|音响/, 'headphone.webp'],
  [/键盘|鼠标/, 'keyboard.webp'],
  [/手表|手环|腕表|智能表/, 'watch.webp'],
  [/椅|沙发|凳/, 'chair.webp'],
  [/背包|双肩|书包|手提包|斜挎包|钱包|包/, 'backpack.webp'],
  [/灯/, 'lamp.webp'],
  [/鞋|靴/, 'shoes.webp'],
  [/护肤|面膜|口红|美妆|精华|面霜|洗面|防晒/, 'skincare.webp'],
  [/玩具|积木|玩偶|机器人|公仔/, 'toy.webp'],
  [/食品|零食|坚果|蜂蜜|饼干|礼盒|茶叶|咖啡|大米|水果/, 'food.webp'],
  [/杯|保温|茶具/, 'cup.webp'],
  [/壶|锅|厨/, 'kettle.webp'],
]

const CATEGORY_IMAGE: Record<string, string> = {
  数码: 'headphone.webp',
  家居: 'chair.webp',
  服饰: 'shoes.webp',
  美妆: 'skincare.webp',
  食品: 'food.webp',
  玩具: 'toy.webp',
}

export const CATEGORY_ORDER = ['数码', '家居', '服饰', '美妆', '食品', '玩具', '其他'] as const

const CATEGORY_ALIAS: Record<string, string> = {
  DIGITAL: '数码',
  ELECTRONICS: '数码',
  '3C': '数码',
  HOME: '家居',
  FURNITURE: '家居',
  CLOTHING: '服饰',
  FASHION: '服饰',
  BEAUTY: '美妆',
  COSMETICS: '美妆',
  FOOD: '食品',
  SNACK: '食品',
  TOY: '玩具',
  TOYS: '玩具',
}

const CATEGORY_RULES: ReadonlyArray<readonly [RegExp, string]> = [
  [/耳机|耳塞|音箱|音响|键盘|鼠标|手机|电脑|笔记本|手表|手环|平板|相机|充电/, '数码'],
  [/护肤|面膜|口红|美妆|精华|面霜|洗面|防晒|香水/, '美妆'],
  [/食品|零食|坚果|蜂蜜|饼干|礼盒|茶叶|咖啡|大米|水果|茶/, '食品'],
  [/玩具|积木|玩偶|机器人|公仔/, '玩具'],
  [/鞋|靴|包|衣|衫|外套|裤|裙|帽|围巾/, '服饰'],
  [/椅|沙发|灯|杯|壶|锅|厨|床|桌|柜|家居|收纳/, '家居'],
]

export function categoryOf(product: Pick<Product, 'name' | 'category'> | null | undefined): string {
  const raw = product?.category
  if (raw) return CATEGORY_ALIAS[String(raw).toUpperCase()] ?? String(raw)
  const name = product?.name ?? ''
  const hit = CATEGORY_RULES.find(([re]) => re.test(name))
  return hit ? hit[1] : '其他'
}

export function localImageOf(product: Pick<Product, 'name' | 'category'> | null | undefined): string {
  const name = product?.name ?? ''
  const hit = IMAGE_RULES.find(([re]) => re.test(name))
  if (hit) return `/images/${hit[1]}`
  return `/images/${CATEGORY_IMAGE[categoryOf(product)] ?? 'product.webp'}`
}

/** 优先使用后端 imageUrl（经白名单校验后保存），为空或加载失败时用本地商品图兜底。 */
export function imageOf(product: Pick<Product, 'name' | 'category' | 'imageUrl'> | null | undefined): string {
  return product?.imageUrl || localImageOf(product)
}

export function onImgError(e: Event, product: Pick<Product, 'name' | 'category'> | null | undefined): void {
  const img = e.target as HTMLImageElement | null
  if (!img) return
  const fallback = localImageOf(product)
  if (!img.src.endsWith(fallback)) img.src = fallback
}

/** 展示文案映射：枚举值不直接暴露给用户。 */

export function crowdLabel(t: CrowdTag | string | null | undefined): string {
  const map: Record<string, string> = { ALL: '全部人群', NEW_USER: '新人专享', VIP: 'VIP 专享' }
  return (t && map[t]) || t || '全部人群'
}

export function discountLabel(a: Activity | null | undefined): string {
  if (!a) return ''
  if (a.discountType === 'PERCENT_OFF') return `拼团价再减 ${a.discountValue}%`
  if (a.discountType === 'FIXED_OFF') return `拼团价立减 ${yuan(a.discountValue)}`
  if (a.discountType === 'GROUP_PRICE') return '拼团价直降'
  return '限时优惠'
}

const ORDER_STATUS: Record<string, readonly [string, string]> = {
  LOCKED: ['待支付', 'b-orange'],
  PAID: ['已支付', 'b-green'],
  CLOSED_TIMEOUT: ['超时关闭', 'b-gray'],
  PAY_FAILED: ['支付失败', 'b-red'],
  REFUNDED: ['已退款', 'b-purple'],
  CANCELLED: ['已取消', 'b-gray'],
  COMPENSATED: ['退款处理中', 'b-blue'],
  SHIPPED: ['已发货', 'b-blue'],
  COMPLETED: ['已完成', 'b-green'],
}

export function statusBadge(s: string | null | undefined): readonly [string, string] {
  return (s && ORDER_STATUS[s]) || ['处理中', 'b-gray']
}

export function groupBadge(s: string | null | undefined): readonly [string, string] {
  if (s === 'SUCCESS') return ['拼团成功', 'b-green']
  if (s === 'FAILED') return ['未成团', 'b-gray']
  return ['拼团中', 'b-orange']
}

const EVENT_LABEL: Record<string, string> = {
  ORDER_CREATED: '订单创建',
  STOCK_LOCKED: '库存锁定',
  PAY_SUCCESS: '支付成功',
  PAY_FAILED: '支付失败',
  ORDER_CANCELLED: '订单取消',
  ORDER_TIMEOUT: '超时关闭',
  REFUND_SUCCESS: '退款成功',
  REFUNDED: '退款完成',
  GROUP_SUCCESS: '拼团成功',
  GROUP_FORMING: '拼团进行中',
  COMPENSATED: '退款处理',
}

export function eventLabel(t: string | null | undefined): string {
  return (t && EVENT_LABEL[t]) || '订单动态'
}

/** 活动派生状态：进度 / 库存提示 / 倒计时。 */

export function progress(a: Activity | null | undefined): number {
  return Math.min(100, Math.round(((a?.joinedCount || 0) / Math.max(1, a?.targetSize || 1)) * 100))
}

export function availableOf(item: ActivityItem | null | undefined): number | undefined {
  return item?.stock?.availableStock
}

export function soldOf(item: ActivityItem | null | undefined): number {
  return item?.stock?.soldStock ?? item?.activity?.joinedCount ?? 0
}

export function isSoldOut(item: ActivityItem | null | undefined): boolean {
  const n = availableOf(item)
  return n != null && n <= 0
}

export function stockTip(item: ActivityItem | null | undefined): string {
  const n = availableOf(item)
  if (n == null) return ''
  if (n <= 0) return '已售罄'
  if (n <= 5) return `仅剩 ${n} 件`
  return ''
}

export function activityEnded(a: Activity | null | undefined, now: number = Date.now()): boolean {
  if (!a) return true
  if (a.status && a.status !== 'OPEN') return true
  const end = parseTime(a.endTime)
  return end != null && end <= now
}

export function countdownText(a: Activity | null | undefined, now: number = Date.now()): string {
  const end = parseTime(a?.endTime)
  if (!end) return '限时拼团'
  let diff = Math.floor((end - now) / 1000)
  if (diff <= 0) return '活动已结束'
  const d = Math.floor(diff / 86400)
  diff %= 86400
  const h = String(Math.floor(diff / 3600)).padStart(2, '0')
  const m = String(Math.floor((diff % 3600) / 60)).padStart(2, '0')
  const s = String(diff % 60).padStart(2, '0')
  return d > 0 ? `剩 ${d} 天 ${h}:${m}:${s}` : `剩 ${h}:${m}:${s}`
}

const AVATAR_COLORS = ['#475569', '#8C5E4A', '#3B6E5C', '#5C5470', '#7C6A58', '#4A6274'] as const

export function avatarList(a: Activity | null | undefined): string[] {
  return Array.from(
    { length: Math.min(a?.joinedCount || 0, 5) },
    (_, i) => AVATAR_COLORS[i % AVATAR_COLORS.length] as string,
  )
}
