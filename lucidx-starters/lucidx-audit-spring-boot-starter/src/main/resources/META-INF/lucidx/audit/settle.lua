-- 所有键按来源位于同一槽。只有本轮持有者可以确认、计次和转移死信。
local pending, lease, attempts, dead = KEYS[1], KEYS[2], KEYS[3], KEYS[4]
if redis.call('GET', lease) ~= ARGV[1] then
  return -1
end

local maximum = tonumber(ARGV[2])
local moved = 0
for index = 3, #ARGV, 2 do
  local id = ARGV[index]
  local result = ARGV[index + 1]
  local row = redis.call('XRANGE', pending, id, id)
  if #row == 1 then
    local remove = result == 'ACK'
    if not remove then
      local count = redis.call('HINCRBY', attempts, id, 1)
      if result == 'INVALID' or count >= maximum then
        local reason = result == 'INVALID' and 'INVALID' or 'RETRY_EXHAUSTED'
        -- 先写死信再删原始条目。即使写入失败，原消息仍然可查。
        redis.call('XADD', dead, '*', 'original', id, 'reason', reason,
                   'attempts', count, 'event', row[1][2][2])
        moved = moved + 1
        remove = true
      end
    end
    if remove then
      redis.call('XDEL', pending, id)
      redis.call('HDEL', attempts, id)
    end
  end
end
return moved
