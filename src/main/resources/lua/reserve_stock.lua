-- 原子预扣：库存判断 + 预扣 + 用户下单标记，三者同成同败
-- KEYS[1]=库存键 KEYS[2]=用户标记键 ARGV[1]=数量 ARGV[2]=标记过期秒
local stock = tonumber(redis.call('GET', KEYS[1]) or '-1')
if stock < 0 then return -2 end
if redis.call('EXISTS', KEYS[2]) == 1 then return -3 end
local qty = tonumber(ARGV[1])
if not qty or qty <= 0 then return -1 end
if stock < qty then return -1 end
redis.call('DECRBY', KEYS[1], qty)
redis.call('SET', KEYS[2], '1', 'EX', tonumber(ARGV[2]))
return stock - qty
