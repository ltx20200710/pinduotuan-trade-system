#!/usr/bin/env bash
B=${BASE_URL:-http://127.0.0.1:8080}
echo "== 健康检查 =="; curl -s $B/api/health; echo
echo "== 首页HTML(前端) =="; curl -s $B/ | head -c 200; echo
TOKEN=$(curl -s -X POST $B/api/auth/login -H 'Content-Type: application/json' -d '{"username":"user","password":"user123"}' | python3 -c "import sys,json;print(json.load(sys.stdin)['data']['token'])")
echo "== 登录 user 成功, token长度=${#TOKEN} =="
echo "== 活动列表(节选) =="; curl -s $B/api/activities | python3 -c "import sys,json;print(json.dumps(json.load(sys.stdin),ensure_ascii=False,indent=2))" | head -30
echo "== 优惠试算 活动1 =="; curl -s -X POST $B/api/trade/trial -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"activityId":1,"quantity":1}'; echo
ORDER=$(curl -s -X POST $B/api/trade/orders -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"activityId":1,"quantity":1,"requestId":"smoke-$(date +%s)"}')
echo "== 锁单 =="; echo "$ORDER"
NO=$(echo "$ORDER" | python3 -c "import sys,json;print(json.load(sys.stdin)['data']['orderNo'])")
echo "== 重复提交(同requestId)应返回同单 =="; curl -s -X POST $B/api/trade/orders -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"activityId":1,"quantity":1,"requestId":"smoke-$(date +%s)"}' | python3 -c "import sys,json;d=json.load(sys.stdin)['data'];print(d['orderNo'],d['status'])"
echo "== 收银台支付 =="; curl -s -X POST $B/api/trade/orders/$NO/pay -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"success":true,"channel":"WECHAT"}'; echo
echo "== 我的订单 =="; curl -s $B/api/trade/orders/mine -H "Authorization: Bearer $TOKEN" | python3 -c "import sys,json;print(json.dumps(json.load(sys.stdin),ensure_ascii=False,indent=2))" | head -25
echo "== 订单详情与事件 =="; curl -s $B/api/trade/orders/$NO -H "Authorization: Bearer $TOKEN" | python3 -c "import sys,json;print(json.dumps(json.load(sys.stdin),ensure_ascii=False,indent=2))" | tail -30
ATOKEN=$(curl -s -X POST $B/api/auth/login -H 'Content-Type: application/json' -d '{"username":"admin","password":"admin123"}' | python3 -c "import sys,json;print(json.load(sys.stdin)['data']['token'])")
echo "== 管理端库存 =="; curl -s $B/api/admin/stock -H "Authorization: Bearer $ATOKEN"; echo
echo "== 管理端限流配置 =="; curl -s $B/api/admin/ratelimit -H "Authorization: Bearer $ATOKEN"; echo
echo "== 管理端消息(outbox) =="; curl -s $B/api/admin/messages -H "Authorization: Bearer $ATOKEN" | python3 -c "import sys,json;print(json.dumps(json.load(sys.stdin),ensure_ascii=False,indent=2))" | head -30
