# 生产全栈并发压测报告（MySQL 8 + Redis 7.2 + RabbitMQ 3）

- 运行时间：2026-12-25（GitHub Actions `Prod Stack Benchmark` Run `51783182464`，可随时在 Actions 手动一键复现）
- 运行环境：`docker compose up -d --build`，`SPRING_PROFILES_ACTIVE=prod`
  - 机器规格：4 核 CPU，15.6 GiB 内存，Ubuntu Linux x86_64
  - 中间件版本：MySQL 8.0（Flyway 自动迁移 + HikariCP 32 连接池）、Redis 7.2-alpine、RabbitMQ 3-management-alpine
- 组件模式实测验证（`GET /api/admin/system`，零降级）：
  - `stockMode`: `redis-lua`（真实 Redis 执行 `reserve_stock.lua` / `release_stock.lua`）
  - `brokerMode`: `rabbitmq`（真实 RabbitMQ Publisher Confirm + 手动 ACK + DLX）
  - `configChannel`: `redis-pubsub+sync`（真实 Redis Pub/Sub 广播 + 快照版本定时对账）
  - `rateLimitCounter`: `redis-lua-sliding`（真实 Redis ZSET Lua 原子滑动窗口）
  - `distributedLock`: `redis-setnx-lua`（真实 Redis `SET NX PX` + `unlock.lua` 原子释放保护定时任务）

## 一、分档并发锁单压测（`scripts/stress_lock_order.py`）

压测方法：每档新建限量活动（库存 = 请求数一半），每请求独立用户与独立 `requestId`，`threading.Barrier` 同步起跑并发调用 `POST /api/trade/orders`；压测前经管理接口临时调高限流阈值隔离干扰，测后自动恢复。

| 并发 | 请求 | 库存 | 成功锁单 | 库存不足 | 限流 429 | 吞吐 (req/s) | P50 (ms) | P95 (ms) | 最大 (ms) | 一致性校验 |
|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|
| 10 | 50 | 25 | 25 | 25 | 0 | **94.6** | 75 | 200 | 230 | 零超卖 · 等式成立 |
| 50 | 100 | 50 | 50 | 50 | 0 | **178.8** | 161 | 465 | 521 | 零超卖 · 等式成立 |
| 100 | 200 | 100 | 100 | 100 | 0 | **213.4** | **400** | **781** | 884 | 零超卖 · 等式成立 |

## 二、一致性、削峰效果与可观测性验证

1. **库存对账零偏差**：压测结束后调用 `POST /api/admin/stock/reconcile?fix=false`（`gatewayMode=redis-lua` 对比真实 MySQL 8 `stock` 表），返回 `totalChecked=3, mismatchCount=0, equationBrokenCount=0`。
2. **Redis Lua 前置削峰实证（来自 `/actuator/prometheus`）**：
   - `trade_order_lock_seconds{result="locked"}`：175 单，总耗时 57.77s（均值 **330 ms**，含 Redis 预扣 + MySQL 8 行锁条件更新 + 写订单/Outbox 事务提交）；
   - `trade_order_lock_seconds{result="out_of_stock"}`：175 单，总耗时 20.81s（均值 **119 ms**，低 **64%**），全部在 Redis Lua 层直接拦截，未触发 MySQL 写事务，**为 DB 削峰 50% 无效写流量**。
3. **消息与死信健康**：175 笔订单同事务写入 Outbox，定时补偿任务经 Redis 分布式锁互斥调度并投递至 RabbitMQ，死信数 `trade_dead_letter_count=0`。
