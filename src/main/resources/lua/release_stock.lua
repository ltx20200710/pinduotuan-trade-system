-- 释放预扣并清除用户标记（幂等：标记不存在时不重复回补）
-- KEYS[1]=库存键 KEYS[2]=用户标记键 ARGV[1]=数量
if redis.call('EXISTS', KEYS[2]) == 0 then return 0 end
redis.call('DEL', KEYS[2])
return redis.call('INCRBY', KEYS[1], tonumber(ARGV[1]))
