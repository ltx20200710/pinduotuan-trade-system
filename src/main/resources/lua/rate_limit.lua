-- 滑动窗口限流（Redis ZSET 原子脚本）：消除固定窗口边界突刺
-- KEYS[1]=限流键 trade:ratelimit:{接口标识}:{用户/IP身份}
-- ARGV[1]=阈值 ARGV[2]=窗口毫秒 ARGV[3]=当前时间戳毫秒 ARGV[4]=本次请求唯一成员标识
-- 返回 1=放行 0=超限拒绝
local limit = tonumber(ARGV[1])
local windowMs = tonumber(ARGV[2])
local nowMs = tonumber(ARGV[3])
local member = ARGV[4]

redis.call('ZREMRANGEBYSCORE', KEYS[1], 0, nowMs - windowMs)
local count = redis.call('ZCARD', KEYS[1])
if count >= limit then
  redis.call('PEXPIRE', KEYS[1], windowMs)
  return 0
end
redis.call('ZADD', KEYS[1], nowMs, member)
redis.call('PEXPIRE', KEYS[1], windowMs)
return 1
