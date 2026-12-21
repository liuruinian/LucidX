-- 新建只能写空键，轮换要求旧 ID、租约和绝对期限同时匹配。两个键使用相同 hash tag。
local key = KEYS[1]
local old = ARGV[1]
local time = redis.call('time')
local now = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
local idle = tonumber(ARGV[3])
local last = tonumber(ARGV[4])
local absolute = tonumber(ARGV[5])
local deadline = math.min(last + idle, absolute)
if deadline <= now then
  return 0
end

if old == '' then
  if redis.call('exists', key) ~= 0 then
    return -1
  end
else
  local current = redis.call('hmget', key, 'id', 'last', 'absolute')
  if current[1] ~= old or redis.call('get', KEYS[2]) ~= ARGV[2] then
    return -1
  end
  if tonumber(current[2]) + idle <= now or tonumber(current[3]) ~= absolute then
    return -1
  end
end

redis.call('hset', key, unpack(ARGV, 6))
if old ~= '' then
  redis.call('hset', key, 'alias', old, 'aliasUntil', now + 30000)
end
redis.call('pexpireat', key, deadline)
return 1
