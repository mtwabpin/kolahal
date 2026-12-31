-- pills.lua: your medicines and their times: tick off what you took, with a reminder and what is left. No network.
-- @command
-- @desc Your medicines and their times: tick off today's on the card, with a reminder when one is due and how many doses are left. pills [took <name>|add <HH:MM> … <name>]
-- @usage [took <name>|add <HH:MM> … <name>|list]
-- @title Medicines
-- @icon pill
-- @author Kolahal
-- @version 1.1
-- @widget list 4x2
-- @page list
-- @every 6h
-- @uses schedule
-- @notify
-- @option again 30 [number 0..240 minutes] Remind again after this long when it isn't ticked off; under 5 counts as 5, 0 for never
-- @option names on|off The names in the notification: off says only that a medicine is due
-- @tags medicine, pills, tablets, vitamins, health, reminder
-- @requires 1.18.0
--
-- Usage:
--   pills                                 today's medicines, in the log
--   pills took aspirin                    you took it; the start of its name is enough
--   pills add 8:00 20:00 Metformin        add one, taken at 8:00 and at 20:00 each day
--   gui pills                             the page
--
-- The widget has today's, in the order of their times. A tap ticks one off, and a second tap takes that back. A
-- long-press skips one. The + adds a medicine, and a tap elsewhere opens the page, where All has every one, with
-- Edit, its days (every day, every other day, one day of the week, or when needed) and the doses you took.
--
-- One that you take when needed has no time: its row says how long ago you took it last, and each tap notes that
-- you took it now. With doses left filled in, each one taken counts down, and the last five are pointed out.
--
-- When one is due, a notification says so, with Taken and Later (15 minutes); switch the plugin's notifications on
-- for it, or it is a line in the log. It comes on the minute with allow alarms. Without that Android may hold it
-- back for up to an hour. It is a list to tick off and no medical device: for a medicine that you must not miss, set
-- an alarm as well.
--
-- Nothing is fetched, and nothing leaves the phone but for Kolahal's backups, which have it.

local MAX, NAME_MAX, DOSE_MAX, ROWS, CARD_ROWS = 25, 40, 40, 60, 12
local LOW = 5 -- doses left
local LATER = 15 -- minutes
-- A dose that was due this long before its medicine was added is still in today's list, in seconds.
local GRACE = 3600
-- Until this hour, what was due late yesterday and isn't ticked off is still in the list.
local NIGHT_ENDS, NIGHT_STARTS = 4, "20:00"
local KEEP = 86400
local WEEK = { "sun", "mon", "tue", "wed", "thu", "fri", "sat" }
local WEEKDAY = { sun = "Sunday", mon = "Monday", tue = "Tuesday", wed = "Wednesday", thu = "Thursday", fri = "Friday", sat = "Saturday" }

local started = event and event.name
local values = event and event.values
local tapped = started == "page" or started == "action" or started == "notification-action"
local now = os.time()
local date = os.date("*t", now)
local AGAIN = math.floor(tonumber(options.again) or 30)
if AGAIN ~= 0 then AGAIN = math.max(5, math.min(240, AGAIN)) end

local function oneLine(s) return ((tostring(s or ""):gsub("%s+", " ")):gsub("^ ", ""):gsub(" $", "")) end
local function key(s) return oneLine(s):lower() end
local function cut(s, n)
  if (utf8.len(s) or #s) <= n then return s end
  return s:sub(1, (utf8.len(s) and utf8.offset(s, n) or n) - 1) .. "…"
end
local function whole(v) return math.tointeger(tonumber(v)) end
local function plural(n, one, many) return n .. " " .. (n == 1 and one or many) end

-- A day as "2026-12-24", [back] days before today. Noon keeps clear of the hour a clock change adds or removes.
local function day(back) return os.date("%Y-%m-%d", os.time({ year = date.year, month = date.month, day = date.day - back, hour = 12 })) end
local today, yesterday = day(0), day(1)
-- The moment of a time of day: "2026-12-24", "08:00".
local function moment(d, time)
  return os.time({ year = tonumber(d:sub(1, 4)), month = tonumber(d:sub(6, 7)), day = tonumber(d:sub(9, 10)), hour = tonumber(time:sub(1, 2)), min = tonumber(time:sub(4, 5)) })
end
-- "8:00" and "08:00" as "08:00"; nil for what is no time.
local function timeOf(text)
  local h, m = tostring(text or ""):match("^(%d%d?):(%d%d)$")
  h, m = tonumber(h), tonumber(m)
  return h and h < 24 and m < 60 and string.format("%02d:%02d", h, m) or nil
end

-- ---- its database -----------------------------------------------------------------------------------------

-- times: "08:00 20:00", or empty when needed. days: "" is every day, "2" every other day counted from start, or a day
-- of the week. since: what was due before it doesn't count, as when a medicine for the morning is added at noon.
-- left: doses left, or -1 when that isn't counted. gone: when it was deleted, or 0.
-- took: a dose taken (state 1) or skipped (0), for the day and the time it was due; one taken when needed has no time.
if db.query("PRAGMA user_version")[1].user_version == 0 then
  db.transaction(function()
    db.exec("CREATE TABLE IF NOT EXISTS med (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, dose TEXT NOT NULL DEFAULT '', "
      .. "times TEXT NOT NULL, days TEXT NOT NULL DEFAULT '', start TEXT NOT NULL, since INTEGER NOT NULL, \"left\" INTEGER NOT NULL DEFAULT -1, "
      .. "gone INTEGER NOT NULL DEFAULT 0)")
    db.exec("CREATE TABLE IF NOT EXISTS took (id INTEGER PRIMARY KEY AUTOINCREMENT, med INTEGER NOT NULL, day TEXT NOT NULL, time TEXT NOT NULL, "
      .. "at INTEGER NOT NULL, state INTEGER NOT NULL)")
    db.exec("CREATE INDEX IF NOT EXISTS took_day ON took (day)")
    db.exec("PRAGMA user_version = 1")
  end)
end

local meds
local function load() meds = db.query('SELECT id, name, dose, times, days, start, since, "left" FROM med WHERE gone = 0 ORDER BY id') end
load()
local function byId(id)
  id = whole(id)
  for _, m in ipairs(meds) do if m.id == id then return m end end
end
local function needed(m) return m.times == "" end

-- Whether [m] is taken on the day [d].
local function takenOn(m, d)
  if needed(m) or d < m.start then return false end
  if m.days == "" then return true end
  local noon = moment(d, "12:00")
  if m.days == "2" then return math.floor(os.difftime(noon, moment(m.start, "12:00")) / 86400 + 0.5) % 2 == 0 end
  return WEEK[os.date("*t", noon).wday] == m.days
end

-- What is due on the day [d], by time: { med, day, time, at (its moment), state (1 taken, 0 skipped, nil), when }.
local function dosesOf(d)
  local had, out = {}, {}
  for _, t in ipairs(db.query("SELECT med, time, at, state FROM took WHERE day = ? AND time <> ''", { d })) do had[t.med .. " " .. t.time] = t end
  for _, m in ipairs(meds) do
    if takenOn(m, d) then
      for time in m.times:gmatch("%S+") do
        local t, at = had[m.id .. " " .. time], moment(d, time)
        if t or at >= m.since then out[#out + 1] = { med = m, day = d, time = time, at = at, state = t and t.state, when = t and t.at } end
      end
    end
  end
  table.sort(out, function(a, b)
    if a.time ~= b.time then return a.time < b.time end
    return a.med.id < b.med.id
  end)
  return out
end
-- Today's, after what was due late last night and isn't ticked off.
local function doses()
  local out = {}
  if date.hour < NIGHT_ENDS then
    for _, one in ipairs(dosesOf(yesterday)) do if one.time >= NIGHT_STARTS and one.state ~= 0 and (not one.state or one.when >= moment(today, "00:00")) then out[#out + 1] = one end end
  end
  for _, one in ipairs(dosesOf(today)) do out[#out + 1] = one end
  return out
end

-- Notes a dose as taken (1) or skipped (0), or with nil takes that back. Counts what is left.
local function note(m, d, time, state)
  db.transaction(function()
    local old = db.query("SELECT id, state FROM took WHERE med = ? AND day = ? AND time = ?", { m.id, d, time })[1]
    if old and old.state == state then return end
    if old then db.exec("DELETE FROM took WHERE id = ?", { old.id }) end
    if state then db.exec("INSERT INTO took (med, day, time, at, state) VALUES (?, ?, ?, ?, ?)", { m.id, d, time, now, state }) end
    local fewer = (state == 1 and 1 or 0) - (old and old.state == 1 and 1 or 0)
    if fewer ~= 0 then db.exec('UPDATE med SET "left" = max(0, "left" - ?) WHERE id = ? AND "left" >= 0', { fewer, m.id }) end
  end)
  load()
end
local function takeNow(m)
  db.transaction(function()
    db.exec("INSERT INTO took (med, day, time, at, state) VALUES (?, ?, '', ?, 1)", { m.id, today, now })
    db.exec('UPDATE med SET "left" = max(0, "left" - 1) WHERE id = ? AND "left" >= 0', { m.id })
  end)
  load()
end
-- The last time one was taken when needed, in seconds, or nil.
local function lastOf(m) return db.query("SELECT max(at) AS at FROM took WHERE med = ? AND time = '' AND state = 1", { m.id })[1].at end

-- ---- the reminder -----------------------------------------------------------------------------------------

-- One run is planned at a time: for the next dose, or for the reminder given again. Each run plans anew.
local function plan()
  if not allowed("schedule") then return end
  local nextAt
  for back = 0, -8, -1 do
    for _, one in ipairs(dosesOf(day(back))) do
      if not one.state and one.at > now and (not nextAt or one.at < nextAt) then nextAt = one.at end
    end
    if nextAt then break end
  end
  local again = tonumber(store.get("again"))
  if again and again > now and (not nextAt or again < nextAt) then nextAt = again end
  if not nextAt then return schedule.cancel("due") end
  -- Kolahal keeps 5 minutes between two runs that a plugin plans.
  schedule.at(math.max(nextAt, (tonumber(store.get("told")) or 0) + 301), { id = "due" })
end

local function doseWords(one) return one.med.name .. (one.med.dose ~= "" and ", " .. one.med.dose or "") end

local function remind()
  store.set("told", tostring(now))
  local again = tonumber(store.get("again"))
  local second = again and again <= now + 60
  if second then store.set("again", nil) end
  -- What is due now and not ticked off. One that was due hours ago, with the phone off, is said too, but not twice.
  local list = {}
  for _, one in ipairs(doses()) do
    if not one.state and one.at <= now + 60 then list[#list + 1] = one end
  end
  if #list == 0 then return end
  local names, codes = {}, {}
  for i, one in ipairs(list) do names[i], codes[i] = doseWords(one), one.med.id .. "@" .. one.day .. "@" .. one.time end
  local words = table.concat(codes, " ")
  local show = options.names ~= "off"
  local title = #list == 1 and (show and names[1] or "A medicine is due") or #list .. " medicines are due"
  local first = list[1].at
  local body = (now - first >= 600 and "Since " or "At ") .. fmt.clock(first) .. (#list > 1 and show and ": " .. table.concat(names, "; ") or "")
  -- A button's words are at most 200 characters: for more, the page has them all.
  local actions = #words <= 190 and { { label = #list == 1 and "Taken" or "Took all", args = "taken " .. words }, { label = "Later", args = "later" } } or nil
  if not notify(title, body, actions and { actions = actions }) then
    log(title, body, actions and { actions = { { "Taken", "taken " .. words }, { "Later", "later" } } })
  end
  if not second and AGAIN > 0 then store.set("again", tostring(now + AGAIN * 60)) end
end

-- A restored backup, or this plugin switched off and on, has no planned run. The timer plans it again, and says what
-- came due without one.
if started == "every" and allowed("schedule") and #schedule.list() == 0 then
  local told = tonumber(store.get("told")) or 0
  for _, one in ipairs(doses()) do
    if not one.state and one.at <= now and one.at > told then remind() break end
  end
end
if started == "schedule" then remind() end

-- ---- the card and the page --------------------------------------------------------------------------------

local function medForm(m)
  local t = {}
  for time in (m and m.times or "08:00"):gmatch("%S+") do t[#t + 1] = time end
  return { title = m and "Edit " .. cut(m.name, 30) or "Add a medicine", button = m and "Save" or "Add", fields = {
    { name = "name", kind = "text", label = "Name", max = NAME_MAX, value = m and m.name or nil },
    { name = "dose", kind = "text", label = "Dose", hint = "1 tablet with food", max = DOSE_MAX, optional = true, value = m and m.dose ~= "" and m.dose or nil },
    { name = "time1", kind = "time", label = "At, empty when needed", optional = true, value = t[1] },
    { name = "time2", kind = "time", label = "And at", optional = true, value = t[2] },
    { name = "time3", kind = "time", label = "And at", optional = true, value = t[3] },
    { name = "left", kind = "number", label = "Doses left", min = 0, max = 9999, optional = true, value = m and m.left >= 0 and m.left or nil },
  } }
end

local function doseRow(one, menu)
  local parts = {}
  if one.med.dose ~= "" then parts[1] = one.med.dose end
  if one.state == 1 then parts[#parts + 1] = "taken " .. fmt.clock(one.when)
  elseif one.state == 0 then parts[#parts + 1] = "skipped"
  elseif one.day ~= today then parts[#parts + 1] = "yesterday" end
  local words = one.med.id .. "@" .. one.day .. "@" .. one.time
  local r = {
    title = one.med.name, detail = #parts > 0 and (table.concat(parts, ", "):gsub("^%l", string.upper)) or nil, trailing = fmt.clock(one.at),
    done = one.state == 1, color = not one.state and one.at < now - 1800 and "warn" or nil,
    tap = { args = (one.state and "open " or "taken ") .. words, label = one.state and "Take it back" or "Taken" },
  }
  if menu and not one.state then r.menu = { { label = "Skip it", args = "skip " .. words } } end
  return r
end
local function neededRow(m)
  local last = lastOf(m)
  return {
    title = m.name, icon = "pill", detail = (m.dose ~= "" and m.dose .. ", when" or "When") .. " needed", trailing = last and fmt.ago(last) .. (now - last >= 60 and now - last < 7 * 86400 and " ago" or "") or nil,
    tap = { args = "take " .. m.id, label = "Took it now" },
    menu = last and { { label = "Take the last one back", args = "untake " .. m.id } } or nil,
  }
end

-- "Aspirin: 3 doses left", for the medicine with the fewest, when they are few.
local function lowWords()
  local low
  for _, m in ipairs(meds) do if m.left >= 0 and m.left <= LOW and (not low or m.left < low.left) then low = m end end
  return low and cut(low.name, 30) .. ": " .. (low.left == 0 and "none left" or plural(low.left, "dose", "doses") .. " left") or nil
end

local function fillWidget()
  if not widget then return end
  local list, open = doses(), 0
  for _, one in ipairs(list) do if not one.state then open = open + 1 end end
  -- When there is no room for all, those ticked off first leave it.
  local extra, rows = #list - CARD_ROWS, {}
  for _, one in ipairs(list) do
    if one.state and extra > 0 then extra = extra - 1 elseif #rows < CARD_ROWS then rows[#rows + 1] = doseRow(one, true) end
  end
  for _, m in ipairs(meds) do if needed(m) and #rows < CARD_ROWS then rows[#rows + 1] = neededRow(m) end end
  -- Old when the next one is due, so that its color is right, and at midnight at the latest.
  local stale = moment(day(-1), "00:00") - now
  for _, one in ipairs(list) do if one.at + 1800 > now then stale = math.min(stale, one.at + 1800 - now) end end
  widget.show{
    title = #list > 0 and (open == 0 and "All taken today" or open .. " to take") or "Medicines", icon = "pill", items = rows,
    empty = #meds == 0 and "No medicines yet. Tap + to add one" or "Nothing to take today", footer = lowWords(),
    tap = { args = "list", page = "plugin", label = "Open the list" },
    button = { icon = "add", tap = { args = "add", label = "Add a medicine", form = medForm() } },
    staleAfter = math.max(60, math.min(900, stale + 1)),
  }
end

local function views(on) return { { label = "Today", args = "list", on = on == "list" }, { label = "All", args = "all", on = on == "all" } } end
local function hint()
  if allowed("schedule") or #meds == 0 then return nil end
  return { kind = "text", text = "Nothing reminds you: allow this plugin to choose when it runs, on its sheet." }
end

local function todayPage(undo)
  local list, rows, more, open = doses(), {}, {}, 0
  for i, one in ipairs(list) do
    if i <= ROWS then rows[i] = doseRow(one, true) end
    if not one.state then open = open + 1 end
  end
  for _, m in ipairs(meds) do if needed(m) then more[#more + 1] = neededRow(m) end end
  local cards = {}
  if #list > 0 or #more == 0 then
    cards[1] = { kind = "list", title = #more > 0 and "Today" or nil, items = rows, footer = lowWords(),
      empty = #meds == 0 and "No medicines yet. Tap Add to add one" or "Nothing to take today" }
  end
  if #more > 0 then cards[#cards + 1] = { kind = "list", title = "When needed", items = more } end
  cards[#cards + 1] = hint()
  local buttons = { { label = "Add", icon = "add", args = "add", form = medForm() } }
  if undo then buttons[2] = { label = "Undo", icon = "undo", args = undo } end
  return {
    title = "Medicines", subtitle = #list > 0 and (open == 0 and "All taken today" or open .. " of " .. #list .. " to take today") or nil,
    views = views("list"), cards = cards, buttons = buttons, refresh = { args = "list" }, staleAfter = 900,
  }
end

local DAYS = { { value = "every", label = "Every day" }, { value = "2", label = "Every other day" } }
for i = 2, 8 do DAYS[#DAYS + 1] = { value = WEEK[(i - 1) % 7 + 1], label = WEEKDAY[WEEK[(i - 1) % 7 + 1]] } end

-- "Every day at 08:00 and 20:00".
local function timesOf(m)
  if needed(m) then return "When needed" end
  local t = {}
  for time in m.times:gmatch("%S+") do t[#t + 1] = fmt.clock(moment(today, time)) end
  local at = #t > 1 and table.concat(t, ", ", 1, #t - 1) .. " and " .. t[#t] or t[1]
  return (m.days == "" and "Every day" or m.days == "2" and "Every other day" or WEEKDAY[m.days]) .. " at " .. at
end
local function daysAction(m, from)
  return { label = "Days", args = "days " .. m.id .. " " .. from, form = { title = cut(m.name, 34), fields = {
    { name = "days", kind = "choice", label = "Taken on", choices = DAYS, value = m.days == "" and "every" or m.days } } } }
end

local function allPage(undo)
  local rows = {}
  for i, m in ipairs(meds) do
    local menu = { { label = "Edit", args = "edit " .. m.id .. " all", form = medForm(m) } }
    if not needed(m) then menu[2] = daysAction(m, "all") end
    menu[#menu + 1] = { label = "Delete", args = "rm " .. m.id, danger = true }
    rows[i] = {
      title = m.name, detail = cut((m.dose ~= "" and m.dose .. ". " or "") .. timesOf(m), 120),
      trailing = m.left >= 0 and (m.left <= LOW and fmt.color("warn", m.left .. " left") or m.left .. " left") or nil,
      tap = { args = "one " .. m.id, page = "plugin", label = "Open" }, menu = menu,
    }
  end
  local buttons = { { label = "Add", icon = "add", args = "add all", form = medForm() } }
  if undo then buttons[2] = { label = "Undo", icon = "undo", args = undo } end
  return {
    title = "Medicines", subtitle = #meds > 0 and plural(#meds, "medicine", "medicines") or nil, views = views("all"),
    cards = { { kind = "list", items = rows, empty = "No medicines yet. Tap Add to add one" }, hint() },
    buttons = buttons, refresh = { args = "all" }, staleAfter = 86400,
  }
end

local function onePage(m)
  local cards = {}
  if needed(m) then
    local last = lastOf(m)
    cards[1] = { kind = "stat", size = "4x1", icon = "pill", value = last and fmt.ago(last) or "Not yet", label = last and "Since the last one" or "Taken",
      more = m.left >= 0 and { { value = tostring(m.left), label = "left" } } or nil }
  else
    -- The last 14 days, today's still open ones left out.
    local due, had = 0, 0
    for back = 0, 13 do
      for _, one in ipairs(dosesOf(day(back))) do
        if one.med.id == m.id and (one.state or one.at < now) then
          due = due + 1
          if one.state == 1 then had = had + 1 end
        end
      end
    end
    cards[1] = { kind = "stat", size = "4x1", icon = "pill", value = had .. " of " .. due, label = "Taken in the last 14 days",
      more = m.left >= 0 and { { value = tostring(m.left), label = "left" } } or nil }
  end
  local rows = {}
  for i, t in ipairs(db.query("SELECT day, time, at, state FROM took WHERE med = ? ORDER BY day DESC, time DESC, at DESC LIMIT " .. ROWS, { m.id })) do
    rows[i] = { title = fmt.day(moment(t.day, "12:00")), trailing = t.state == 1 and fmt.clock(t.at) or "Skipped",
      detail = t.time ~= "" and "Due at " .. fmt.clock(moment(t.day, t.time)) or nil }
  end
  cards[2] = { kind = "list", title = "Taken", items = rows, empty = "Nothing noted yet" }
  local buttons = { { label = "Edit", icon = "edit", args = "edit " .. m.id .. " one", form = medForm(m) } }
  if not needed(m) then
    local a = daysAction(m, "one")
    a.icon = "calendar_month"
    buttons[2] = a
  end
  return { title = m.name, subtitle = cut((m.dose ~= "" and m.dose .. ". " or "") .. timesOf(m), 80), cards = cards, buttons = buttons,
    refresh = { args = "one " .. m.id }, staleAfter = 86400 }
end

-- After a change: the next reminder, the card, and the page it came from; else a line, with Undo.
local function after(undo, title, body, from)
  plan()
  fillWidget()
  if started == "page" then
    local m = from == "one" and byId(args[2])
    if page.show(m and onePage(m) or from == "all" and allPage(undo) or todayPage(undo)) then return end
  end
  if event and event.widget or started == "notification-action" then return end
  return log(title, body, undo and { actions = { { label = "Undo", args = undo } } } or nil)
end

-- ---- what to do -------------------------------------------------------------------------------------------

local word = ((args or {})[1] or ""):lower()
local GONE = "This medicine was deleted"

if started == "schedule" or started == "widget" or started == "every" then
  plan()
  return fillWidget()
end

if word == "" or word == "list" and not args[2] then
  plan()
  fillWidget()
  if word == "list" and page.show(todayPage()) then return end
  if #meds == 0 then return log("No medicines yet", "To add one: pills add 8:00 Vitamin D", { copy = "pills add 8:00 Vitamin D" }) end
  local rows, open = {}, 0
  for _, one in ipairs(doses()) do
    if not one.state then open = open + 1 end
    rows[#rows + 1] = { fmt.clock(one.at), one.med.name, one.state == 1 and fmt.color("good", "Taken") or one.state == 0 and "Skipped" or one.at < now - 1800 and fmt.color("warn", "Due") or "" }
  end
  if #rows > 50 then rows = table.move(rows, 1, 50, 1, {}) end
  return log(#rows == 0 and "Nothing to take today" or open == 0 and "All taken today" or open .. " of " .. #rows .. " to take today", #rows > 0 and fmt.table(rows) or nil)
end

if tapped then
  if word == "taken" or word == "skip" or word == "open" then
    local n, name, codes = 0, nil, {}
    for i = 2, #args do
      local id, d, time = args[i]:match("^(%d+)@([%d%-]+)@([%d:]+)$")
      local m = byId(id)
      if m then
        note(m, d, time, word == "taken" and 1 or word == "skip" and 0 or nil)
        n, name, codes[#codes + 1] = n + 1, m.name, args[i]
      end
    end
    store.set("again", nil)
    return after(word ~= "open" and n > 0 and "open " .. table.concat(codes, " ") or nil,
      n == 0 and GONE or (word == "taken" and "Took " or word == "skip" and "Skipped " or "Not taken: ") .. (n == 1 and name or n .. " medicines"))
  end
  if word == "later" then
    store.set("again", tostring(now + LATER * 60))
    return after(nil, "Reminding you again at " .. fmt.clock(now + LATER * 60))
  end
  local m = byId(args[2])
  if word == "take" then
    if m then takeNow(m) end
    return after(m and "untake " .. m.id or nil, m and "Took " .. m.name or GONE)
  end
  if word == "untake" then
    local last = m and db.query("SELECT id FROM took WHERE med = ? AND time = '' ORDER BY id DESC LIMIT 1", { m.id })[1]
    if last then
      db.transaction(function()
        db.exec("DELETE FROM took WHERE id = ?", { last.id })
        db.exec('UPDATE med SET "left" = "left" + 1 WHERE id = ? AND "left" >= 0', { m.id })
      end)
      load()
    end
    return after(nil, last and "Took it back" or "Nothing to undo")
  end
  if word == "all" then return page.show(allPage()) end
  if word == "one" then return m and page.show(onePage(m)) or after(nil, GONE, nil, "all") end
  if word == "days" and values then
    if not m then return form.error(GONE) end
    local d = values.days == "every" and "" or values.days
    -- Every other day counts from today on.
    db.exec("UPDATE med SET days = ?, start = ? WHERE id = ?", { d, d == "2" and m.days ~= "2" and today or m.start, m.id })
    load()
    return after(nil, "Changed " .. m.name, timesOf(byId(m.id)), args[3])
  end
  if word == "rm" then
    db.transaction(function()
      db.exec("DELETE FROM med WHERE gone > 0 AND gone < ?", { now - KEEP })
      db.exec("DELETE FROM took WHERE med NOT IN (SELECT id FROM med)")
      if m then db.exec("UPDATE med SET gone = ? WHERE id = ?", { now, m.id }) end
    end)
    load()
    return after(m and "bring " .. m.id or nil, m and "Deleted " .. m.name or GONE, nil, "all")
  end
  if word == "bring" then
    local old = db.query("SELECT id, name FROM med WHERE id = ? AND gone > 0", { whole(args[2]) })[1]
    if old then db.exec("UPDATE med SET gone = 0 WHERE id = ?", { old.id }) end
    load()
    return after(nil, old and "Brought back " .. old.name or "Nothing to bring back", nil, "all")
  end
end

local function taken(name, but)
  for _, m in ipairs(meds) do if m ~= but and key(m.name) == key(name) then return true end end
end
-- The times given, in order and each once, as "08:00 20:00".
local function join(list)
  local seen, out = {}, {}
  for _, t in ipairs(list) do if not seen[t] then seen[t] = true out[#out + 1] = t end end
  table.sort(out)
  return table.concat(out, " ")
end

if (word == "add" or word == "edit") and values then
  local m = word == "edit" and byId(args[2]) or nil
  if word == "edit" and not m then return form.error(GONE) end
  local name = cut(oneLine(values.name), NAME_MAX)
  if name == "" then return form.error("Required", "name") end
  if taken(name, m) then return form.error("Already in the list", "name") end
  local list = {}
  for i = 1, 3 do list[#list + 1] = timeOf(values["time" .. i]) end
  local times, dose, left = join(list), oneLine(values.dose), whole(values.left) or -1
  if m then
    db.exec('UPDATE med SET name = ?, dose = ?, times = ?, since = ?, "left" = ? WHERE id = ?', { name, dose, times, times ~= m.times and now - GRACE or m.since, left, m.id })
    load()
    return after(nil, "Changed " .. name, nil, args[3])
  end
  if #meds >= MAX then return form.error("There are " .. MAX .. " medicines already") end
  db.exec('INSERT INTO med (name, dose, times, start, since, "left") VALUES (?, ?, ?, ?, ?, ?)', { name, dose, times, today, now - GRACE, left })
  load()
  return after(nil, "Added " .. name, nil, args[2])
end

if word == "add" then
  local list, at = {}, 2
  while args[at] and timeOf(args[at]) do list[#list + 1], at = timeOf(args[at]), at + 1 end
  local name = cut(oneLine(table.concat(args, " ", at)), NAME_MAX)
  if name == "" or name:match("^%d%d?:%d") then return log("Usage: pills add <HH:MM> … <name>", "Such as pills add 8:00 20:00 Metformin, or pills add Aspirin for one you take when needed") end
  if #list > 3 then return log("At most 3 times a day") end
  if taken(name) then return log(name .. " is in the list already") end
  if #meds >= MAX then return log("There are " .. MAX .. " medicines already") end
  local id = db.exec("INSERT INTO med (name, times, start, since) VALUES (?, ?, ?, ?)", { name, join(list), today, now - GRACE }).id
  load()
  return after("rm " .. id, "Added " .. name, timesOf(byId(id)))
end

if word == "took" then
  local name = table.concat(args, " ", 2)
  if name == "" then return log("Usage: pills took <name>") end
  local found
  for _, m in ipairs(meds) do
    if key(m.name) == key(name) then found = { m } break end
    if key(m.name):find(key(name), 1, true) == 1 then found = found or {} found[#found + 1] = m end
  end
  if not found then return log("No medicine called " .. name, "'pills' lists them", { copy = "pills" }) end
  if #found > 1 then
    local list = {}
    for i, m in ipairs(found) do list[i] = m.name end
    return log("Which one?", table.concat(list, "\n"))
  end
  local m = found[1]
  if needed(m) then
    takeNow(m)
    return after("untake " .. m.id, "Took " .. m.name)
  end
  -- The first one of today that isn't ticked off.
  for _, one in ipairs(doses()) do
    if one.med.id == m.id and not one.state then
      note(m, one.day, one.time, 1)
      store.set("again", nil)
      return after("open " .. m.id .. "@" .. one.day .. "@" .. one.time, "Took " .. m.name, "The one of " .. fmt.clock(one.at))
    end
  end
  return log("Nothing more of " .. m.name .. " to take today")
end

return log("Usage: pills [<word> …]", "took <name>\nadd <HH:MM> … <name>, such as pills add 8:00 20:00 Metformin")
