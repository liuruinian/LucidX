-- KEYS 为授权记录、旧索引、新索引。所有键显式传入且同槽，令牌原文不参与键名。
-- ARGV 为授权 ID、预期版本、旧索引数、新记录、记录绝对期限、各新索引绝对期限。
local current = redis.call('get', KEYS[1])
local expected = ARGV[2]
if current then
  if expected == '' or string.sub(current, 1, 36) ~= expected then
    return 0
  end
elseif expected ~= '' then
  return 0
end

local first = 2 + tonumber(ARGV[3])
local deleting = ARGV[4] == ''
local time = redis.call('time')
local now = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
if not deleting and tonumber(ARGV[5]) <= now then
  return 0
end

-- Redis 脚本中途报错不会回滚。先校验所有索引归属，再开始写入。
for i = 2, #KEYS do
  local owner = redis.call('get', KEYS[i])
  if owner and owner ~= ARGV[1] then
    return 0
  end
end

for i = 2, first - 1 do
  redis.call('del', KEYS[i])
end
if deleting then
  redis.call('del', KEYS[1])
  return 1
end

redis.call('set', KEYS[1], ARGV[4], 'PXAT', ARGV[5])
for i = first, #KEYS do
  local expires = ARGV[6 + i - first]
  if tonumber(expires) > now then
    redis.call('set', KEYS[i], ARGV[1], 'PXAT', expires)
  end
end
return 1
