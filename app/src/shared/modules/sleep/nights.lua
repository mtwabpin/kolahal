-- Turns the screen going off and the unlocks into nights, and keeps them.
local nights = {}

local HOUR = 3600
local SHORTEST, LONGEST = 3 * HOUR, 16 * HOUR
-- A look at the phone this short, before this hour of the morning, doesn't end the night.
local LOOK, MORNING = 15 * 60, 6

-- night: the day it ended on, when the phone was put down and taken up, the seconds of looks between, and by hand (1)
-- or measured (0). By hand the first time is the one of falling asleep.
if db.query("PRAGMA user_version")[1].user_version == 0 then
  db.transaction(function()
    db.exec("CREATE TABLE IF NOT EXISTS night (day TEXT PRIMARY KEY, down INTEGER NOT NULL, up INTEGER NOT NULL, awake INTEGER NOT NULL DEFAULT 0, hand INTEGER NOT NULL DEFAULT 0)")
    db.exec("PRAGMA user_version = 1")
  end)
end

local function number(text, default, low, high)
  local n = tonumber((tostring(text or ""):gsub(",", ".")))
  if not n or n ~= n then n = default end
  return math.max(low, math.min(high, n))
end
local GOAL = math.floor(number(options.goal, 8, 3, 14) * HOUR)
local FALLING = math.floor(number(options.falling, 15, 0, 90) * 60)

local function hour(t) return tonumber(os.date("%H", t)) end
local function dayOf(t) return os.date("%Y-%m-%d", t) end
local function kept(key) return math.tointeger(tonumber(store.get(key))) end
-- The noon of a day, [move] days later; noon keeps clear of the hour a clock change adds or removes.
local function noon(day, move)
  local y, m, d = tostring(day):match("^(%d%d%d%d)%-(%d%d)%-(%d%d)$")
  if not y then return nil end
  return os.time({ year = tonumber(y), month = tonumber(m), day = tonumber(d) + (move or 0), hour = 12 })
end

-- The screen went off. After a use that is when the phone was put down; after a glance at the lock screen it isn't.
function nights.down(now)
  if store.get("using") ~= "1" then return end
  store.set("using", nil)
  store.set("last", now)
end

-- The phone was unlocked. Returns whether that changed a night.
function nights.up(now)
  local down = kept("last")
  store.set("using", "1")
  -- In case the screen going off isn't heard of, as Android tells of it at most every 30 seconds.
  store.set("last", now)
  if not down or down >= now then return false end

  local from, to, awake = kept("from"), kept("to"), kept("awake") or 0
  local look = to and down - to
  if from and look >= 0 and look <= LOOK and hour(to) < MORNING then
    awake = awake + look
  else
    from, awake = down, 0
  end
  store.set("from", from)
  store.set("to", now)
  store.set("awake", awake)

  local slept = now - from - awake
  if slept < SHORTEST or now - from > LONGEST then return false end
  if hour(now) < 3 or hour(now) >= 15 or (hour(from) >= 8 and hour(from) < 19) then return false end
  local day = dayOf(now)
  local had = db.query("SELECT down, up, awake, hand FROM night WHERE day = ?", { day })[1]
  if had and (had.hand == 1 or had.up - had.down - had.awake >= slept) then return false end
  db.exec("INSERT OR REPLACE INTO night (day, down, up, awake, hand) VALUES (?, ?, ?, ?, 0)", { day, from, now, awake })
  return true
end

-- A night typed in: from and to are times of day. Returns what is wrong and with which field, or nil.
function nights.write(day, from, to, now)
  local at = noon(day)
  if not at then return "Required", "day" end
  if dayOf(at) > dayOf(now) then return "That night is still to come", "day" end
  local h1, m1 = tostring(from or ""):match("^(%d%d?):(%d%d)$")
  local h2, m2 = tostring(to or ""):match("^(%d%d?):(%d%d)$")
  if not h1 then return "Required", "from" end
  if not h2 then return "Required", "to" end
  local d = os.date("*t", at)
  local function moment(back, h, m) return os.time({ year = d.year, month = d.month, day = d.day - back, hour = tonumber(h), min = tonumber(m) }) end
  local up = moment(0, h2, m2)
  local down = moment(0, h1, m1)
  -- 23:00 to 7:00 began the day before.
  if down >= up then down = moment(1, h1, m1) end
  if up > now then return "That time is still to come", "to" end
  if up - down > LONGEST then return "That is over 16 hours", "to" end
  db.exec("INSERT OR REPLACE INTO night (day, down, up, awake, hand) VALUES (?, ?, ?, 0, 1)", { day, down, up })
end

-- Deletes a night. Returns the words that bring it back.
function nights.remove(day)
  local n = db.query("SELECT day, down, up, awake, hand FROM night WHERE day = ?", { day })[1]
  if not n then return nil end
  db.exec("DELETE FROM night WHERE day = ?", { day })
  return table.concat({ "put", n.day, n.down, n.up, n.awake, n.hand }, " ")
end
function nights.put(day, ...)
  local n = {}
  for i, v in ipairs({ ... }) do n[i] = math.tointeger(tonumber(v)) end
  if noon(day) and #n == 4 then
    db.exec("INSERT OR REPLACE INTO night (day, down, up, awake, hand) VALUES (?, ?, ?, ?, ?)", { day, n[1], n[2], n[3], n[4] })
  end
end

-- What there is to say: the last 60 nights with their from, to and slept, the last 14 days in a row, and the alarm.
function nights.facts(now, alarm)
  local f = { now = now, goal = GOAL, falling = FALLING, list = {}, days = {}, today = dayOf(now) }
  local by = {}
  for i, n in ipairs(db.query("SELECT day, down, up, awake, hand FROM night ORDER BY day DESC LIMIT 60")) do
    local from = n.hand == 1 and n.down or n.down + FALLING
    local one = { day = n.day, at = noon(n.day), from = from, to = n.up, awake = n.awake, slept = math.max(0, n.up - from - n.awake), hand = n.hand == 1 }
    f.list[i], by[n.day] = one, one
  end
  for i = 1, 14 do
    local at = noon(f.today, i - 14)
    f.days[i] = { at = at, night = by[dayOf(at)] }
  end
  f.last = by[f.today]

  -- The average of the last seven days, and of the seven before.
  local function average(a, b)
    local sum, count = 0, 0
    for i = a, b do
      if f.days[i].night then sum, count = sum + f.days[i].night.slept, count + 1 end
    end
    return count > 0 and sum // count or nil, count
  end
  f.average, f.count = average(8, 14)
  f.before = average(1, 7)

  -- For the next alarm, when that is one of the coming night: until when to put the phone away.
  if alarm and alarm > now and alarm - now < 20 * HOUR and hour(alarm) >= 2 and hour(alarm) < 14 then
    f.alarm = alarm
    f.bed = alarm - GOAL - FALLING
  end
  return f
end

return nights
