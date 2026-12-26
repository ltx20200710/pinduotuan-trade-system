# 拼多团交易系统

[![CI](https://github.com/ltx20200710/pinduotuan-trade-system/actions/workflows/ci.yml/badge.svg)](https://github.com/ltx20200710/pinduotuan-trade-system/actions/workflows/ci.yml)
![Java 17](https://img.shields.io/badge/Java-17-orange)
![Spring Boot 3.2](https://img.shields.io/badge/Spring%20Boot-3.2.5-brightgreen)
![Vue 3.5](https://img.shields.io/badge/Vue-3.5-42b883)
![TypeScript 5.9](https://img.shields.io/badge/TypeScript-5.9-3178c6)
![License MIT](https://img.shields.io/badge/License-MIT-blue)

多人拼团电商交易系统：用户浏览拼团活动、查看优惠试算、开团/参团锁单、收银台支付、取消/退款，管理员运营商品与活动、查看库存与订单、动态调整接口限流。前端 Vue 3，后端 Spring Boot 3.2（JDK 17），单体多包架构，金额全程以「分」记账。

![首页](docs/demo/pages/02-home-activities.png)

## 功能一览

**用户端**
- 注册 / 登录（JWT，BCrypt 密码哈希），新人 / VIP 人群标签
- 商品与拼团活动浏览：搜索、分类筛选、排序、分页加载，活动倒计时与参团进度
- 活动详情：拼团价、库存、已拼件数、参团头像组、优惠试算明细（规则链逐条说明）
- 确认订单（收货信息校验）→ 锁单 → 收银台（微信 / 支付宝 / 银行卡）→ 支付结果与重试
- 我的订单：待支付继续支付、取消订单、申请退款、订单详情与状态事件时间线
- 个人中心：账号信息、修改密码（成功后旧 token 全部失效并自动替换新 token）；退出登录由服务端吊销当前 token
- 移动端响应式（390px 视口无横向滚动）、键盘可达与焦点样式、弹窗 Esc 关闭与焦点回收、图片懒加载、路由切换同步页面标题

**管理端**
- 数据看板（真实指标接口）：累计/今日订单、订单状态分布、支付成功率环形图、死信、待投递消息、限流拦截累计，纯 CSS/SVG 绘制
- 商品 / 活动 CRUD（含分类、商品图、活动截止时间）、订单、库存、本地消息 / 死信查看与重放
- 用户管理：列表、禁用 / 启用（禁用后旧 token 立即失效且不能再登录）
- 限流阈值与黑名单动态下发，免重启生效

| 管理端数据看板 | 活动详情与优惠试算 |
|---|---|
| ![管理端数据看板](docs/demo/pages/09-admin-dashboard.png) | ![活动详情与优惠试算](docs/demo/pages/03-trial-order.png) |
| 收银台支付 | 管理端限流配置 |
| ![收银台](docs/demo/pages/08-cashier.png) | ![管理端限流配置](docs/demo/pages/06-admin-ratelimit.png) |

## 核心设计

| 主题 | 实现 |
|---|---|
| 优惠规则引擎 | 责任链三节点（人群过滤 → 优惠计算 → 价格校验）管顺序，策略模式管金额（拼团价 / 百分比再减 / 固定金额再减）；试算返回逐条中文明细，价格校验拦截异常优惠配置 |
| 异步数据加载 | `CompletableFuture` 并行加载用户 / 活动 / 商品 / 库存，独立有界线程池隔离，3 秒超时与失败取消未完成任务、恢复中断标志；有测试验证与串行结果一致 |
| 库存与订单一致性 | Redis Lua 脚本原子完成库存判断 + 预扣 + 用户下单标记（含正数数量防线），DB 条件更新做最终校验；`requestId` 幂等、订单状态机条件流转、取消/支付失败/超时关单与 DB 回补同事务、迟到支付与重复支付单自动触发退款补偿；`ReconciliationService` 定时/手动校验 DB 库存等式与网关偏差并支持按 DB 账本校准 |
| 消息可靠性 | 本地消息表（outbox）与订单同事务落库，生产者确认、messageId 仅按 `DuplicateKeyException` 消费幂等（防 DB 异常误跳过丢消息）、指数退避重试、超限进死信、定时补偿扫描重发、死信重放 |
| 动态限流与分布式锁 | 自定义 `@RateLimit` 注解 + AOP **滑动窗口**（local 内存原子滑窗 / prod Redis ZSET Lua 原子滑窗）+ 黑名单；配置经 Redis Pub/Sub 实时广播 + 快照定时版本对账；新增 `DistributedLock`（prod Redis `SET NX PX` + `lua/unlock.lua` 原子校验 owner 释放）保护超时关单、Outbox 补偿与库存定时对账，防止多实例重复调度 |
| 可观测性与迁移 | Micrometer + Spring Boot Actuator 暴露 `/actuator/prometheus`（锁单耗时 Timer、支付回调/限流拦截 Counter、对账偏差与死信 Gauge），配套 `docker compose --profile monitoring` 一键起 Prometheus + Grafana；Flyway 版本化管理数据库迁移（local 含演示种子，prod 仅结构迁移） |

![架构图](docs/architecture.svg)

## 技术栈

- 前端：Vue 3.5 + TypeScript 5.9（strict、vue-tsc 零错误、零 any）+ Vite 6，Vue Router 4 路由懒加载分包（首页/活动/详情/订单/收银台/登录/个人中心/管理端/403/404），Pinia 3 状态管理（auth/catalog/trade/admin/ui 五个 store），Axios 拦截器统一注入 JWT 与链路 ID、解包响应、401 跳登录，Element Plus 2 按需引入（表单/表格/弹窗/分页/消息/骨架屏）；采用现代编辑零售视觉体系（暖石膏纸白底 `#F5F4F0` + 墨黑主交互 + 单一克制朱砂 `#C93522` 价格/交易强调色 + 自托管 `DM Sans` 可变字体与 `tabular-nums` 等宽数字），ESLint flat + Prettier + Vitest，构建产物由后端静态托管、单端口访问，14 张商品与主视觉图均为无水印实拍 WebP 资源离线可用
- 后端：Spring Boot 3.2.5、JDK 17、JdbcTemplate、Flyway、Actuator + Micrometer Prometheus、JWT、BCrypt
- 数据与中间件：MySQL 8、Redis（ZSET 滑窗与库存 Lua 原子脚本 + Pub/Sub 广播/快照对账）、RabbitMQ（publisher confirm + 手动 ACK + 死信交换机）
- 部署与监控：Docker Compose 一键全栈（`--profile monitoring` 可选附带 Prometheus + Grafana）；另提供 `local` profile（H2 + 进程内组件，语义对齐）供无中间件环境快速运行与测试

## 快速启动

### 单机运行（local profile，无需中间件）

```bash
./start.sh   # 构建前端与后端并启动，访问 http://localhost:8080
```

### 全栈部署（MySQL 8 + Redis + RabbitMQ，prod profile）

```bash
cp .env.example .env   # 填写数据库/Redis/RabbitMQ 口令、JWT_SECRET、PAY_CALLBACK_SECRET（均 >=32 位）
docker compose up -d --build
# 如需同时启动 Prometheus (9090) + Grafana (3000) 监控栈：
# docker compose --profile monitoring up -d --build
# 应用 http://localhost:8080 ，RabbitMQ 管理台 http://localhost:15672
```

必填环境变量（`MYSQL_ROOT_PASSWORD`、`MYSQL_PASSWORD`、`REDIS_PASSWORD`、`RABBITMQ_USER`、`RABBITMQ_PASSWORD`、`JWT_SECRET`、`PAY_CALLBACK_SECRET`）未设置时 compose 直接报错退出（fail-fast），不使用默认口令。Dockerfile 采用多阶段构建（Node 20 构建前端 → Maven 打包 → JRE 17 非 root 用户运行）。数据库表结构由 **Flyway** 自动版本化管理（`db/migration/V1__init_schema.sql`），生产环境仅执行结构迁移、不灌默认口令账号。

前端开发模式：`cd frontend && npm ci && npm run dev`（5173 端口，`/api` 代理到 8080；接口基址可经 `VITE_API_BASE_URL` 配置，见 `frontend/.env.example`）。前端工程命令：`npm run typecheck`（vue-tsc strict）、`npm run lint`（ESLint flat）、`npm run format:check`（Prettier）、`npm test`（Vitest）、`npm run build`（产物输出到后端 `src/main/resources/static`）。CI 见 `.github/workflows/ci.yml`（后端 `mvn test` + 前端 typecheck/lint/format/test/build）。

### 体验账号

| 账号 | 密码 | 说明 |
|---|---|---|
| admin | admin123 | 管理员 |
| user | user123 | 新人人群，可参加新人专享团 |
| vip | user123 | VIP 人群 |

登录页提供一键填充；正式部署请修改种子账号密码并注入独立 `JWT_SECRET`。

## 接口概览

统一响应 `{code, message, data}`，金额单位为分；列表接口支持 `keyword` / `category` 过滤，显式传 `page` / `size` 时返回分页结构。

| 模块 | 接口 |
|---|---|
| 认证 | `POST /api/auth/register`、`POST /api/auth/login`、`POST /api/auth/logout`（吊销当前 token）、`POST /api/auth/change-password`（返回新 token）、`GET /api/admin/users`、`PUT /api/admin/users/{id}/disable|enable` |
| 商品活动 | `GET /api/products[/{id}]`、`GET /api/activities[/{id}]` |
| 交易 | `POST /api/trade/trial`、`POST /api/trade/orders`、`POST /api/trade/orders/{orderNo}/pay`（建支付单+回调验签落账）、`POST /api/trade/orders/{orderNo}/payments` + `POST /api/trade/payments/{paymentNo}/confirm`（两步支付）、`POST /api/pay/callback`（渠道回调验签）、`POST /api/orders/{id}/cancel`、`POST /api/orders/{id}/refund`、`GET /api/trade/orders/mine`、`GET /api/trade/orders/{orderNo}` |
| 限流/对账 | 动态限流 `GET/PUT /api/admin/ratelimit`、库存对账 `POST /api/admin/stock/reconcile?fix=true`（校验 DB 库存等式与网关偏差并可选以 DB 为准校准）、消息与死信、运行模式 `GET /api/admin/system`、运行指标 `GET /api/admin/metrics` |
| 健康检查与指标 | `GET /api/health`（仅返回存活状态）、`GET /actuator/prometheus`（Prometheus 指标暴露：锁单耗时/支付回调/限流拒绝/对账偏差/死信）；所有响应回写 `X-Request-Id` 链路 ID，日志 pattern 带 requestId，关键业务事件结构化日志 |

## 测试

```bash
mvn test              # 后端 60 个用例
cd frontend
npm run typecheck     # vue-tsc strict，零错误
npm run lint          # ESLint flat，零 error（含禁 any / 禁 v-html）
npm test              # Vitest 34 个用例（工具/校验/目录筛选/路由守卫/store/Axios 拦截器/组件）
npm run build
```

覆盖：规则引擎各策略与价格校验拦截、人群过滤、异步加载与串行一致、试算 → 锁单 → 支付 → 查单、重复提交幂等、20 线程抢 5 库存不超卖、超时关单回补与迟到支付补偿、取消 / 退款状态机、消息重复消费幂等与重试进死信、补偿重发、越权访问拦截、健康检查不外露内部模式、搜索 / 分类 / 分页、收货信息校验、CORS 白名单、BCrypt 与存量哈希升级、滑动窗口限流防边界双倍突刺 / 动态改阈值生效 / 黑名单 403、支付回调验签（伪造签名/金额篡改/过期时间戳拒绝、重复回调幂等、关单后补偿、重复支付单自动补偿）、JWT 吊销（登出/改密/禁用后旧 token 失效）、库存对账偏差检出与自动校准、Prometheus 指标与链路 ID、关键索引与批量查询、管理员用户列表不外露密码哈希。

页面截图由无头 Chromium 真实操作生成：产物在 `docs/demo/pages/`（桌面 1440×900 共 11 张 + 移动端 390×844 共 3 张，自动校验零控制台错误、图片完整加载及移动端无横向溢出）；也可启动应用后运行 `python3 scripts/screenshot_pages.py` 复现。

## 并发压测（真实生产全栈 vs local 对照）

### 1. 生产全栈实测（MySQL 8.0 + Redis 7.2 + RabbitMQ 3，4 核 15.6 GiB Linux Docker Compose）

经 GitHub Actions `Prod Stack Benchmark`（Run `51783182464`）真实拉起 `docker compose up -d --build`，验证 5 大中间件零降级（`redis-lua` / `rabbitmq` / `redis-pubsub+sync` / `redis-lua-sliding` / `redis-setnx-lua`）并执行 `scripts/stress_lock_order.py`（完整报告见 `docs/demo/prod-stress-result.md`）：

| 并发 | 请求 | 库存 | 成功 | 库存不足 | 429 | 吞吐 | P50 | P95 |
|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 10 | 50 | 25 | 25 | 25 | 0 | 94.6 req/s | 75ms | 200ms |
| 50 | 100 | 50 | 50 | 50 | 0 | 178.8 req/s | 161ms | 465ms |
| 100 | 200 | 100 | 100 | 100 | 0 | **213.4 req/s** | **400ms** | **781ms** |

三档零超卖、库存等式成立且压测后对账 `mismatchCount=0`；Prometheus 实测 `out_of_stock` 请求均值 119ms（较落库请求 330ms 低 64%），证实 Redis Lua 预扣前置拦截 50% 无效写流量。

### 2. Local Profile 基准实测（H2 + 进程内组件，4 核 7.8 GiB Linux）

| 并发 | 请求 | 库存 | 成功 | 库存不足 | 429 | 吞吐 | P50 | P95 |
|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 10 | 50 | 25 | 25 | 25 | 0 | 148 req/s | 50ms | 150ms |
| 50 | 100 | 50 | 50 | 50 | 0 | 267 req/s | 140ms | 345ms |
| 100 | 200 | 100 | 100 | 100 | 0 | 267 req/s | 287ms | 638ms |

完整 local 基准解读见 `docs/demo/stress-result.md`。

## 目录结构

```
frontend/                 Vue 3 + TS 前端（public/images 为本地商品图）
  src/views/              路由视图（首页/活动/详情/订单/登录/个人中心/管理端/403/404，懒加载）
  src/components/         通用组件与管理端 tab 组件、全局弹窗（确认订单/收银台/订单详情）
  src/stores/             Pinia stores（auth/catalog/trade/admin/ui）
  src/api/                Axios 封装（拦截器）与类型化接口清单
  src/types/              与后端 record 对应的 DTO 类型
  src/router/             Vue Router 路由表与登录/管理员守卫
  src/utils/              金额/分类/校验等纯函数（有单测）
  src/__tests__/          Vitest 单元测试
src/main/java/com/ltx/trade/
  discount/               优惠规则引擎（责任链 + 策略）
  service/                认证、目录、订单、消息、异步加载
  stock/                  库存网关（Redis Lua / 本地原子实现）
  mq/                     消息通道（RabbitMQ / 本地队列）与消费端
  ratelimit/              限流注解、AOP、计数抽象（内存/Redis Lua）与配置广播
  repo/ domain/ web/      数据访问、领域模型、REST 接口
src/main/resources/       配置、建表与种子 SQL、Lua 脚本、前端构建产物
docs/                     架构图与页面截图
docker-compose.yml        MySQL / Redis / RabbitMQ / 应用全栈编排
```

## 已知限制（如实说明）

- 支付渠道为本地仿真：收银台确认时由服务端按渠道签名规范生成回调报文，验签链路真实（HMAC-SHA256 验签、±5 分钟时间戳防重放、金额/订单号核对、重复回调幂等、关单后回调退款补偿）；接真实渠道时只需把渠道通知转发到 `POST /api/pay/callback` 并注入 `PAY_CALLBACK_SECRET`。
- `local` profile 的库存 / 消息 / 配置通道 / 分布式锁为进程内实现（语义与真实中间件对齐），用于零依赖运行与单测；`prod` profile 全链路（MySQL 8 + Redis 7.2 + RabbitMQ 3 + Flyway）已通过 Docker Compose 自动化实测验证（见 `docs/demo/prod-stress-result.md` 与 `.github/workflows/prod-benchmark.yml`）。
- 限流计数 local 为内存实现、prod 为 Redis Lua 多实例共享计数。JWT 已支持吊销：登出 jti 黑名单（local 内存 / prod Redis）、改密码与管理员禁用递增 token 版本号使旧 token 立即失效。
- 单体应用未拆微服务；活动种子时间为初始化时刻相对生成，长期运行的旧库活动会自然过期并被下单校验拦截。
- 限流拦截累计数在管理看板为单进程内存计数，多实例聚合可通过 `/actuator/prometheus` 接入 Prometheus + Grafana 完成。
- 无发货/物流履约状态机；已提供 `ReconciliationService` 定时巡检与管理员手动对账接口 `POST /api/admin/stock/reconcile?fix=true`（校验 DB 库存等式与缓存网关偏差，支持以 DB 最终账本校准）。
- 演进路线（生产大规模流量）：① 接入 OpenTelemetry 分布式追踪与 Canal/Binlog 异构索引同步；② 对接真实微信/支付宝渠道通知与退款通道；③ 增加发货履约状态机与分库分表路由。
- 前端路由为 hash 模式（后端单端口静态托管无 SPA history 回退，且兼容既有 `#/activities` 链接）；JWT 存 localStorage（后端为 Bearer 模式、无 Cookie 会话接口），靠不用 v-html + Vue 转义 + 商品图地址白名单控制 XSS 面，token 24h 过期且登出/改密/禁用可吊销。引入 Element Plus 后已用路由懒加载、弹窗异步加载、按需组件与样式分包控制首屏；管理端分包不进首屏。
