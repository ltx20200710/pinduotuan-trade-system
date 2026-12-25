#!/usr/bin/env python3
"""用 Playwright Chromium 真实操作拼多团前端并截图到 docs/demo/pages/。
前置：后端已启动（./start.sh，http://localhost:8080），已 pip install playwright 并 playwright install chromium（官方源）。
用法：python3 scripts/screenshot_pages.py [base_url]
"""
import sys
from pathlib import Path
from playwright.sync_api import sync_playwright

BASE = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080"
OUT = Path(__file__).resolve().parent.parent / "docs" / "demo" / "pages"
OUT.mkdir(parents=True, exist_ok=True)

def shot(page, name):
    page.wait_for_timeout(700)
    page.screenshot(path=str(OUT / name))
    print("saved", OUT / name)

def login(page, username, password):
    page.get_by_role("button", name="登录 / 注册").click()
    page.get_by_placeholder("请输入用户名").fill(username)
    page.get_by_placeholder("请输入密码").fill(password)
    page.get_by_role("button", name="登 录").click()
    page.wait_for_selector("text=退出", timeout=10000)
    page.wait_for_load_state("networkidle")

with sync_playwright() as p:
    browser = p.chromium.launch()
    page = browser.new_page(viewport={"width": 1440, "height": 900})
    console_errors = []
    page.on("pageerror", lambda e: console_errors.append(str(e)))
    page.on("console", lambda m: console_errors.append(m.text) if m.type == "error" else None)
    page.goto(BASE, wait_until="networkidle")

    # 1 登录页
    page.get_by_role("button", name="登录 / 注册").click()
    page.wait_for_selector("text=登录后参与拼团")
    shot(page, "01-login.png")

    # 2 登录 user 后首页
    page.get_by_placeholder("请输入用户名").fill("user")
    page.get_by_placeholder("请输入密码").fill("user123")
    page.get_by_role("button", name="登 录").click()
    page.wait_for_selector("text=退出", timeout=10000)
    page.wait_for_load_state("networkidle")
    page.wait_for_timeout(3000)
    page.evaluate("window.scrollTo(0, 430)")
    shot(page, "02-home-activities.png")
    page.evaluate("window.scrollTo(0, 0)")
    page.wait_for_timeout(400)

    # 3 活动详情：优惠试算
    page.get_by_role("button", name="去开团 / 参团").first.click()
    page.wait_for_selector("text=优惠试算明细", timeout=10000)
    page.evaluate("window.scrollTo(0, 300)")
    shot(page, "03-trial-order.png")
    page.evaluate("window.scrollTo(0, 0)")
    shot(page, "07-activity-detail.png")

    # 确认订单（收货信息）-> 提交 -> 收银台 -> 支付 -> 我的订单
    page.get_by_role("button", name="立即开团 / 参团").click()
    page.wait_for_selector("text=收货信息", timeout=10000)
    page.get_by_placeholder("请填写收货人姓名").fill("林小满")
    page.get_by_placeholder("请填写 11 位手机号").fill("13800138000")
    page.get_by_placeholder("省 / 市 / 区 / 街道 / 门牌号").fill("上海市徐汇区漕宝路 100 号")
    page.get_by_role("button", name="提交订单").click()
    page.wait_for_selector("text=选择支付方式", timeout=10000)
    page.wait_for_timeout(3000)
    shot(page, "08-cashier.png")
    page.get_by_role("button", name="确认支付").click()
    page.wait_for_selector("text=支付成功", timeout=10000)
    page.get_by_role("button", name="查看我的订单").click()
    page.wait_for_selector("text=已支付", timeout=10000)
    page.wait_for_timeout(3000)
    shot(page, "04-my-orders.png")

    # 个人中心（账号信息 + 修改密码）
    page.get_by_role("button", name="个人中心").click()
    page.wait_for_selector("text=修改密码", timeout=10000)
    page.wait_for_timeout(3600)
    shot(page, "11-profile.png")

    # 5/6 管理端
    page.get_by_role("button", name="退出", exact=True).click()
    page.wait_for_timeout(800)
    login(page, "admin", "admin123")
    page.get_by_role("button", name="管理端").click()
    page.wait_for_selector("text=订单状态分布", timeout=10000)
    page.wait_for_timeout(3600)
    shot(page, "09-admin-dashboard.png")
    page.get_by_role("button", name="用户管理").first.click()
    page.wait_for_selector("text=禁用后该账号将立即退出登录", timeout=10000)
    shot(page, "10-admin-users.png")
    page.get_by_role("button", name="商品管理").click()
    page.wait_for_load_state("networkidle")
    page.wait_for_timeout(3600)
    shot(page, "05-admin-products.png")
    page.get_by_role("button", name="限流配置").click()
    page.wait_for_selector("text=保存并下发配置", timeout=10000)
    shot(page, "06-admin-ratelimit.png")

    # 移动端 390x844：首页 / 详情 / 订单，并检测横向溢出
    mobile = browser.new_context(viewport={"width": 390, "height": 844},
                                 is_mobile=True, has_touch=True)
    mp = mobile.new_page()
    def mobile_shot(name):
        mp.wait_for_timeout(700)
        overflow = mp.evaluate(
            "document.documentElement.scrollWidth - window.innerWidth")
        print(f"mobile {name} horizontal-overflow={overflow}px")
        assert overflow <= 0, f"{name} 出现横向滚动: {overflow}px"
        mp.screenshot(path=str(OUT / name))
        print("saved", OUT / name)
    mp.goto(BASE, wait_until="networkidle")
    mp.get_by_role("button", name="登录 / 注册").click()
    mp.get_by_placeholder("请输入用户名").fill("user")
    mp.get_by_placeholder("请输入密码").fill("user123")
    mp.get_by_role("button", name="登 录").click()
    mp.wait_for_selector("text=热门拼团", timeout=10000)
    mp.wait_for_timeout(3600)
    mobile_shot("12-mobile-home.png")
    mp.get_by_role("button", name="去开团 / 参团").first.click()
    mp.wait_for_selector("text=优惠试算明细", timeout=10000)
    mobile_shot("13-mobile-detail.png")
    mp.get_by_role("banner").get_by_role("button", name="我的订单").click()
    mp.wait_for_selector("text=已支付", timeout=10000)
    mp.wait_for_timeout(800)
    mobile_shot("14-mobile-orders.png")
    mobile.close()
    browser.close()
    assert not console_errors, f"页面控制台错误: {console_errors}"
    print("console errors: none")
print("done")
