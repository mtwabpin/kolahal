-- year.lua: your year on this phone, one card after another, from what Android and Kolahal keep. Nothing leaves the phone.
-- @command
-- @desc Your year on this phone, one card after another: apps, months, the busiest hour, to-dos, notes and a sentence to share. A widget shows one fact a day
-- @usage [<year>]
-- @title Your year
-- @icon calendar_month
-- @author Kolahal
-- @version 1.2
-- @widget stat 2x1
-- @page start
-- @every 1h
-- @uses usage, todos, notes, reminders, clipboard
-- @option line on|off A line in the log on 31 December, when your year is ready
-- @tags year, review, screen time, usage, summary
-- @requires 1.25.0
--
-- Usage:
--   gui year            the page, one card after another: swipe, or tap an arrow
--   gui year start 2026 the page of an earlier year
--   year                the same facts in the log
--   year 2026           those of an earlier year
--
-- Android and Kolahal keep only so much, so this plugin looks once an hour and keeps the numbers in its
-- own database: install it early. Each card says from when its numbers count, and one without enough
-- numbers is left out:
--   Apps     the five apps used most, over the months Android still has (usually six or more).
--   Months   the screen time a day in each of those months.
--   Hours    the screen time of each hour of the day, after a week. It comes from the hourly looks, so
--            it is about right.
--   Days     the day with the most screen time, the one with the most unlocks, and the average of each
--            weekday, after two weeks.
--   Quiet    the longest time with no unlock and no screen time, between two of the hourly looks. The
--            real one was a little longer, never shorter.
--   Lists    to-dos marked as done, notes written and reminders set (a snooze sets a new one). One added and
--            deleted between two looks isn't seen.
--   In short a sentence of it all. Copy copies it.
-- Until the end of January the page shows the year that ended. Its apps and months are kept as they were at
-- the last look in January, for later.
--
-- It keeps counts, days and the numbers Kolahal gives to-dos, notes and reminders, never their text. The
-- sentence names the app you used most: read it before you share it. Each access has its own switch on the
-- plugin's sheet, and what is off is left out. Screen time also needs usage access: allow usage.

local started = event and event.name
local now = os.time()
local date = os.date("*t", now)
local DAY = 86400

-- The day that was `back` days before today, as "2026-11-14". Noon keeps clear of a clock change.
local function day(back)
  return os.date("%Y-%m-%d", os.time({ year = date.year, month = date.month, day = date.day - back, hour = 12 }))
end
local function noon(d)
  local y, m, dd = d:match("^(%d+)-(%d+)-(%d+)$")
  return os.time({ year = tonumber(y), month = tonumber(m), day = tonumber(dd), hour = 12 })
end
local today = day(0)
local function whole(n) return math.floor((tonumber(n) or 0) + 0.5) end
-- "3h 12m" of seconds; whole hours from 100 hours on.
local function span(seconds)
  if seconds >= 360000 then return whole(seconds / 3600) .. "h" end
  return fmt.duration(seconds)
end
-- The same for an average or a stretch, to the nearest minute.
local function about(seconds) return span(whole(seconds / 60) * 60) end
-- 3412 as "3,412".
local function grouped(n)
  local text, k = tostring(whole(n)), nil
  repeat text, k = text:gsub("^(%d+)(%d%d%d)", "%1,%2") until k == 0
  return text
end
local function count(n, one, many) return n .. " " .. (n == 1 and one or many) end

db.exec("CREATE TABLE IF NOT EXISTS unlocks (day TEXT PRIMARY KEY, n INTEGER NOT NULL)")
-- The screen time of each day and of each hour, in seconds. Up to 1.0 both were in minutes, the days in a table
-- of that name: what was counted then is brought over once.
if db.query("PRAGMA user_version")[1].user_version == 0 then
  db.transaction(function()
    db.exec("CREATE TABLE IF NOT EXISTS minutes (day TEXT PRIMARY KEY, n INTEGER NOT NULL)")
    db.exec("CREATE TABLE IF NOT EXISTS hours (year INTEGER, hour INTEGER, n REAL NOT NULL, PRIMARY KEY (year, hour))")
    db.exec("UPDATE minutes SET n = n * 60")
    db.exec("UPDATE hours SET n = n * 60")
    db.exec("ALTER TABLE minutes RENAME TO screen")
    db.exec("PRAGMA user_version = 1")
  end)
end
-- Kolahal 1.25.0 gives seconds, and 1.0 could still write them down as minutes: those days came out 60 times too long.
-- No day has more than a day. Without `last`, the look below reads all the days Android has again.
if db.query("PRAGMA user_version")[1].user_version == 1 then
  db.transaction(function()
    db.exec("UPDATE screen SET n = n / 60 WHERE n > 86400")
    db.exec("PRAGMA user_version = 2")
  end)
  store.set("last", nil)
end
-- What was seen in each list: its number and the day it counts on, NULL for what was there before.
db.exec("CREATE TABLE IF NOT EXISTS seen (list TEXT, id INTEGER, day TEXT, PRIMARY KEY (list, id))")

-- The day a count began, kept the first time it is asked for.
local function began(what, d)
  local key = "began." .. what
  if d and not store.get(key) then store.set(key, d) end
  return store.get(key)
end

-- What the store kept up to 1.0 has `minutes`, and its `perDay` is in minutes too. This makes seconds of both.
local function inSeconds(kept)
  if kept.minutes then
    kept.seconds, kept.minutes = kept.minutes * 60, nil
    if kept.perDay then kept.perDay = kept.perDay * 60 end
  end
  return kept
end

-- ---- The hourly look -----------------------------------------------------------------------------

-- Numbers a day, the oldest first and today last, into `name`.
local function keepDays(name, list)
  if not list or #list == 0 then return end
  local rows = {}
  for i, n in ipairs(list) do rows[i] = { day(#list - i), whole(n) } end
  db.batch("INSERT OR REPLACE INTO " .. name .. " VALUES (?, ?)", rows)
end

-- How much `name` grew since the look on `from`, when that day stood at `was`. Nil when it can't be known.
local function grown(name, from, was)
  local first = db.query("SELECT n FROM " .. name .. " WHERE day = ?", { from })[1]
  if not first then return nil end
  local later = db.query("SELECT sum(n) AS n FROM " .. name .. " WHERE day > ?", { from })[1]
  return first.n - was + (later and later.n or 0)
end
local function at(name) -- today's count so far
  local row = db.query("SELECT n FROM " .. name .. " WHERE day = ?", { today })[1]
  return row and row.n
end

-- Screen time since the last look goes to the hours it took: a look more than two hours ago can't say which.
local function keepHours(last)
  if not last.seconds or now <= last.at or now - last.at > 7200 then return end
  local n = grown("screen", last.day, last.seconds)
  if not n or n <= 0 then return end
  n = math.min(n, now - last.at)
  local from = last.at
  while from < now do
    local d = os.date("*t", from)
    local to = math.min(now, from + 3600 - d.min * 60 - d.sec)
    db.exec("INSERT OR IGNORE INTO hours VALUES (?, ?, 0)", { d.year, d.hour })
    db.exec("UPDATE hours SET n = n + ? WHERE year = ? AND hour = ?", { n * (to - from) / (now - last.at), d.year, d.hour })
    from = to
  end
end

-- The longest quiet stretch: from one look to a later one, with no unlock between and no more than a minute and
-- a half of screen time, which is a glance or two.
local function keepQuiet()
  local u, s = at("unlocks"), at("screen")
  if not u then return end
  local quiet = inSeconds(json.decode(store.get("quiet") or "{}"))
  local still = quiet.at and now > quiet.at and grown("unlocks", quiet.day, quiet.unlocks) == 0
    and (not quiet.seconds or not s or (grown("screen", quiet.day, quiet.seconds) or math.huge) <= 90)
  if still then
    local key = "quiet." .. date.year
    local best = json.decode(store.get(key) or "{}")
    if not best.from or now - quiet.at > best.to - best.from then
      store.set(key, json.encode({ from = quiet.at, to = now }))
    end
  else
    store.set("quiet", json.encode({ at = now, day = today, unlocks = u, seconds = s }))
  end
end

local function keepLists()
  local function known(list)
    local ids = {}
    for _, r in ipairs(db.query("SELECT id FROM seen WHERE list = ?", { list })) do ids[math.floor(r.id)] = true end
    return ids
  end
  local function add(list, rows)
    if #rows > 0 then db.batch("INSERT OR IGNORE INTO seen VALUES ('" .. list .. "', ?, ?)", rows) end
  end
  if allowed("todos") then
    local first, ids, rows, gone = not began("todos"), known("todos"), {}, {}
    began("todos", today)
    local list = todos.list()
    for _, t in ipairs(list) do
      local id = math.floor(t.id)
      if t.done then
        -- The last one done comes first. In a full list, those after a known one are old ones that moved up.
        if ids[id] and #list >= 200 then break end
        if first then rows[#rows + 1] = { id } elseif not ids[id] then rows[#rows + 1] = { id, today } end
      elseif ids[id] then
        gone[#gone + 1] = { id } -- open again: it doesn't count as done
      end
    end
    if first then
      if #rows > 0 then db.batch("INSERT OR IGNORE INTO seen VALUES ('todos', ?, NULL)", rows) end
    else
      add("todos", rows)
    end
    if #gone > 0 then db.batch("DELETE FROM seen WHERE list = 'todos' AND id = ?", gone) end
  end
  if allowed("notes") then
    local list, rows = notes.list(50), {}
    for i, n in ipairs(list) do rows[i] = { math.floor(n.id), os.date("%Y-%m-%d", math.floor(n.created)) } end
    -- A list that isn't full has every note there is. A full one goes back to its last: the pinned come first.
    if #list == 50 then began("notes", rows[50][2]) end
    if not began("notes") then
      began("notes", "0000-01-01")
      store.set("notes.kept", today)
    end
    add("notes", rows)
  end
  if allowed("reminders") then
    local first, rows = not began("reminders"), {}
    began("reminders", today)
    for i, r in ipairs(reminders.list()) do rows[i] = { math.floor(r.id), today } end
    if first then
      for i, r in ipairs(rows) do rows[i] = { r[1] } end
      if #rows > 0 then db.batch("INSERT OR IGNORE INTO seen VALUES ('reminders', ?, NULL)", rows) end
    else
      add("reminders", rows)
    end
  end
end

local function look()
  local last = inSeconds(json.decode(store.get("last") or "{}"))
  -- All the days there are the first time, then those since the last look.
  local days = 30
  if last.at then days = math.max(2, math.min(30, math.ceil((now - last.at) / DAY) + 1)) end
  keepDays("unlocks", device.unlocks(days))
  local screen = usage.days(days)
  keepDays("screen", screen)
  if screen and #screen > 0 then began("hours", today) end
  if last.at then keepHours(last) end
  began("quiet", today)
  keepQuiet()
  keepLists()
  store.set("last", json.encode({ at = now, day = today, seconds = screen and at("screen") or nil }))
end
look()

-- ---- What a year has -----------------------------------------------------------------------------

local word, asked = (args or {})[1], tonumber((args or {})[2])
if word and word:match("^%d%d%d%d$") then word, asked = nil, tonumber(word) end
-- In January the year to look back on is the one that ended, when there is something of it.
local function hasDays(y)
  return #db.query("SELECT day FROM unlocks WHERE day LIKE ? LIMIT 14", { y .. "-%" }) >= 14
end
local current = date.year
if date.month == 1 and hasDays(date.year - 1) then current = date.year - 1 end
local Y = asked and math.floor(asked) or current
local first, last = Y .. "-01-01", Y .. "-12-31"

-- "4 November", with the year when it is another one.
local function said(d)
  local t = noon(d)
  local words = os.date("%d %B", t):gsub("^0", "")
  if d:sub(1, 4) ~= tostring(Y) then words = words .. " " .. d:sub(1, 4) end
  return words
end
-- The day a year's count is from: 1 January, or the day it began.
local function from(d) return d and d > first and d or first end

local HOURS = {}
for h = 0, 23 do
  -- "9 PM", but "21:00".
  local text = fmt.clock(os.time({ year = 2026, month = 6, day = 15, hour = h }))
  HOURS[h] = text:match("^%d+:%d+$") and text or text:gsub(":00", "", 1)
end

-- Android's months. They are those up to now, so the ones of an earlier year are read from what was kept.
local months
if Y == current then
  local s = usage.summary("month")
  if s and s.rows and #s.rows > 0 then
    local total, days, rows = 0, 0, {}
    for _, r in ipairs(s.rows) do
      -- The months of this year, the one that began before it too. Each is named by its own first day.
      if r.to > noon(first) and r.from < noon(last) then
        rows[#rows + 1] = r
        total, days = total + r.seconds, days + (r.to - r.from) / DAY
      end
    end
    if total > 0 then
      local function dayOf(r) return os.date("%Y-%m-%d", math.floor(r.from)) end
      months = { rows = rows, perDay = total / math.max(1, days), since = dayOf(rows[1]),
        -- Android's top apps are over all of its months, so they have a day of their own.
        top = s.top or {}, topSince = dayOf(s.rows[1]) }
      store.set("months." .. Y, json.encode(months))
    end
  end
else
  local kept = store.get("months." .. Y)
  months = kept and json.decode(kept) or nil
  if months then
    if months.rows[1].minutes then months.perDay = months.perDay * 60 end
    for _, r in ipairs(months.rows) do inSeconds(r) end
    for _, a in ipairs(months.top) do inSeconds(a) end
  end
end

-- The hours, once a week was counted.
local hours
do
  local since = began("hours")
  local rows = db.query("SELECT hour, n FROM hours WHERE year = ?", { Y })
  if since and since <= last and #rows > 0 then
    since = from(since)
    local days = whole((noon(today < last and today or last) - noon(since)) / DAY)
    if days >= 7 then
      hours = { since = since, days = days, n = {}, top = 0 }
      for h = 0, 23 do hours.n[h] = 0 end
      for _, r in ipairs(rows) do hours.n[math.floor(r.hour)] = r.n / days end
      for h = 1, 23 do if hours.n[h] > hours.n[hours.top] then hours.top = h end end
      if hours.n[hours.top] < 30 then hours = nil end
    end
  end
end

-- The days: finished ones only.
local function daysOf(name)
  local rows = db.query("SELECT day, n FROM " .. name .. " WHERE day >= ? AND day <= ? AND day < ? ORDER BY day", { first, last, today })
  local out = { n = #rows, total = 0, since = rows[1] and rows[1].day, week = {} }
  for i = 1, 7 do out.week[i] = { sum = 0, n = 0 } end
  for _, r in ipairs(rows) do
    local w = (os.date("*t", noon(r.day)).wday + 5) % 7 + 1 -- 1 is Monday
    out.week[w].sum, out.week[w].n = out.week[w].sum + r.n, out.week[w].n + 1
    out.total = out.total + r.n
    if not out.most or r.n > out.most.n then out.most = r end
  end
  if out.n >= 14 and out.total > 0 then return out end
end
local screen, unlocks = daysOf("screen"), daysOf("unlocks")

-- The quiet stretch. A phone without a lock screen counts no unlocks, and then this says nothing.
local quiet
do
  local best = json.decode(store.get("quiet." .. Y) or "{}")
  if best.from and best.to - best.from >= 3 * 3600 and unlocks then
    quiet = { from = math.floor(best.from), to = math.floor(best.to), since = from(began("quiet")) }
  end
end

-- The three lists: how many, and since when.
local lists = {}
local function list(name, label, icon)
  local since = began(name)
  if not since or since > last then return end
  local row = db.query("SELECT count(*) AS n FROM seen WHERE list = ? AND day >= ? AND day <= ?", { name, first, last })[1]
  local n = row and math.floor(row.n) or 0
  if n > 0 then lists[#lists + 1] = { name = name, label = label, icon = icon, n = n, since = from(since) } end
end
list("todos", "To-dos done", "task_alt")
list("notes", "Notes written", "edit_note")
list("reminders", "Reminders set", "alarm")

-- The home app is on screen whenever nothing else is: it isn't an app you chose to use.
if months then
  local apps = {}
  for _, a in ipairs(months.top) do
    if not a.pkg:find("launcher", 1, true) and not a.pkg:find("com.mtwabpin.kolahal", 1, true) then apps[#apps + 1] = a end
  end
  months.top = apps
end

local function moment(t) return fmt.day(t) .. ", " .. fmt.clock(t) end
local function hourSpan(h) return HOURS[h] .. " to " .. HOURS[(h + 1) % 24] end

-- The sentence, from the parts there are.
local function sentence()
  local parts, since, latest = {}, nil, first
  local function add(text, d)
    parts[#parts + 1] = text
    if not since or d < since then since = d end
    if d > latest then latest = d end
  end
  if months then
    add("spent about " .. about(months.perDay) .. " a day on my phone", months.since)
    if months.top[1] then add("used " .. months.top[1].app .. " the most", months.topSince) end
  end
  -- The first part names the phone, those after it say "it".
  local function it() return #parts > 0 and "it" or "my phone" end
  if hours then add("was on " .. it() .. " most from " .. hourSpan(hours.top), hours.since) end
  for _, l in ipairs(lists) do
    if l.name == "todos" then add("finished " .. count(l.n, "to-do", "to-dos"), l.since) end
    if l.name == "notes" then add("wrote " .. count(l.n, "note", "notes"), l.since) end
  end
  if quiet then add("once left " .. ((months or hours) and "it" or "my phone") .. " alone for " .. about(quiet.to - quiet.from), quiet.since) end
  if #parts == 0 then return nil end
  local all = parts[1]
  for i = 2, #parts do all = all .. (i == #parts and " and " or ", ") .. parts[i] end
  local text = "In " .. Y .. " I " .. all .. "."
  if since ~= first then
    text = text .. " Counted since " .. said(since) .. (latest > since and " at the earliest." or ".")
  elseif latest > first then
    text = text .. " Some of it was counted for a part of the year only."
  end
  return text
end
local short = sentence()

-- The same facts as rows: what, how much, since when. For the first page, the log and the card.
local facts = {}
local function fact(label, value, since, icon) facts[#facts + 1] = { label = label, value = value, since = said(since), icon = icon } end
if months then
  fact("Screen time a day", "≈" .. about(months.perDay), months.since, "timer")
  if months.top[1] then fact("Most used app", months.top[1].app, months.topSince, "apps") end
end
if hours then fact("Busiest hour", hourSpan(hours.top), hours.since, "schedule") end
if screen then fact("Most screen time, " .. said(screen.most.day), span(screen.most.n), screen.since, "timer") end
if unlocks then fact("Most unlocks, " .. said(unlocks.most.day), grouped(unlocks.most.n), unlocks.since, "lock_open") end
if quiet then fact("Longest quiet stretch", about(quiet.to - quiet.from), quiet.since, "bedtime") end
for _, l in ipairs(lists) do fact(l.label, grouped(l.n), l.since, l.icon) end

-- ---- The page, a step at a time ------------------------------------------------------------------

local steps = {}
local function step(name, label, subtitle, cards) steps[#steps + 1] = { name = name, label = label, subtitle = subtitle, cards = cards } end

local starts = {}
if #facts > 0 then
  local rows = {}
  for i, f in ipairs(facts) do rows[i] = { title = f.label, trailing = f.value, icon = f.icon } end
  starts[1] = { kind = "list", items = rows, footer = "Swipe, or tap the arrow, for more of each" }
end
if not short then
  starts[#starts + 1] = { kind = "text", size = "4x2", text = Y == date.year
    and "The counting has started. The first cards come within an hour or two, the others in two weeks."
    or ("Nothing was counted in " .. Y .. ".") }
end
if Y == current and not months and not usage.today(1) then
  starts[#starts + 1] = { kind = "text", size = "4x2", text = "Screen time needs usage access: run " .. fmt.bold("allow usage")
    .. ", and turn on \"Your app usage\" on this plugin's sheet." }
end
step("start", "Start", tostring(Y), starts)

if months and #months.top > 0 then
  local rows = {}
  for i, a in ipairs(months.top) do
    rows[i] = { title = a.app, app = a.pkg, trailing = "≈" .. span(a.seconds), range = { low = 0, high = math.max(1, a.seconds) } }
  end
  step("apps", "Apps", "The apps you used most", {
    { kind = "list", size = "4x4", title = "Most used", items = rows, footer = "Since " .. said(months.topSince) },
  })
end

if months then
  local points, labels, texts = {}, {}, {}
  for i, r in ipairs(months.rows) do
    points[i], texts[i] = whole(r.perDay), span(r.perDay)
    labels[i] = r.current and Y == date.year and "Now" or os.date("%d %b", math.floor(r.from)):gsub("^0", "")
  end
  local cards = {}
  if #points == 1 then
    cards[1] = { kind = "stat", size = "4x1", value = "≈" .. about(months.perDay), label = "Screen time a day", icon = "timer" }
  else
    cards[1] = { kind = "chart", size = "4x4", style = "bars", value = "≈" .. about(months.perDay), label = "Screen time a day", points = points, labels = labels, texts = texts, min = 0,
      footer = "Each month starts on the day shown",
      summary = "Screen time a day in each of the last " .. #points .. " months" }
  end
  step("months", "Months", "Your screen time by month", cards)
end

if hours then
  local points, labels, texts = {}, {}, {}
  for h = 0, 23 do
    points[h + 1], labels[h + 1], texts[h + 1] = whole(hours.n[h]), HOURS[h], about(hours.n[h])
  end
  step("hours", "Hours", "Your busiest hour", {
    { kind = "chart", size = "4x4", style = "bars", value = hourSpan(hours.top), label = "About " .. about(hours.n[hours.top]) .. " then, each day",
      points = points, labels = labels, texts = texts, min = 0, footer = "Since " .. said(hours.since),
      summary = "Screen time by hour of the day, the most from " .. hourSpan(hours.top) },
  })
end

if screen or unlocks then
  local rows, cards = {}, {}
  if screen then
    rows[1] = { title = "Most screen time", detail = said(screen.most.day), trailing = span(screen.most.n), icon = "timer" }
  end
  if unlocks then
    rows[#rows + 1] = { title = "Most unlocks", detail = said(unlocks.most.day), trailing = grouped(unlocks.most.n), icon = "lock_open" }
    rows[#rows + 1] = { title = "Unlocks a day", trailing = grouped(unlocks.total / unlocks.n), icon = "lock_open" }
    rows[#rows + 1] = { title = "Unlocks in all", trailing = grouped(unlocks.total), icon = "lock_open" }
  end
  cards[1] = { kind = "list", items = rows, footer = "Since " .. said((screen or unlocks).since) }
  local from7 = screen or unlocks
  local points, labels, texts = {}, {}, {}
  for w = 1, 7 do
    local n = from7.week[w].sum / math.max(1, from7.week[w].n)
    points[w], texts[w] = whole(n), screen and about(n) or tostring(whole(n))
    labels[w] = os.date("%a", noon("2026-06-0" .. w)) -- 1 June 2026 was a Monday
  end
  cards[#cards + 1] = { kind = "chart", size = "4x4", style = "bars", title = screen and "Screen time by weekday" or "Unlocks by weekday",
    points = points, labels = labels, texts = texts, min = 0, footer = "Since " .. said(from7.since) }
  step("days", "Days", "Your busiest days", cards)
end

if quiet then
  step("quiet", "Quiet", "Your longest quiet stretch", {
    { kind = "stat", size = "4x1", value = about(quiet.to - quiet.from), label = "or a little more, without the phone", icon = "bedtime", color = "info" },
    { kind = "list", items = { { title = "From", trailing = moment(quiet.from) }, { title = "To", trailing = moment(quiet.to) } },
      footer = "Counted since " .. said(quiet.since) },
  })
end

if #lists > 0 then
  local rows = {}
  for i, l in ipairs(lists) do
    local detail = "Since " .. said(l.since)
    if l.name == "notes" and store.get("notes.kept") and store.get("notes.kept") > first then
      detail = "Not those deleted before " .. said(store.get("notes.kept"))
    end
    rows[i] = { title = l.label, detail = detail, trailing = grouped(l.n), icon = l.icon }
  end
  step("lists", "Lists", "What you wrote down", { { kind = "list", items = rows } })
end

if short then
  step("short", "In short", "The year in a sentence", { { kind = "text", size = "4x4", text = short } })
end

local function showPage(name)
  local i = 1
  for n, s in ipairs(steps) do if s.name == name then i = n end end
  local s = steps[i]
  local function turn(to) return to and { label = to.label, args = to.name .. " " .. Y } or nil end
  local copy = s.name == "short" and allowed("clipboard")
  return page.show{
    title = "Your year",
    subtitle = s.name == "start" and s.subtitle or (Y .. ", " .. s.subtitle:sub(1, 1):lower() .. s.subtitle:sub(2)),
    cards = s.cards,
    previous = turn(steps[i - 1]), next = turn(steps[i + 1]),
    buttons = copy and { { label = "Copy", icon = "content_copy", args = "copy " .. Y } } or nil,
    refresh = { args = s.name .. " " .. Y },
    staleAfter = 3600,
  }
end

-- ---- The card, the line on 31 December, and what was asked for -----------------------------------

-- One fact a day, in turn; in the last week of the year and the first of the next, that the year is ready.
-- The page of an earlier year leaves the card as it is.
if widget and Y == current then
  local tap = { args = "start", page = "plugin", label = "Open your year" }
  local f = facts[date.yday % math.max(1, #facts) + 1]
  local ready = (date.month == 12 and date.day >= 25) or (date.month == 1 and date.day <= 7)
  local card = { kind = "stat", title = "Your year", tap = tap, staleAfter = 3600 }
  if not f then
    card.value, card.label, card.icon = tostring(Y), "Counting since " .. said(began("quiet")), "calendar_month"
  elseif ready then
    card.value, card.label, card.icon = tostring(Y), "Your year is ready", "calendar_month"
  else
    card.value, card.label, card.icon = f.value, f.label, f.icon
    card.footer = "Since " .. f.since
  end
  widget.show(card)
end

if started == "every" then
  if options.line ~= "off" and #facts > 0 and date.month == 12 and date.day == 31 and date.hour >= 16 and store.get("told") ~= tostring(Y) then
    store.set("told", tostring(Y))
    log("Your " .. Y .. " is ready", "gui year opens it", { copy = "gui year" })
  end
  return
end
if started == "widget" then return end

if word == "copy" then
  if not short then return log("Nothing to copy yet") end
  clipboard.set(short)
  return log("Copied")
end

for _, s in ipairs(steps) do
  -- Where no page opens, the log has the same facts.
  if s.name == word and showPage(word) then return end
end
if word == "start" or (started == "page" and word) then
  if showPage("start") then return end
elseif word then
  local known = false
  for _, n in ipairs({ "apps", "months", "hours", "days", "quiet", "lists", "short" }) do known = known or n == word end
  if not known then return log(fmt.color("muted", "Usage: year [<year>]")) end
end
if #facts == 0 then
  return log("Nothing counted yet for " .. Y, Y == date.year and "The counting started: the first numbers come within an hour or two" or nil)
end
local rows = { { "What", "Your " .. Y, "Since" } }
for _, f in ipairs(facts) do rows[#rows + 1] = { f.label, f.value, f.since } end
log("Your " .. Y, fmt.table(rows, { header = true }) .. (short and "\n" .. short or ""))
