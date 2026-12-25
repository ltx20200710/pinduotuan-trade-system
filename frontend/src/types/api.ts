/**
 * 接口 DTO 类型：与后端 record 一一对应（金额单位均为「分」）。
 * 后端统一响应 { code, message, data }，见 web/Api.java。
 * 用 type 别名而非 interface：对象字面量类型带隐式索引签名，
 * 才能与 Element Plus ElTable 的行类型兼容。
 */

export type ApiResponse<T> = {
  code: number
  message: string
  data: T
}

export type PageResult<T> = {
  list: T[]
  total: number
  page: number
  size: number
}

export type Role = 'ADMIN' | 'USER'
export type CrowdTag = 'ALL' | 'NEW_USER' | 'VIP'
export type ProductStatus = 'ON_SALE' | 'OFF_SALE'
export type ActivityStatus = 'OPEN' | 'CLOSED'
export type DiscountType = 'GROUP_PRICE' | 'PERCENT_OFF' | 'FIXED_OFF'
export type OrderStatus =
  | 'LOCKED'
  | 'PAID'
  | 'PAY_FAILED'
  | 'CANCELLED'
  | 'CLOSED_TIMEOUT'
  | 'REFUNDED'
  | 'COMPENSATED'
  | 'SHIPPED'
  | 'COMPLETED'
export type GroupStatus = 'FORMING' | 'SUCCESS' | 'FAILED'
export type PayChannel = 'WECHAT' | 'ALIPAY' | 'BANK_CARD'
export type UserStatus = 'ACTIVE' | 'DISABLED'

/** 登录 / 注册 / 改密返回（AuthService.LoginResult），token 仅在此响应中出现。 */
export type LoginResult = {
  token: string
  userId: number
  username: string
  nickname: string | null
  role: Role
  crowdTag: CrowdTag
}

/** 本地保存的登录用户（不含 token，token 单独存放）。 */
export type SessionUser = Omit<LoginResult, 'token'>

export type AuthRequest = {
  username: string
  password: string
  nickname?: string
}

export type Product = {
  id: number
  name: string
  description: string | null
  imageUrl: string | null
  category: string | null
  originalPrice: number
  salesCount: number
  status: ProductStatus
}

export type Activity = {
  id: number
  productId: number
  title: string
  groupPrice: number
  targetSize: number
  joinedCount: number
  discountType: DiscountType
  discountValue: number
  crowdTag: CrowdTag
  status: ActivityStatus
  startTime: string | null
  endTime: string | null
}

export type Stock = {
  activityId: number
  totalStock: number
  availableStock: number
  lockedStock: number
  soldStock: number
}

/** 活动列表项：活动 + 商品 + 库存的拼装视图（Catalog 控制器返回）。 */
export type ActivityItem = {
  activity: Activity
  product: Product | null
  stock: Stock | null
}

/** 优惠试算结果（DiscountEngine.TrialResult），trace 为逐条中文明细。 */
export type TrialResult = {
  originalAmount: number
  discountAmount: number
  payAmount: number
  appliedRule: string
  trace: string[]
}

export type CreateOrderRequest = {
  activityId: number
  quantity: number
  requestId: string
  receiverName?: string
  receiverPhone?: string
  receiverAddress?: string
}

export type Order = {
  id: number
  orderNo: string
  requestId: string
  userId: number
  activityId: number
  productId: number
  quantity: number
  originalAmount: number
  discountAmount: number
  payAmount: number
  status: OrderStatus
  groupStatus: GroupStatus
  payChannel: PayChannel | null
  expireAt: string | null
  createdAt: string | null
  receiverName: string | null
  receiverPhone: string | null
  receiverAddress: string | null
}

export type OrderEvent = {
  id: number
  orderNo: string
  eventType: string
  detail: string | null
  createdAt: string | null
}

export type OrderDetail = {
  order: Order
  events: OrderEvent[]
}

export type ProductRequest = {
  name: string
  description: string
  imageUrl: string
  category: string
  originalPrice: number
  salesCount?: number
  status: ProductStatus
}

export type ActivityRequest = {
  productId: number
  title: string
  groupPrice: number
  targetSize: number
  discountType: DiscountType
  discountValue: number
  crowdTag: CrowdTag
  status: ActivityStatus
  stock: number
  startTime?: string
  endTime?: string
}

export type RateLimitConfig = {
  threshold: number
  windowSeconds: number
  version: number
  blacklist: string[]
  channel: string
  counterMode?: string
  rejectedCount?: number
}

export type RateLimitRequest = {
  threshold: number
  windowSeconds: number
  blacklist: string[]
}

export type LocalMessage = {
  id: number
  messageId: string
  topic: string
  bizKey: string
  payload: string
  status: string
  retryCount: number
  nextRetryAt: string | null
  createdAt: string | null
}

export type DeadLetter = {
  id: number
  messageId: string
  topic: string
  payload: string
  reason: string
  createdAt: string | null
}

/** 管理端用户视图：后端不外露密码哈希与 token 版本号。 */
export type AdminUser = {
  id: number
  username: string
  nickname: string | null
  role: Role
  crowdTag: CrowdTag
  status: UserStatus
}

export type SystemInfo = {
  status: string
  stockMode: string
  brokerMode: string
  configChannel: string
  rateLimitCounter: string
}

export type PaymentMetrics = {
  total: number
  paid: number
  failed: number
  compensated: number
  refunded: number
  created: number
  successRate: number
}

export type AdminMetrics = {
  totalOrders: number
  ordersByStatus: Record<string, number>
  todayOrders: number
  payment: PaymentMetrics
  deadLetters: number
  pendingMessages: number
  rateLimitRejected: number
  rateLimitCounterMode: string
  generatedAt: string
}
