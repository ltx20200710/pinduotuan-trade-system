#!/usr/bin/env python3
"""锁单接口并发压测（仅 Python 标准库，无需安装新包）。

前置：后端已以 local profile 启动（./start.sh，默认 http://localhost:8080）。
方法：分档并发（默认 10/50/100 并发，请求数 50/100/200）抢限量库存活动：
  每档新建商品+活动（库存=请求数一半）、批量注册独立用户（每人一单，避免用户
  下单标记干扰）、压测前经管理接口把限流阈值调高以隔离限流因素（测后恢复），
  然后用 threading.Barrier 同步起跑并发 POST /api/trade/orders。
校验：成功单数 <= 库存；库存等式 可用+锁定+已售=总量；锁定数=成功单数。
用法：python3 scripts/stress_lock_order.py [--base-url http://localhost:8080]
      [--out docs/demo/stress-result.md] [--quick]
注意：结果仅代表本机 local profile（H2 + 进程内中间件）的相对表现，
      不能外推为生产环境（MySQL/Redis/RabbitMQ）性能。
"""
import argparse
import concurrent.futures
import json
import os
import platform
import statistics
import sys
import threading
import time
import urllib.error
import urllib.request
import uuid
from datetime import datetime
from pathlib import Path


def http(base, method, path, token=None, body=None, timeout=30):
    req = urllib.request.Request(base + path, method=method)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    data = json.dumps(body).encode() if body is not None else None
    started = time.perf_counter()
    try:
        with urllib.request.urlopen(req, data=data, timeout=timeout) as resp:
            payload = json.loads(resp.read().decode() or "{}")
            return resp.status, payload, (time.perf_counter() - started) * 1000
    except urllib.error.HTTPError as e:
        raw = e.read().decode(errors="replace")
        try:
            payload = json.loads(raw or "{}")
        except json.JSONDecodeError:
            payload = {"message": raw}
        return e.code, payload, (time.perf_counter() - started) * 1000


def must(base, method, path, token=None, body=None):
    status, payload, _ = http(base, method, path, token, body)
    if status != 200 or payload.get("code") not in (0, 200):
        raise RuntimeError(f"{method} {path} 失败: HTTP {status} {payload}")
    return payload.get("data")


def percentile(sorted_values, pct):
    if not sorted_values:
        return 0.0
    rank = max(1, -(-len(sorted_values) * pct // 100))  # nearest-rank
    return sorted_values[min(rank, len(sorted_values)) - 1]


def register_users(base, run_id, tier_idx, count):
    """并行注册独立用户（BCrypt 哈希较慢，串行注册会主导准备时间）。"""
    def one(i):
        username = f"stress_{run_id}_{tier_idx}_{i}"
        data = must(base, "POST", "/api/auth/register",
                    body={"username": username, "password": "stress12345",
                          "nickname": f"压测用户{i}"})
        return data["token"]
    with concurrent.futures.ThreadPoolExecutor(max_workers=20) as pool:
        return list(pool.map(one, range(count)))


def run_tier(base, admin_token, run_id, tier_idx, concurrency, requests):
    stock = requests // 2
    product = must(base, "POST", "/api/admin/products", admin_token, {
        "name": f"压测商品{run_id}-{tier_idx}", "description": "并发锁单压测专用",
        "imageUrl": "/images/product.svg", "category": "数码",
        "originalPrice": 10000, "status": "ON_SALE"})
    activity = must(base, "POST", "/api/admin/activities", admin_token, {
        "productId": product["id"], "title": f"压测活动{run_id}-{tier_idx}",
        "groupPrice": 8000, "targetSize": 3, "discountType": "GROUP_PRICE",
        "discountValue": 0, "crowdTag": "ALL", "status": "OPEN", "stock": stock})
    activity_id = activity["id"]
    print(f"[档{tier_idx}] 并发={concurrency} 请求={requests} 库存={stock} "
          f"活动={activity_id}，注册 {requests} 个用户中…", flush=True)
    tokens = register_users(base, run_id, tier_idx, requests)

    barrier = threading.Barrier(concurrency)
    results = []
    lock = threading.Lock()

    def worker(chunk):
        barrier.wait(timeout=60)
        for token in chunk:
            status, payload, latency_ms = http(
                base, "POST", "/api/trade/orders", token,
                {"activityId": activity_id, "quantity": 1,
                 "requestId": uuid.uuid4().hex})
            message = str(payload.get("message", ""))
            if status == 200 and payload.get("code") in (0, 200):
                kind = "success"
            elif status == 429:
                kind = "rate_limited"
            elif "库存不足" in message:
                kind = "out_of_stock"
            else:
                kind = f"other_http_{status}"
            with lock:
                results.append((kind, latency_ms))

    chunks = [tokens[i::concurrency] for i in range(concurrency)]
    started = time.perf_counter()
    with concurrent.futures.ThreadPoolExecutor(max_workers=concurrency) as pool:
        list(pool.map(worker, chunks))
    wall = time.perf_counter() - started

    counts = {}
    for kind, _ in results:
        counts[kind] = counts.get(kind, 0) + 1
    latencies = sorted(lat for _, lat in results)
    success = counts.get("success", 0)

    stock_rows = must(base, "GET", "/api/admin/stock", admin_token)
    row = next(r for r in stock_rows if r["activityId"] == activity_id)
    equation_ok = (row["availableStock"] + row["lockedStock"] + row["soldStock"]
                   == row["totalStock"] == stock)
    no_oversell = success <= stock and row["lockedStock"] == success \
        and row["availableStock"] == stock - success
    result = {
        "concurrency": concurrency, "requests": requests, "stock": stock,
        "activity_id": activity_id, "wall_seconds": wall,
        "throughput": requests / wall if wall else 0,
        "p50_ms": percentile(latencies, 50), "p95_ms": percentile(latencies, 95),
        "mean_ms": statistics.mean(latencies) if latencies else 0,
        "max_ms": latencies[-1] if latencies else 0,
        "counts": counts, "stock_row": row,
        "equation_ok": equation_ok, "no_oversell": no_oversell,
    }
    print(f"[档{tier_idx}] 完成 {wall:.2f}s 吞吐 {result['throughput']:.1f} req/s "
          f"P50 {result['p50_ms']:.0f}ms P95 {result['p95_ms']:.0f}ms "
          f"分布 {counts} 不超卖={no_oversell} 等式={equation_ok}", flush=True)
    return result


def mem_total_gib():
    try:
        for line in Path("/proc/meminfo").read_text().splitlines():
            if line.startswith("MemTotal:"):
                return int(line.split()[1]) / 1024 / 1024
    except OSError:
        pass
    return None


def render_report(base, tiers, started_at, original_rate):
    mem = mem_total_gib()
    lines = [
        "# 锁单并发压测结果",
        "",
        f"- 运行时间：{started_at}",
        f"- 目标：`{base}`，后端 **local profile**（H2 内存库 + 进程内库存/消息/限流组件，语义与 prod 对齐）",
        f"- 机器规格（实测）：CPU {os.cpu_count()} 核"
        + (f"，内存 {mem:.1f} GiB" if mem else "")
        + f"，{platform.system()} {platform.machine()}，Python {platform.python_version()} 标准库并发客户端",
        "- 方法：每档新建限量库存活动（库存 = 请求数一半），每请求使用独立注册用户与独立 `requestId`，",
        "  `threading.Barrier` 同步起跑后并发 `POST /api/trade/orders`（数量 1）。",
        f"- 限流处理：压测前经管理接口把阈值由 {original_rate['threshold']}/{original_rate['windowSeconds']}s "
        "调高到 100000/60s 以隔离限流因素（且每用户仅一单、计数键含用户身份），测后恢复原配置；",
        "  因此下表 429 应为 0，若出现说明限流仍在干扰，结果需重测。",
        "",
        "| 并发 | 请求 | 库存 | 成功锁单 | 库存不足 | 限流 429 | 其他 | 吞吐 (req/s) | P50 (ms) | P95 (ms) | 平均 (ms) | 最大 (ms) |",
        "|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|",
    ]
    for t in tiers:
        c = t["counts"]
        other = sum(v for k, v in c.items()
                    if k not in ("success", "out_of_stock", "rate_limited"))
        lines.append(
            f"| {t['concurrency']} | {t['requests']} | {t['stock']} | {c.get('success', 0)} "
            f"| {c.get('out_of_stock', 0)} | {c.get('rate_limited', 0)} | {other} "
            f"| {t['throughput']:.1f} | {t['p50_ms']:.0f} | {t['p95_ms']:.0f} "
            f"| {t['mean_ms']:.0f} | {t['max_ms']:.0f} |")
    lines += ["", "## 一致性校验（每档压测后查管理端库存）", ""]
    for t in tiers:
        r = t["stock_row"]
        lines.append(
            f"- 并发 {t['concurrency']}：成功 {t['counts'].get('success', 0)} 单 ≤ 库存 {t['stock']}，"
            f"库存 可用 {r['availableStock']} + 锁定 {r['lockedStock']} + 已售 {r['soldStock']} "
            f"= 总量 {r['totalStock']}，等式{'成立' if t['equation_ok'] else '不成立'}，"
            f"{'未超卖' if t['no_oversell'] else '**疑似超卖，需排查**'}。")
    lines += [
        "",
        "## 如何解读",
        "",
        "- 本压测验证的是**并发下不超卖与库存等式**，以及 local profile 下锁单链路的相对延迟量级；",
        "  H2 与进程内组件省去了网络与真实中间件开销，数字**不能**外推为生产环境（MySQL 8 + Redis + RabbitMQ）性能，",
        "  也不是容量承诺。生产评估需在本机 `docker compose` 全栈下用同一脚本复测并对比。",
        "- 延迟包含试算的异步数据加载、库存预扣、DB 条件更新、订单与 outbox 同事务落库的完整链路；",
        "  高并发档 P95 上升主要来自线程池排队与单机 CPU 竞争，而非单点锁串行化全部请求。",
        "- 复现：启动后端后运行 `python3 scripts/stress_lock_order.py`（默认三档），",
        "  或 `--quick` 只跑一档小规模冒烟。脚本测后自动恢复原限流配置；压测产生的商品/活动/订单会留在库中，",
        "  local profile 为内存库，重启即清空。",
        "",
    ]
    return "\n".join(lines)


def main():
    parser = argparse.ArgumentParser(description="锁单并发压测（标准库）")
    parser.add_argument("--base-url", default="http://localhost:8080")
    parser.add_argument("--out", default=str(
        Path(__file__).resolve().parent.parent / "docs" / "demo" / "stress-result.md"))
    parser.add_argument("--admin-user", default="admin")
    parser.add_argument("--admin-password", default="admin123")
    parser.add_argument("--quick", action="store_true", help="只跑 10 并发/50 请求一档")
    args = parser.parse_args()
    base = args.base_url.rstrip("/")
    tiers_spec = [(10, 50)] if args.quick else [(10, 50), (50, 100), (100, 200)]
    run_id = datetime.now().strftime("%H%M%S")
    started_at = datetime.now().strftime("%Y-%m-%d %H:%M:%S")

    health = must(base, "GET", "/api/health")
    print("health:", health)
    admin = must(base, "POST", "/api/auth/login",
                 body={"username": args.admin_user, "password": args.admin_password})["token"]
    original_rate = must(base, "GET", "/api/admin/ratelimit", admin)
    print(f"原限流配置 {original_rate['threshold']}/{original_rate['windowSeconds']}s，"
          "压测期间调高到 100000/60s", flush=True)
    must(base, "PUT", "/api/admin/ratelimit", admin,
         {"threshold": 100000, "windowSeconds": 60,
          "blacklist": original_rate.get("blacklist", [])})
    tiers = []
    try:
        for idx, (concurrency, requests) in enumerate(tiers_spec, 1):
            tiers.append(run_tier(base, admin, run_id, idx, concurrency, requests))
    finally:
        must(base, "PUT", "/api/admin/ratelimit", admin,
             {"threshold": original_rate["threshold"],
              "windowSeconds": original_rate["windowSeconds"],
              "blacklist": original_rate.get("blacklist", [])})
        print("限流配置已恢复", flush=True)

    report = render_report(base, tiers, started_at, original_rate)
    out = Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(report, encoding="utf-8")
    print(f"\n报告已写入 {out}\n")
    print(report)
    if not all(t["no_oversell"] and t["equation_ok"] for t in tiers):
        print("校验失败：存在超卖或库存等式不成立", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
