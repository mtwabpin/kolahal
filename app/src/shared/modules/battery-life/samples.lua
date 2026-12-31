-- The levels this plugin noted, and what they say.
local samples = {}

local DAY = 86400
local KEEP = 15 * DAY
-- Between two notes further apart than this the phone was off, or Kolahal wasn't running: what was lost there isn't
-- known to be of any use of it.
local GAP = 14 * 3600
-- More than this many percent gone within a minute wasn't used: Android corrected what it takes the level to be.
local JUMP = 5

-- use is 1 from an unlock to the screen going off. A row says how it is from its time on.
if db.query("PRAGMA user_version")[1].user_version == 0 then
  db.transaction(function()
    db.exec("CREATE TABLE IF NOT EXISTS sample (at INTEGER PRIMARY KEY, level INTEGER NOT NULL, charging INTEGER NOT NULL, use INTEGER NOT NULL)")
    db.exec("PRAGMA user_version = 1")
  end)
end

local function last() return db.query("SELECT at, level, charging, use FROM sample ORDER BY at DESC LIMIT 1")[1] end

-- Notes how the battery is now, if that says something new.
function samples.add(event, now)
  local b, name = device.battery(), event and event.name
  local level = event and event.level or b.level
  if not level then return end
  local before = last()
  -- The clock was set back: what is noted for later than now would come after it.
  if before and before.at > now then
    db.exec("DELETE FROM sample WHERE at > ?", { now })
    before = last()
  end
  local charging = b.charging and 1 or 0
  -- The phone may still say how it was a moment ago.
  if name == "charger" then charging = 1 elseif name == "unplug" then charging = 0 end
  local use = before and before.use or 1
  if name == "unlock" then use = 1 elseif name == "screen-off" then use = 0 end
  if before and before.level == level and before.charging == charging and before.use == use and now - before.at < 1500 then return end
  db.exec("INSERT OR REPLACE INTO sample VALUES (?, ?, ?, ?)", { now, math.floor(level + 0.5), charging, use })
  if now % 20 == 0 then db.exec("DELETE FROM sample WHERE at < ?", { now - KEEP }) end
end

local function since(t)
  local rows = db.query("SELECT at, level, charging, use FROM sample WHERE at >= ? ORDER BY at", { t })
  -- The one before, for how it was at the start.
  local first = db.query("SELECT at, level, charging, use FROM sample WHERE at < ? ORDER BY at DESC LIMIT 1", { t })[1]
  if first then table.insert(rows, 1, first) end
  return rows
end

-- What the battery lost from each note to the next, away from the charger: calls each(seconds, percent, in use, from, to).
local function losses(rows, each)
  for i = 2, #rows do
    local a, b = rows[i - 1], rows[i]
    -- A level that went up without a charger is a charge that nobody noted.
    local lost = a.level - b.level
    if a.charging == 0 and b.at - a.at <= GAP and lost >= 0 and (lost <= JUMP or b.at - a.at > 60) then each(b.at - a.at, lost, a.use == 1, a.at, b.at) end
  end
end

-- All that the card and the page say about now.
function samples.facts(now)
  local rows = since(now - 2 * DAY)
  local f = { now = now, first = rows[1] and rows[1].at }
  local newest = rows[#rows]
  if not newest then return f end
  f.level, f.charging = newest.level, newest.charging == 1

  -- The pace: the losses of the last 12 hours away from the charger, within two days.
  local parts = {}
  losses(rows, function(s, p, use) parts[#parts + 1] = { s, p, use } end)
  local time, lost = 0, 0
  for i = #parts, 1, -1 do
    if time >= 12 * 3600 then break end
    time, lost = time + parts[i][1], lost + parts[i][2]
  end
  if time >= 7200 and lost >= 3 then
    f.pace = lost / time * 3600
    if not f.charging then f.left = f.level / lost * time end
  end

  -- What it loses an hour in use and not in use.
  local t, p = { [true] = 0, [false] = 0 }, { [true] = 0, [false] = 0 }
  for _, x in ipairs(parts) do t[x[3]], p[x[3]] = t[x[3]] + x[1], p[x[3]] + x[2] end
  if t[true] >= 1800 then f.inUse, f.inUseTime = p[true] / t[true] * 3600, t[true] end
  if t[false] >= 3600 then f.rest, f.restTime = p[false] / t[false] * 3600, t[false] end

  -- Since the charger went in or came out.
  local turn = #rows
  while turn > 1 and rows[turn - 1].charging == newest.charging do turn = turn - 1 end
  local from = rows[turn]
  if turn > 1 then
    f.since, f.from = from.at, from.level
    if f.charging then
      local gained, took = f.level - from.level, now - from.at
      -- Plugged in, but the level stands still: a charge limit, or a charger that is too weak.
      local rose = from.at
      for i = turn + 1, #rows do if rows[i].level > rows[i - 1].level then rose = rows[i].at end end
      f.held = f.level < 100 and now - rose > math.max(1800, gained > 0 and 3 * (rose - from.at) / gained or 0)
      if f.level < 100 and not f.held and gained >= 3 and took >= 300 then f.full = (100 - f.level) / gained * took end
    else
      f.used, f.usedInUse = 0, 0
      losses(table.move(rows, turn, #rows, 1, {}), function(_, lostNow, use, _, _)
        f.used = f.used + lostNow
        if use then f.usedInUse = f.usedInUse + lostNow end
      end)
    end
  end

  -- The last 24 hours as 49 points, half an hour apart: the level noted last before each.
  f.points, f.times = {}, {}
  local i = 1
  for k = 0, 48 do
    local at = now - (48 - k) * 1800
    while rows[i + 1] and rows[i + 1].at <= at do i = i + 1 end
    if rows[i].at <= at then f.points[#f.points + 1], f.times[#f.times + 1] = rows[i].level, at end
  end
  return f
end

-- What each of the last [n] days used, the oldest first: { at (its noon), used }, from the first day noted.
function samples.days(now, n)
  local d = os.date("*t", now)
  local function midnight(back) return os.time({ year = d.year, month = d.month, day = d.day - back, hour = 0 }) end
  local starts, out = {}, {}
  for i = 1, n + 1 do starts[i] = midnight(n - i) end
  for i = 1, n do out[i] = { at = os.time({ year = d.year, month = d.month, day = d.day - n + i, hour = 12 }), used = 0 } end
  local rows = since(starts[1])
  losses(rows, function(s, p, _, from, to)
    if p == 0 then return end
    -- A night goes over midnight: each day gets its share.
    for i = 1, n do
      local both = math.min(to, starts[i + 1]) - math.max(from, starts[i])
      if both > 0 then out[i].used = out[i].used + p * both / s end
    end
  end)
  while #out > 0 and rows[1] and out[1].at + DAY / 2 <= rows[1].at do table.remove(out, 1) end
  return out
end

-- The last [n] charges, the newest first: { from, to, start, stop }; one that is still on has no stop.
function samples.charges(now, n)
  local out, open = {}, nil
  for _, r in ipairs(since(now - KEEP)) do
    if r.charging == 1 and not open then
      open = { from = r.level, to = r.level, start = r.at }
    elseif open then
      open.to = math.max(open.to, r.level)
      if r.charging == 0 then
        open.stop = r.at
        -- A cable that was in for a moment is no charge.
        if open.to > open.from then table.insert(out, 1, open) end
        open = nil
      end
    end
  end
  if open then table.insert(out, 1, open) end
  while #out > n do table.remove(out) end
  return out
end

return samples
