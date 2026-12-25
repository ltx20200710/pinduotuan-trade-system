import { del, get, post, put } from './http'
import type {
  Activity,
  ActivityItem,
  ActivityRequest,
  AdminMetrics,
  AdminUser,
  AuthRequest,
  CreateOrderRequest,
  DeadLetter,
  LocalMessage,
  LoginResult,
  Order,
  OrderDetail,
  PayChannel,
  Product,
  ProductRequest,
  RateLimitConfig,
  RateLimitRequest,
  Stock,
  SystemInfo,
  TrialResult,
} from '@/types/api'

/** 接口清单：路径与后端 Controllers 一一对应，返回值均为解包后的 data。 */
export const api = {
  auth: {
    register: (data: AuthRequest) => post<LoginResult, AuthRequest>('/auth/register', data),
    login: (data: AuthRequest) => post<LoginResult, AuthRequest>('/auth/login', data),
    /** 退出登录：服务端吊销当前 token（黑名单），前端再清本地登录态。 */
    logout: () => post<string>('/auth/logout'),
    /** 修改密码：成功返回新 token，旧 token 全部失效，调用方须替换本地 token。 */
    changePassword: (oldPassword: string, newPassword: string) =>
      post<LoginResult, { oldPassword: string; newPassword: string }>('/auth/change-password', {
        oldPassword,
        newPassword,
      }),
  },
  catalog: {
    products: () => get<Product[]>('/products'),
    activities: () => get<ActivityItem[]>('/activities'),
  },
  trade: {
    trial: (activityId: number, quantity: number) =>
      post<TrialResult, { activityId: number; quantity: number }>('/trade/trial', {
        activityId,
        quantity,
      }),
    createOrder: (data: CreateOrderRequest) => post<Order, CreateOrderRequest>('/trade/orders', data),
    pay: (orderNo: string, success = true, channel: PayChannel = 'WECHAT') =>
      post<Order, { success: boolean; channel: PayChannel }>(
        `/trade/orders/${encodeURIComponent(orderNo)}/pay`,
        { success, channel },
      ),
    cancelOrder: (orderNo: string) => post<Order>(`/orders/${encodeURIComponent(orderNo)}/cancel`),
    refund: (orderNo: string) => post<Order>(`/trade/orders/${encodeURIComponent(orderNo)}/refund`),
    myOrders: () => get<Order[]>('/trade/orders/mine'),
    orderDetail: (orderNo: string) => get<OrderDetail>(`/trade/orders/${encodeURIComponent(orderNo)}`),
  },
  admin: {
    system: () => get<SystemInfo>('/admin/system'),
    metrics: () => get<AdminMetrics>('/admin/metrics'),
    createProduct: (data: ProductRequest) => post<Product, ProductRequest>('/admin/products', data),
    updateProduct: (id: number, data: ProductRequest) =>
      put<Product, ProductRequest>(`/admin/products/${id}`, data),
    deleteProduct: (id: number) => del<string>(`/admin/products/${id}`),
    createActivity: (data: ActivityRequest) => post<Activity, ActivityRequest>('/admin/activities', data),
    updateActivity: (id: number, data: ActivityRequest) =>
      put<Activity, ActivityRequest>(`/admin/activities/${id}`, data),
    deleteActivity: (id: number) => del<string>(`/admin/activities/${id}`),
    addStock: (id: number, quantity: number) =>
      post<Stock, { quantity: number }>(`/admin/activities/${id}/stock`, { quantity }),
    orders: () => get<Order[]>('/admin/orders'),
    stock: () => get<Stock[]>('/admin/stock'),
    getRateLimit: () => get<RateLimitConfig>('/admin/ratelimit'),
    putRateLimit: (data: RateLimitRequest) =>
      put<RateLimitConfig, RateLimitRequest>('/admin/ratelimit', data),
    messages: () => get<LocalMessage[]>('/admin/messages'),
    deadLetters: () => get<DeadLetter[]>('/admin/dead-letters'),
    users: () => get<AdminUser[]>('/admin/users'),
    disableUser: (id: number) => put<AdminUser>(`/admin/users/${id}/disable`),
    enableUser: (id: number) => put<AdminUser>(`/admin/users/${id}/enable`),
    dispatch: () => post<{ sent: number }>('/admin/messages/dispatch'),
    replay: (messageId: string) =>
      post<string>(`/admin/dead-letters/${encodeURIComponent(messageId)}/replay`),
  },
}
