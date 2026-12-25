-- 固定窗口限流计数：原子 INCR，首次计数时设置与窗口对齐的 TTL，窗口到期 key 自动消失即重置
-- KEYS[1]=计数键 trade:ratelimit:{接口标识}:{用户/IP身份} ARGV[1]=阈值 ARGV[2]=窗口秒
-- 返回 1=放行（计数<=阈值） 0=超限拒绝
local count = redis.call('INCR', KEYS[1])
if count == 1 then
  redis.call('EXPIRE', KEYS[1], tonumber(ARGV[2]))
end
if count > tonumber(ARGV[1]) then
  return 0
end
return 1
