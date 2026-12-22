-- ARGV 分别为 Cookie、空闲期限、续期间隔，值为 0 时只读。第四项为服务端定义的读取范围。
local key = KEYS[1]
local state = redis.call('hmget', key, 'id', 'alias', 'aliasUntil', 'last', 'absolute')
if not state[1] then
  return {}
end

local time = redis.call('time')
local now = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
if state[1] ~= ARGV[1] and (state[2] ~= ARGV[1] or tonumber(state[3]) <= now) then
  return {}
end

local last = tonumber(state[4])
local absolute = tonumber(state[5])
local idle = tonumber(ARGV[2])
if now >= math.min(last + idle, absolute) then
  redis.call('del', key)
  return {}
end

local interval = tonumber(ARGV[3])
local renewed = interval > 0 and now - last >= interval
if renewed then
  redis.call('hset', key, 'last', now)
  redis.call('pexpireat', key, math.min(now + idle, absolute))
end

-- 与 BffSessionHash 的列顺序保持一致，不返回字段名、历史别名和锁信息。
local result
if ARGV[4] == 'BEARER' then
  -- 代理只需要已签名的访问令牌。保留完整性检查，不将权限和角色列表重复发给代理。
  if redis.call('hexists', key, 'permissions') == 0 or redis.call('hexists', key, 'roles') == 0 then
    return redis.error_reply('Invalid session data')
  end
  result = redis.call('hmget', key, 'user', 'username', 'tenant', 'code', 'isolation', 'version', 'csrf')
  result[6], result[7], result[8], result[9] = '', '', result[6], result[7]
else
  result = redis.call('hmget', key, 'user', 'username', 'tenant', 'code', 'isolation',
    'permissions', 'roles', 'version', 'csrf')
end
result[10] = state[1]
result[11] = renewed and tostring(now) or state[4]
result[12] = state[5]
result[13] = renewed and '1' or '0'

if ARGV[4] == 'PROFILE' then
  if redis.call('hstrlen', key, 'access') == 0 then
    return redis.error_reply('Invalid session data')
  end
elseif ARGV[4] == 'BEARER' or ARGV[4] == 'PROXY' then
  local tokens = redis.call('hmget', key, 'access', 'accessAt')
  result[14] = tokens[1]
  result[15] = tokens[2]
elseif ARGV[4] == 'FULL' then
  local tokens = redis.call('hmget', key, 'access', 'accessAt', 'refresh', 'refreshAt', 'created')
  for index = 1, 5 do
    result[13 + index] = tokens[index]
  end
else
  return redis.error_reply('Invalid session projection')
end
return result
