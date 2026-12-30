-- week.lua: the last seven days against the seven before: screen time, unlocks, to-dos and notes, and one sentence. Nothing leaves the phone.
-- @command
-- @desc The last seven days against the seven before: screen time, unlocks, to-dos and notes, and one sentence. A widget, a page, and a line on Sunday evening if you want it
-- @usage
-- @title Your week
-- @icon date_range
-- @author Kolahal
-- @version 1.1
-- @widget tiles 4x2
-- @page days
-- @every 2h
-- @at 19:00
-- @uses usage, todos, notes
-- @option sunday off|on A line in the log on Sunday evening
-- @tags week, screen time, unlocks, summary
-- @requires 1.25.0
--
-- Usage:
--   week            the numbers in the log
--   gui week        the page, with a bar for each day
--
-- It compares the seven days up to yesterday with the seven before them, all of them whole days: today
-- isn't in it, as it isn't over. A tap on the widget opens the page.
--
-- Screen time and unlocks are a day's average. Android keeps about ten days of screen time, so this
-- plugin keeps each day's number in its own database, and the first comparison may take a few days to
-- come. Kolahal doesn't say when a to-do was done, so the plugin looks every two hours, and counts from
-- the day after you switch it on: the first number comes a week later. Notes count by the day they were
-- written. A deleted one doesn't count. What isn't known for all seven days is left out.
--
-- With plugin set week sunday on, a line in the log says it on Sunday at 19:00 (on the minute with
-- allow alarms, else within the hour). Its sheet can change the time.
-- It keeps counts and the numbers of to-dos, never their text. Screen time also needs usage access:
-- allow usage. Each access has its own switch, and what is off is left out.

local started = event and event.name
local now = os.time()
local date = os.date("*t", now)

local function noon(back) return os.time({ year = date.year, month = date.month, day = date.day - back, hour = 12 }) end
local function day(back) return os.date("%Y-%m-%d", noon(back)) end
local function whole(n) return math.floor((tonumber(n) or 0) + 0.5) end

-- The screen time of each day, in seconds. Up to 1.0 it was in minutes, in a table of that name: the days of
-- then are brought over once.
if db.query("PRAGMA user_version")[1].user_version == 0 then
  db.transaction(function()
    db.exec("CREATE TABLE IF NOT EXISTS minutes (day TEXT PRIMARY KEY, n INTEGER NOT NULL)")
    db.exec("UPDATE minutes SET n = n * 60")
    db.exec("ALTER TABLE minutes RENAME TO screen")
    db.exec("PRAGMA user_version = 1")
  end)
end
-- The to-dos seen as done, and the day; NULL for those done before the first look.
db.exec("CREATE TABLE IF NOT EXISTS done (id INTEGER PRIMARY KEY, day TEXT)")

-- ---- Keep what Android and Kolahal don't ---------------------------------------------------------

-- The finished days' screen time, once a day.
if #db.query("SELECT day FROM screen WHERE day = ?", { day(1) }) == 0 then
  local list, rows = usage.days(15) or {}, {}
  for i = 1, #list - 1 do rows[i] = { day(#list - i), whole(list[i]) } end
  if #rows > 0 then db.batch("INSERT OR REPLACE INTO screen VALUES (?, ?)", rows) end
  db.exec("DELETE FROM screen WHERE day < ?", { day(40) })
end

if allowed("todos") then
  local first, known, rows, gone = not store.get("todos"), {}, {}, {}
  if first then store.set("todos", day(0)) end
  for _, r in ipairs(db.query("SELECT id FROM done")) do known[math.floor(r.id)] = true end
  -- One found done in the first hours of a day was more likely done the evening before.
  local on = day(date.hour < 4 and 1 or 0)
  local list = todos.list()
  for _, t in ipairs(list) do
    local id = math.floor(t.id)
    if t.done then
      -- The last one done comes first. In a full list, those after a known one are old ones that moved up.
      if known[id] and #list >= 200 then break end
      if not known[id] then rows[#rows + 1] = { id, not first and on or "" } end
    elseif known[id] then
      gone[#gone + 1] = { id } -- open again: it doesn't count
    end
  end
  if #rows > 0 then db.batch("INSERT OR IGNORE INTO done VALUES (?, nullif(?, ''))", rows) end
  if #gone > 0 then db.batch("DELETE FROM done WHERE id = ?", gone) end
end

-- ---- The two weeks: 1 to 7 days back, and 8 to 14 ------------------------------------------------

-- Seven numbers, the oldest first, for the days `back` + 6 to `back` days ago; nil when one is missing.
local function screenOf(back)
  local out = {}
  for i = 1, 7 do
    local row = db.query("SELECT n FROM screen WHERE day = ?", { day(back + 7 - i) })[1]
    if not row then return nil end
    out[i] = whole(row.n)
  end
  return out
end
local counts = device.unlocks(16)
local function unlocksOf(back)
  if #counts < back + 7 then return nil end
  local out = {}
  for i = 1, 7 do out[i] = whole(counts[#counts - back - 7 + i]) end
  return out
end
local function sum(list)
  local n = 0
  for _, v in ipairs(list or {}) do n = n + v end
  return n
end

local function doneOf(back)
  local since = store.get("todos")
  -- The day of the first look is only a part of a day.
  if not allowed("todos") or not since or since >= day(back + 6) then return nil end
  return whole(db.query("SELECT count(*) AS n FROM done WHERE day >= ? AND day <= ?", { day(back + 6), day(back) })[1].n)
end
local written = allowed("notes") and notes.list(50) or nil
local function notesOf(back)
  if not written then return nil end
  local from, to, n = day(back + 6), day(back), 0
  local function dayOf(note) return os.date("%Y-%m-%d", math.floor(note.created)) end
  -- A full list ends at its oldest note: what is before that isn't known.
  if #written >= 50 and dayOf(written[#written]) >= from then return nil end
  for _, note in ipairs(written) do
    local d = dayOf(note)
    if d >= from and d <= to then n = n + 1 end
  end
  return n
end

local screen, screenBefore = screenOf(1), screenOf(8)
local unlocks, unlocksBefore = unlocksOf(1), unlocksOf(8)
-- Without a lock screen there are no unlocks to count.
if sum(unlocks) + sum(unlocksBefore) == 0 then unlocks, unlocksBefore = nil, nil end

-- The numbers: what the log and the tile say, and the week before when it is known.
local facts = {}
local function fact(label, short, icon, value, before, words)
  if not value or (value == 0 and (before or 0) == 0) then return end
  facts[#facts + 1] = { label = label, short = short, icon = icon, value = value, before = before, words = words }
end
local function plain(n) return tostring(whole(n)) end
fact("Screen time a day", "Screen", "timer", screen and sum(screen) / 7, screenBefore and sum(screenBefore) / 7, fmt.duration)
fact("Unlocks a day", "Unlocks", "lock_open", unlocks and sum(unlocks) / 7, unlocksBefore and sum(unlocksBefore) / 7, plain)
fact("To-dos done", "To-dos", "task_alt", doneOf(1), doneOf(8), plain)
fact("Notes written", "Notes", "edit_note", notesOf(1), notesOf(8), plain)

local function trend(f)
  if not f.before then return nil end
  if f.words(f.value) == f.words(f.before) then return "flat" end
  return f.value > f.before and "up" or "down"
end

-- "13 to 19 Dec", "28 Nov to 4 Dec".
local function dates(back)
  local a, b = os.date("*t", noon(back + 6)), os.date("*t", noon(back))
  local from = a.month == b.month and tostring(a.day) or a.day .. " " .. os.date("%b", noon(back + 6))
  return from .. " to " .. b.day .. " " .. os.date("%b", noon(back))
end

-- One sentence, from the numbers there are.
local function sentence()
  local by, parts = {}, {}
  for _, f in ipairs(facts) do by[f.label] = f end
  local s, u, t = by["Screen time a day"], by["Unlocks a day"], by["To-dos done"]
  local compared = false
  if s and s.before then
    compared = true
    -- By whole minutes, as both are shown.
    local diff = (s.value // 60 - s.before // 60) * 60
    if math.abs(diff) < 300 then parts[1] = "used the phone about as much as the week before"
    else parts[1] = "used the phone " .. fmt.duration(math.abs(diff)) .. (diff > 0 and " more" or " less") .. " a day than the week before" end
  elseif s then
    parts[1] = "used the phone " .. fmt.duration(s.value) .. " a day"
  end
  if u and u.before then
    local diff = whole(u.value) - whole(u.before)
    local times = math.abs(diff) == 1 and "once" or math.abs(diff) .. " times"
    if math.abs(diff) <= math.max(1, u.before * 0.05) then
      parts[#parts + 1] = "unlocked it about as often" .. (compared and "" or " as the week before")
    else
      parts[#parts + 1] = "unlocked it " .. times .. (diff > 0 and " more" or " less") .. " a day" .. (compared and "" or " than the week before")
    end
  elseif u then
    parts[#parts + 1] = "unlocked it " .. whole(u.value) .. " times a day"
  end
  if t and t.value > 0 then parts[#parts + 1] = "finished " .. t.value .. (t.value == 1 and " to-do" or " to-dos") end
  if #parts == 0 then return nil end
  if not s and u then parts[1] = parts[1]:gsub("unlocked it", "unlocked the phone", 1) end
  local text = parts[1]
  for i = 2, #parts do text = text .. (i == #parts and " and " or ", ") .. parts[i] end
  return "You " .. text .. "."
end
local said = sentence()

local function tiles(size)
  local items = {}
  for i, f in ipairs(facts) do
    items[i] = { label = f.short, value = f.words(f.value), icon = f.icon, trend = trend(f) }
  end
  return { kind = "tiles", size = size, items = items,
    footer = size and (screen or unlocks) and "Screen and unlocks are for a day" or dates(1) }
end

-- ---- The card, the line on Sunday, the page ------------------------------------------------------

if widget then
  local tap = { args = "days", page = "plugin", label = "Show the days" }
  if #facts == 0 then
    widget.show{ kind = "text", title = "Your week", icon = "date_range", text = "Nothing counted yet", caption = "It needs seven whole days", tap = tap }
  else
    local card = tiles()
    card.title, card.icon, card.tap, card.staleAfter = "Your week", "date_range", tap, 7200
    widget.show(card)
  end
end

if started == "at" then
  if options.sunday == "on" and date.wday == 1 and said then log("Your week, " .. dates(1), said) end
  return
end
if started == "every" or started == "widget" then return end

local word = (args or {})[1]
if word and word ~= "days" then return log(fmt.color("muted", "Usage: week")) end

-- A bar for each day of both weeks, side by side.
local function chart(title, list, before, words)
  if not list then return nil end
  local names, texts, old = {}, {}, {}
  for i = 1, 7 do
    names[i], texts[i] = os.date("%a", noon(8 - i)), words(list[i])
    if before then old[i] = words(before[i]) end
  end
  local card = { kind = "chart", size = "4x4", title = title, style = "bars", min = 0, labels = names,
    value = words(sum(list) / 7), label = "A day",
    summary = title .. ": " .. words(sum(list) / 7) .. " a day" .. (before and ", " .. words(sum(before) / 7) .. " the week before" or "") }
  if before then
    card.series = {
      { label = "Last 7 days", points = list, texts = texts, color = "accent" },
      { label = "7 before", points = before, texts = old, color = "muted" },
    }
  else
    card.points, card.texts = list, texts
  end
  return card
end

local cards = {}
if #facts == 0 then
  cards[1] = { kind = "text", size = "4x2", text = "Nothing counted yet. The numbers come once there are seven whole days of them." }
else
  if said then cards[1] = { kind = "text", size = "4x2", text = said } end
  cards[#cards + 1] = tiles("4x2")
  cards[#cards + 1] = chart("Screen time", screen, screenBefore, fmt.duration)
  cards[#cards + 1] = chart("Unlocks", unlocks, unlocksBefore, plain)
end
if not screen then
  -- Nil without the switch or usage access; a list that is too short needs only time.
  local why = usage.today(1) and "Screen time needs seven whole days. This plugin keeps them from now on."
    or "Screen time needs usage access: run " .. fmt.bold("allow usage") .. ", and turn on \"Your app usage\" on this plugin's sheet."
  cards[#cards + 1] = { kind = "text", size = "4x2", text = why }
end
if word == "days" or started == "page" then
  if page.show{ title = "Your week", subtitle = dates(1) .. ", against " .. dates(8), cards = cards, refresh = { args = "days" }, staleAfter = 7200 } then return end
end

if #facts == 0 then return log("Nothing counted yet", "The numbers come once there are seven whole days of them") end
local rows = { { "", dates(1), dates(8) } }
for _, f in ipairs(facts) do rows[#rows + 1] = { f.label, f.words(f.value), f.before and f.words(f.before) or "" } end
log("Your week", (said and said .. "\n" or "") .. fmt.table(rows, { header = true, align = "lrr" }))
