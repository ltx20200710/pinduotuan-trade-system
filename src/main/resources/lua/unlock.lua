-- 分布式锁原子释放：仅当锁值等于持有者 token 时才 DEL，防止业务超时后误删他人持有的锁
-- KEYS[1]=锁键 trade:lock:{task}  ARGV[1]=持有者 token
if redis.call('GET', KEYS[1]) == ARGV[1] then
  return redis.call('DEL', KEYS[1])
end
return 0
