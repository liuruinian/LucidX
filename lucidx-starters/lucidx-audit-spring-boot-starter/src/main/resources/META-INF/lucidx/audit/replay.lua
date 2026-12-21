-- 已排查原因后，按死信流 ID 手工重放一条。重复调用不再投递。
local pending, dead = KEYS[1], KEYS[2]
local row = redis.call('XRANGE', dead, ARGV[1], ARGV[1])
if #row == 0 then
  return 0
end
local fields = row[1][2]
for i = 1, #fields, 2 do
  if fields[i] == 'event' then
    redis.call('XADD', pending, '*', 'event', fields[i + 1])
    redis.call('XDEL', dead, ARGV[1])
    return 1
  end
end
return redis.error_reply('missing audit payload')
