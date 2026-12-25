-- work-hours.lua: clock in and out of work with a tap: today, the week against your hours, and a file for a timesheet. No network.
-- @command
-- @desc Clock in and out of work with a tap: how long today and this week are, against the hours you work. A page has each day, to correct, and saves a month as a CSV file. work-hours [in|out] [<HH:MM>]
-- @usage [in|out] [<HH:MM>]
-- @title Work hours
-- @icon work
-- @author Kolahal
-- @version 1.0
-- @widget list 2x2
-- @page week
-- @uses files
-- @option week 40 [number 0.00..100.00 hours] What you work in a week; 0 for no goal
-- @option days 5 [number 1..7 days] On how many days of the week
-- @tags work, time, timesheet, clock in, hours, overtime, job
-- @requires 1.18.0
--
-- Usage:
--   work-hours            today and this week
--   work-hours in         work begins; work-hours in 8:45 when you forgot to say so
--   work-hours out        work ends, or a break begins; work-hours out 17:30 the same
--   gui work-hours        the page
--
-- The widget has today's hours, and a button to begin or end. While you work, it says since when, and when the day's
-- hours are done. A break is an end and a new beginning. A tap elsewhere opens the page.
--
-- The page has the week, Monday first, with a bar for each day and each piece of work with its times: a tap corrects
-- them, and the + notes what you forgot. Month has the weeks of a month, and Save file writes it as a CSV file, which a
-- spreadsheet opens: a line for each piece of work with its day, its times and its hours. It goes into the plugin's
-- folder.
--
-- Work left on overnight is asked about: after 14 hours the card says so, and a tap corrects its end. All is kept in the
-- plugin's own database.

local HOUR, MOST = 3600, 24 * 3600
local FORGOT = 14 * HOUR

local started = event and event.name
local values = event and event.values
local tapped = started == "page" or started == "action"
local now = os.time()

local function whole(v) return math.tointeger(tonumber(v)) end
local function number(text, default, low, high)
  local n = tonumber((tostring(text or ""):gsub(",", ".")))
  if not n or n ~= n then n = default end
  return math.max(low, math.min(high, n))
end
local WEEK = math.floor(number(options.week, 40, 0, 100) * HOUR)
local DAY = WEEK // math.floor(number(options.days, 5, 1, 7))

local function dayOf(t) return os.date("%Y-%m-%d", t) end
-- A moment on the day [day], [move] days later. Goes by the calendar, so the hour a clock change adds or removes is right.
local function moment(day, h, m, move)
  local y, mo, d = tostring(day):match("^(%d%d%d%d)%-(%d%d)%-(%d%d)$")
  if not y then return nil end
  return os.time({ year = tonumber(y), month = tonumber(mo), day = tonumber(d) + (move or 0), hour = tonumber(h) or 0, min = tonumber(m) or 0 })
end
local function clockOf(text)
  local h, m = tostring(text or ""):match("^(%d%d?):(%d%d)$")
  h, m = tonumber(h), tonumber(m)
  if h and h < 24 and m < 60 then return h, m end
end
local today = dayOf(now)
-- The Monday of the week that [day] is in.
local function monday(day)
  local w = os.date("*t", moment(day, 12)).wday
  return dayOf(moment(day, 12, 0, -((w + 5) % 7)))
end
local function add(day, n) return dayOf(moment(day, 12, 0, n)) end

-- ---- its database -----------------------------------------------------------------------------------------

-- A piece of work from start to stop; stop is NULL while it lasts. day is the day it began on.
if db.query("PRAGMA user_version")[1].user_version == 0 then
  db.transaction(function()
    db.exec("CREATE TABLE IF NOT EXISTS work (id INTEGER PRIMARY KEY AUTOINCREMENT, day TEXT NOT NULL, start INTEGER NOT NULL, stop INTEGER)")
    db.exec("CREATE INDEX IF NOT EXISTS work_day ON work (day)")
    db.exec("PRAGMA user_version = 1")
  end)
end

local function open() return db.query("SELECT id, day, start FROM work WHERE stop IS NULL ORDER BY start DESC LIMIT 1")[1] end
local function byId(id) return db.query("SELECT id, day, start, stop FROM work WHERE id = ?", { whole(id) or 0 })[1] end
local function between(a, b) return db.query("SELECT id, day, start, stop FROM work WHERE day >= ? AND day <= ? ORDER BY start", { a, b }) end
local function long(w) return math.max(0, (w.stop or now) - w.start) end
local function sum(list)
  local s = 0
  for _, w in ipairs(list) do s = s + long(w) end
  return s
end
-- The piece of work that has time in common with start to stop, but for [id].
local function clash(start, stop, id)
  return db.query("SELECT start, stop FROM work WHERE id <> ? AND start < ? AND ifnull(stop, ?) > ? LIMIT 1", { id or 0, stop, math.max(now, start + 1), start })[1]
end

local function span(w) return fmt.clock(w.start) .. " to " .. (w.stop and fmt.clock(w.stop) or "now") end

-- Begins at [at]. Returns what is wrong, or nil and the words that take it back.
local function begin(at)
  local on = open()
  if on then return "Already at work since " .. fmt.clock(on.start) end
  if at > now then return "That time is still to come" end
  local other = clash(at, now + 1)
  if other then return "You worked " .. span(other) .. " already" end
  local id = db.exec("INSERT INTO work (day, start) VALUES (?, ?)", { dayOf(at), at }).id
  return nil, "rm " .. id
end
local function finish(at)
  local on = open()
  if not on then return "Not at work" end
  if at > now then return "That time is still to come" end
  if at < on.start then return "Work began at " .. fmt.clock(on.start) end
  -- Begun and ended in the same minute: a tap by mistake.
  if at - on.start < 60 then
    db.exec("DELETE FROM work WHERE id = ?", { on.id })
    return nil, nil, true
  end
  db.exec("UPDATE work SET stop = ? WHERE id = ?", { at, on.id })
  return nil, "reopen " .. on.id
end

-- ---- the card ---------------------------------------------------------------------------------------------

local function endForm(w)
  return { title = "When did work end?", button = "Save", fields = {
    { name = "to", kind = "time", label = "End on " .. fmt.day(w.start), value = "17:00" } } }
end

local function weekSum() return sum(between(monday(today), add(monday(today), 6))) end

local function fillWidget()
  if not widget then return end
  local list, on = between(today, today), open()
  -- Work that began yesterday and goes over midnight counts for yesterday; the card says so while it lasts.
  if on and on.day ~= today then list = { on } end
  local done, all = sum(list), weekSum()
  local forgot = on and now - on.start > FORGOT
  local label
  if forgot then label = "Still at work? Since " .. fmt.day(on.start):lower() .. ", " .. fmt.clock(on.start)
  elseif on and DAY > 0 and done < DAY then label = "Since " .. fmt.clock(on.start) .. ", done at " .. fmt.clock(now + DAY - done)
  elseif on then label = "Since " .. fmt.clock(on.start)
  elseif #list > 0 then label = "Today, until " .. fmt.clock(list[#list].stop)
  else label = "Today" end
  local midnight = moment(today, 0, 0, 1) - now
  local rows = { { title = "This week", trailing = fmt.duration(all), color = "accent",
    detail = WEEK > 0 and (all > WEEK and fmt.duration(all - WEEK) .. " over" or fmt.duration(WEEK - all) .. " to go") or nil } }
  for i = #list, math.max(1, #list - 4), -1 do
    rows[#rows + 1] = { title = span(list[i]), trailing = fmt.duration(long(list[i])), color = forgot and list[i].id == on.id and "warn" or nil }
  end
  widget.show{
    title = "Work", icon = "work", lead = { value = fmt.duration(done), label = label }, items = rows,
    tap = { args = "week", page = "plugin", label = "Open the week" },
    button = forgot and { icon = "stop", tap = { args = "end " .. on.id, label = "Say when it ended", form = endForm(on) } }
      or on and { icon = "stop", tap = { args = "out", label = "End work" } } or { icon = "play_arrow", tap = { args = "in", label = "Begin work" } },
    -- While at work the time goes on: each minute a card can.
    staleAfter = on and 60 or math.max(60, math.min(900, midnight + 1)),
  }
end

-- ---- the page ---------------------------------------------------------------------------------------------

local function workForm(w, day)
  local fields = {
    { name = "from", kind = "time", label = "Begin", value = w and os.date("%H:%M", w.start) or "09:00" },
    { name = "to", kind = "time", label = "End", value = w and w.stop and os.date("%H:%M", w.stop) or not w and "17:00" or nil, optional = w and not w.stop or nil },
  }
  if not w then table.insert(fields, 1, { name = "day", kind = "date", label = "Day", value = day }) end
  return { title = w and "Work, " .. fmt.day(w.start):gsub("^%a+day$", string.lower) or "Add work", button = w and "Save" or "Add", fields = fields }
end

local MONTH = { "January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December" }
local function monthOf(day) return MONTH[tonumber(day:sub(6, 7))] end
local function short(day) return (os.date("%d %b", moment(day, 12)):gsub("^0", "")) end

local function views(day, on)
  return { { label = "Week", args = "week " .. day, on = on == "week" }, { label = "Month", args = "month " .. day, on = on == "month" } }
end

local function weekPage(first, undo)
  first = monday(first)
  local last = add(first, 6)
  local list, on = between(first, last), open()
  local this = first == monday(today)
  local all = sum(list)
  local points, names, texts, rows, cards = {}, {}, {}, {}, {}
  for i = 0, 6 do
    local day, s = add(first, i), 0
    for _, w in ipairs(list) do if w.day == day then s = s + long(w) end end
    points[i + 1], names[i + 1], texts[i + 1] = math.floor(s / 360 + 0.5) / 10, os.date("%a", moment(day, 12)), s > 0 and fmt.duration(s) or "None"
  end
  for i = #list, 1, -1 do
    local w = list[i]
    if #rows == 60 then break end
    rows[#rows + 1] = {
      title = span(w), detail = fmt.day(w.start), trailing = fmt.duration(long(w)),
      tap = { args = "set " .. w.id .. " " .. first, label = "Correct it", form = workForm(w) },
      menu = { { label = "Delete", args = "rm " .. w.id .. " " .. first, danger = true } },
    }
  end
  local more
  if WEEK > 0 then more = { all > WEEK and { value = fmt.duration(all - WEEK), label = "over" } or { value = fmt.duration(WEEK - all), label = this and "to go" or "under" } } end
  cards[1] = { kind = "stat", size = "4x1", icon = "work", value = fmt.duration(all), label = WEEK > 0 and "Of " .. fmt.duration(WEEK) or "Worked", more = more,
    progress = WEEK > 0 and math.min(1, all / WEEK) or nil }
  cards[2] = { kind = "chart", size = "4x2", style = "bars", points = points, labels = names, texts = texts, min = 0, highlight = false,
    goal = DAY > 0 and { value = math.floor(DAY / 360 + 0.5) / 10, label = fmt.duration(DAY) } or nil, summary = "Hours worked on each day of the week" }
  cards[3] = { kind = "list", title = "Times", items = rows, empty = this and "No work this week yet" or "No work in this week",
    button = { icon = "add", tap = { args = "add " .. first, label = "Add work", form = workForm(nil, this and today or first) } } }
  -- One button fits between the week before and the week after.
  local buttons = {}
  if undo then buttons[1] = { label = "Undo", icon = "undo", args = undo .. " " .. first }
  elseif this then buttons[1] = on and { label = "End work", icon = "stop", args = "out" } or { label = "Begin work", icon = "play_arrow", args = "in" } end
  return {
    title = "Work hours", subtitle = (this and "This week, " or "") .. short(first) .. " to " .. short(last), cards = cards, buttons = #buttons > 0 and buttons or nil,
    views = views(first <= today and add(first, 6) > today and today or first, "week"),
    previous = { args = "week " .. add(first, -7), label = short(add(first, -7)) }, next = not this and { args = "week " .. add(first, 7), label = short(add(first, 7)) } or nil,
    refresh = { args = "week " .. first }, staleAfter = on and this and 60 or 900,
  }
end

-- The month that [day] is in, week by week. [note]: what came of saving the file.
local function monthPage(day, note)
  local month = day:sub(1, 7)
  local first = month .. "-01"
  local last = add(add(first, 31):sub(1, 7) .. "-01", -1)
  local list = between(first, last)
  local rows, worked, days = {}, 0, {}
  for _, w in ipairs(list) do if not days[w.day] then days[w.day], worked = true, worked + 1 end end
  local from = first
  while from <= last and from <= today do
    local to = math.min(6, math.floor((moment(last, 12) - moment(monday(from), 12)) / 86400 + 0.5))
    to = add(monday(from), to)
    local s = 0
    for _, w in ipairs(list) do if w.day >= from and w.day <= to then s = s + long(w) end end
    table.insert(rows, 1, { title = from == to and short(from) or short(from) .. " to " .. short(to), trailing = s > 0 and fmt.duration(s) or "None",
      tap = { args = "week " .. from, page = "plugin", label = "Open the week" } })
    from = add(to, 1)
  end
  local cards = {
    { kind = "stat", size = "4x1", icon = "work", value = fmt.duration(sum(list)), label = "Worked on " .. worked .. (worked == 1 and " day" or " days"),
      more = worked > 0 and { { value = fmt.duration(sum(list) // worked), label = "a day" } } or nil },
    { kind = "list", title = "Weeks", items = rows, empty = "No work in this month" },
  }
  if note then table.insert(cards, 1, { kind = "text", text = note }) end
  local before, following = add(first, -1), add(last, 1)
  return {
    title = "Work hours", subtitle = monthOf(first) .. " " .. first:sub(1, 4), views = views(month == today:sub(1, 7) and today or first, "month"), cards = cards,
    buttons = #list > 0 and allowed("files") and { { label = "Save file", icon = "download", args = "csv " .. first } } or nil,
    previous = { args = "month " .. before, label = monthOf(before) }, next = following <= today and { args = "month " .. following, label = monthOf(following) } or nil,
    refresh = { args = "month " .. first }, staleAfter = 3600,
  }
end

local function after(title, body, undo, first)
  fillWidget()
  if started == "page" then return page.show(weekPage(first or today, undo)) end
  if event and event.widget then return end
  return log(title, body, undo and { actions = { { label = "Undo", args = undo } } } or nil)
end

-- ---- the file ---------------------------------------------------------------------------------------------

local function csv(day)
  local month = day:sub(1, 7)
  local lines, list = { "Day,Begin,End,Hours" }, between(month .. "-01", month .. "-31")
  for _, w in ipairs(list) do
    if w.stop then lines[#lines + 1] = string.format("%s,%s,%s,%.2f", w.day, os.date("%H:%M", w.start), os.date("%H:%M", w.stop), long(w) / HOUR) end
  end
  if #lines == 1 then return "No work in " .. monthOf(day) .. " to save" end
  if not allowed("files") then return "Saving files is off for this plugin" end
  local name = "work-" .. month .. ".csv"
  files.write(name, table.concat(lines, "\r\n") .. "\r\n")
  return "Saved " .. name .. " in the plugin's folder, " .. (#lines - 1) .. (#lines == 2 and " line" or " lines")
end

-- ---- what to do -------------------------------------------------------------------------------------------

args = args or {}
local word = (args[1] or ""):lower()

if started == "widget" then return fillWidget() end

if word == "" then
  fillWidget()
  local list, on, all = between(today, today), open(), weekSum()
  local lines = {}
  for i, w in ipairs(list) do lines[i] = span(w) end
  lines[#lines + 1] = fmt.duration(all) .. " this week" .. (WEEK > 0 and ", of " .. fmt.duration(WEEK) or "")
  return log(on and "At work since " .. fmt.clock(on.start) .. ", " .. fmt.duration(sum(list)) .. " today" or #list > 0 and fmt.duration(sum(list)) .. " of work today" or "No work today yet",
    table.concat(lines, "\n"), { actions = { on and { label = "End work", args = "out" } or { label = "Begin work", args = "in" } } })
end

if word == "in" or word == "out" then
  local at, said = now, args[2]
  if said and not tapped then
    local h, m = clockOf(said)
    if not h then return log("Not a time: " .. said, "Such as work-hours " .. word .. " 8:45") end
    at = moment(today, h, m)
    -- Said after midnight of the evening before.
    local on = open()
    if word == "out" and at > now and on and on.day ~= today then at = moment(today, h, m, -1) end
  end
  local wrong, undo, none
  if word == "in" then wrong, undo = begin(at) else wrong, undo, none = finish(at) end
  if wrong then return after(wrong) end
  -- On the page, End work is the way back from Begin work.
  if word == "in" and started == "page" then undo = nil end
  return after(none and "Not noted: under a minute" or (word == "in" and "Work began at " or "Work ended at ") .. fmt.clock(at),
    word == "out" and fmt.duration(sum(between(today, today))) .. " today" or nil, undo)
end

if word == "week" or word == "month" then
  local day = moment(args[2]) and args[2] or today
  local p = word == "week" and weekPage(day) or monthPage(day)
  if not page.show(p) then page.log(p) end
  return
end

if tapped then
  if word == "end" and values then
    local w, h, m = byId(args[2]), clockOf(values.to)
    if not w or w.stop then return form.error("It has ended already") end
    if not h then return form.error("Required", "to") end
    local stop = moment(w.day, h, m)
    if stop <= w.start then stop = moment(w.day, h, m, 1) end
    if stop > now then return form.error("That time is still to come", "to") end
    db.exec("UPDATE work SET stop = ? WHERE id = ?", { stop, w.id })
    return after("Work ended at " .. fmt.clock(stop))
  end

  if (word == "add" or word == "set") and values then
    local w = word == "set" and byId(args[2]) or nil
    if word == "set" and not w then return form.error("This was deleted") end
    local day = w and w.day or values.day
    if not moment(day) then return form.error("Required", "day") end
    local h1, m1 = clockOf(values.from)
    local h2, m2 = clockOf(values.to)
    if not h1 then return form.error("Required", "from") end
    local start = moment(day, h1, m1)
    if start > now then return form.error("That time is still to come", w and "from" or "day") end
    local stop
    if h2 then
      stop = moment(day, h2, m2)
      -- 22:00 to 6:00 ends the day after.
      if stop <= start then stop = moment(day, h2, m2, 1) end
      if stop > now + 60 then return form.error("That time is still to come", "to") end
    elseif not w or w.stop then
      return form.error("Required", "to")
    end
    local other = clash(start, stop or now + 1, w and w.id)
    if other then return form.error("You worked " .. span(other) .. " already", "from") end
    if w then db.exec("UPDATE work SET start = ?, stop = ? WHERE id = ?", { start, stop, w.id })
    else db.exec("INSERT INTO work (day, start, stop) VALUES (?, ?, ?)", { day, start, stop }) end
    return after("Saved", nil, nil, word == "add" and day or moment(args[3]) and args[3])
  end

  local first = moment(args[#args]) and args[#args] or nil
  if word == "rm" then
    local w = byId(args[2])
    if w then db.exec("DELETE FROM work WHERE id = ?", { w.id }) end
    return after(w and "Deleted" or "It was deleted already", nil, w and "put " .. w.start .. " " .. (w.stop or "on") or nil, first)
  end
  if word == "put" then
    local start, stop = whole(args[2]), whole(args[3])
    local on = open()
    if start and (stop or not on) and not clash(start, stop or now + 1) then db.exec("INSERT INTO work (day, start, stop) VALUES (?, ?, ?)", { dayOf(start), start, stop }) end
    return after("Brought back", nil, nil, first)
  end
  if word == "reopen" then
    local w = byId(args[2])
    if w and not open() then db.exec("UPDATE work SET stop = NULL WHERE id = ?", { w.id }) end
    return after(w and "Still at work" or "It was deleted", nil, nil, first)
  end
  if word == "csv" then return page.show(monthPage(first or today, csv(first or today))) end
end

return log("Usage: work-hours [in|out] [<HH:MM>]", "gui work-hours opens the page")
