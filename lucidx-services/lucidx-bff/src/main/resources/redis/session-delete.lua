-- 只允许当前 Cookie 或仍在 30 秒并发窗口内的前一个 Cookie 注销。
local state = redis.call('hmget', KEYS[1], 'id', 'alias', 'aliasUntil')
if not state[1] then
  return 0
end
if ARGV[2] ~= '' then
  if state[1] ~= ARGV[1] or redis.call('get', KEYS[2]) ~= ARGV[2] then
    return 0
  end
elseif state[1] ~= ARGV[1] then
  local time = redis.call('time')
  local now = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
  if state[2] ~= ARGV[1] or tonumber(state[3]) <= now then
    return 0
  end
end
return redis.call('del', KEYS[1], KEYS[2])
