-- habit.lua — one thing you do every day: your streak, over a dot for each day, a row for each week, and a page of a month. No network.
-- @command
-- @desc A daily habit's streak, over a dot for each day, a row for each week: a widget. gui habit opens a page of the month
-- @usage [done|undo|month [YYYY-MM]|set <YYYY-MM-DD> <done|clear>]
-- @title Habit streak
-- @icon fire
-- @author Kolahal
-- @version 2.5
-- @widget chart 2x2
-- @page month
-- @at 00:01
-- @option name Exercise What you count
-- @tags habit, streak, chart
-- @requires 0.5.38
--
-- Usage:
--   habit                       the streak and the last 7 days
--   habit done                  mark today done
--   habit undo                  take today's mark away
--   habit month                 this month in the log; gui habit opens its page
--   habit month 2026-11         another month
--   habit set 2026-12-08 done   mark a day up to today done, as the page's Set a day does; clear
--                               takes the mark away
--
-- Its widget, once you placed it on the widgets page, shows the streak large: the days in a row
-- that you did it. Under it is a dot for each day, a row for each week (five weeks at 4x2), so the
-- day you tend to skip shows. A tap on the widget marks today done. Once today is done, a tap
-- takes the mark away again, so a tap by mistake is easy to undo. habit undo does the same. A
-- long-press shows a menu: Done (or Undo) and Month, which opens the month's page at once.
-- It runs a minute after midnight, so the widget starts the new day with an open dot.
--
-- The page shows a month: a dot a day from the habit's first day, filled for a day done, with the
-- day of the month under it, and the current and the longest streak; on this month a tap on the
-- streak marks today done, or takes the mark away. A swipe or the arrows at the bottom go to the month before
-- and after, and Set a day marks any day up to today done or not. The page opens with gui habit. A
-- typed command writes to the log, as habit does where no page opens: habit month writes the month
-- there as a grid.
--
-- Every day done is kept in its own store, a digit a day from the first one (about 365 bytes a
-- year). It needs no access. A second widget, with a name option of its own, counts another habit:
-- each widget keeps its own days, and its menu opens its own page. A typed command is the first
-- widget's habit.

-- What started this run: its daily time ("at"), the widgets page ("widget"), a tap or a menu
-- ("action"), a page's button ("page"), or you (nil).
local started = event and event.name
-- Its daily time only starts the widget's new day. With no widget placed, there is nothing to do.
if started == "at" and not (widget and allowed("widget")) then return end

local word = (args or {})[1]
if word ~= nil and word ~= "done" and word ~= "undo" and word ~= "month" and word ~= "set" then
  return log(fmt.color("muted", "Usage: habit [done|undo|month|set]"), "habit month [YYYY-MM]\nhabit set <YYYY-MM-DD> <done|clear>")
end

-- The words after the first: a month ("2026-11"), a day ("2026-12-08"), and done or clear, in any
-- order.
local askedMonth, askedDay, askedState
for i = 2, #(args or {}) do
  local w = tostring(args[i])
  if w:match("^%d%d%d%d%-%d%d?$") then askedMonth = w
  elseif w:match("^%d%d%d%d%-%d%d%-%d%d$") then askedDay = w
  elseif w == "done" or w == "clear" then askedState = w
  end
end

-- The days its widget can show: five weeks, at 4x2.
local DAYS = 35

-- The day that was `back` days before today, as "2026-11-14". Noon keeps clear of the hour that a
-- clock change adds or removes.
local now = os.date("*t")
local function noon(back)
  return os.time({ year = now.year, month = now.month, day = now.day - back, hour = 12 })
end
local function day(back) return os.date("%Y-%m-%d", noon(back)) end
-- The day `n` days after `date` ("2026-11-14").
local function after(date, n)
  local y, m, d = date:match("^(%d+)-(%d+)-(%d+)$")
  return os.date("%Y-%m-%d", os.time({ year = tonumber(y), month = tonumber(m), day = tonumber(d) + n, hour = 12 }))
end
-- "2026-12-08" as "8 Dec".
local function dayMonth(date)
  local y, m, d = date:match("^(%d+)-(%d+)-(%d+)$")
  return tonumber(d) .. " " .. os.date("%b", os.time({ year = tonumber(y), month = tonumber(m), day = tonumber(d), hour = 12 }))
end

-- Which card's habit: the card that was tapped, or whose menu opened the page (event.instance is
-- "2", "3"… for a second or later widget), or the first. Its options are that card's too.
local card = (event and event.instance) or "1"
local slot = card == "1" and "" or card

-- Its name, from the card's option.
local name = (options.name or ""):gsub("^%s+", ""):gsub("%s+$", "")
if name == "" then name = "Habit" end

-- The days you did it, kept as one digit a day from the first one done to the last:
-- "2026-11-12:1101", where 1 is a day done and 0 one not.
local done = {}
local start, digits = (store.get("history" .. slot) or ""):match("^(%d+%-%d+%-%d+):(%d*)$")
if start then
  local d = start
  for i = 1, #digits do
    if digits:sub(i, i) == "1" then done[d] = true end
    d = after(d, 1)
  end
end
-- Up to 1.6 it kept the streak's and the widget's days as "2026-11-12 2026-11-13". They are read
-- once and kept as above.
local old = store.get("days" .. slot)
for d in (old or ""):gmatch("%d+%-%d+%-%d+") do done[d] = true end

-- Keeps every day done, from the first to the last.
local function save()
  local first, last
  for d in pairs(done) do
    if not first or d < first then first = d end
    if not last or d > last then last = d end
  end
  local out, d = {}, first
  while d and d <= last do
    out[#out + 1] = done[d] and "1" or "0"
    d = after(d, 1)
  end
  store.set("history" .. slot, first and (first .. ":" .. table.concat(out)) or nil)
  store.set("days" .. slot, nil)
end
if old then save() end

-- The first day it counts. A day before it is no part of the habit, so the widget has no dot for
-- it rather than a missed one. A copy from before this kept no first day: its oldest kept day, or
-- today.
local since = store.get("since" .. slot)
if not since then
  for d in pairs(done) do if not since or d < since then since = d end end
  since = since or day(0)
  store.set("since" .. slot, since)
end
-- A first day after today (the clock was ahead, or a flight crossed the date line) would hide every
-- day: today is the first then.
if since > day(0) then
  since = day(0)
  store.set("since" .. slot, since)
end

if word == "done" and not done[day(0)] then
  done[day(0)] = true
  save()
elseif word == "undo" and done[day(0)] then
  done[day(0)] = nil
  save()
end

-- The streak: the days in a row, up to today. While today is still open, it counts up to yesterday.
local function streak()
  local back, n = done[day(0)] and 0 or 1, 0
  while done[day(back)] do back, n = back + 1, n + 1 end
  return n
end

-- The most days in a row, of all that are kept.
local function longest()
  local first, last
  for d in pairs(done) do
    if not first or d < first then first = d end
    if not last or d > last then last = d end
  end
  local best, run, d = 0, 0, first
  while d and d <= last do
    run = done[d] and run + 1 or 0
    if run > best then best = run end
    d = after(d, 1)
  end
  return best
end

local function plural(n, one) return n .. " " .. one .. (n == 1 and "" or "s") end

-- A month: its year and month, its first day's time, its length, and the days of it that count
-- (from the habit's first day up to today) with how many were done.
local function monthOf(y, m)
  local mo = { y = y, m = m, first = os.time({ year = y, month = m, day = 1, hour = 12 }) }
  mo.length = tonumber(os.date("%d", os.time({ year = y, month = m + 1, day = 0, hour = 12 })))
  mo.from, mo.to, mo.done, mo.counted = nil, nil, 0, 0
  for dd = 1, mo.length do
    local date = string.format("%04d-%02d-%02d", y, m, dd)
    if date >= since and date <= day(0) then
      mo.from = mo.from or date
      mo.to = date
      mo.counted = mo.counted + 1
      if done[date] then mo.done = mo.done + 1 end
    end
  end
  return mo
end
-- The month `n` months after mo's, as "2026-11", and its name.
local function shift(mo, n)
  local t = os.time({ year = mo.y, month = mo.m + n, day = 1, hour = 12 })
  return os.date("%Y-%m", t), os.date("%B", t)
end

-- The seconds to the next midnight, when today's dot and the streak move on: at least a minute.
local function untilMidnight()
  return math.max(60, os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 }) - os.time())
end

-- The month's page: a dot a day from the habit's first day up to today or the month's end, filled
-- for a day done; the streaks, whose tap on this month marks today done or takes the mark away. A
-- habit with no day done yet is one line that names the button that marks one. The month before
-- (from the habit's first month on) and after (up to this month) are the page's previous and next,
-- and Set a day (a form of a day and done or not) its button. Returns false where no page can open.
local function showPage(mo)
  local points = {}
  local d = mo.from
  while d and d <= mo.to do
    points[#points + 1] = done[d] and 1 or 0
    d = after(d, 1)
  end
  local month = string.format("%04d-%02d", mo.y, mo.m)
  local prevMonth, prevName = shift(mo, -1)
  local nextMonth, nextName = shift(mo, 1)
  local monthName = os.date("%B", mo.first)
  local cards = {}
  if #points > 0 then
    cards[#cards + 1] = {
      kind = "chart", size = "4x4", style = "dots",
      points = points, min = 0, max = 1, last = mo.to,
      summary = "Done on " .. mo.done .. " of " .. plural(mo.counted, "day") .. " of " .. monthName .. ".",
    }
  else
    cards[#cards + 1] = { kind = "list", items = {}, empty = "No days of " .. monthName .. " count: " .. name .. " starts on " .. dayMonth(since) }
  end
  -- The streaks. Only this month's page marks today, so only there the label says how.
  local today = done[day(0)]
  local this = month == os.date("%Y-%m")
  cards[#cards + 1] = {
    kind = "stat", size = "4x1", value = plural(streak(), "day"),
    label = not this and "Current streak" or today and "Current streak, done today" or "Current streak, tap when done today",
    color = today and "good" or nil,
    more = { { value = plural(longest(), "day"), label = "longest" } },
    tap = this and (today and { args = "undo " .. month, label = "Undo" } or { args = "done " .. month, label = "Done today" }) or nil,
  }
  local figure = ", " .. mo.done .. " of " .. plural(mo.counted, "day") .. " done"
  -- No day done yet at all: one line that names the button that marks one, and no zeros.
  if next(done) == nil then
    cards = { { kind = "list", items = {}, empty = "No days done yet. Tap Set a day to mark one" } }
    figure = ""
  end
  return page.show{
    title = name,
    subtitle = os.date("%B %Y", mo.first) .. figure,
    cards = cards,
    previous = prevMonth >= since:sub(1, 7) and { label = prevName, args = "month " .. prevMonth } or nil,
    ["next"] = nextMonth <= os.date("%Y-%m") and { label = nextName, args = "month " .. nextMonth } or nil,
    refresh = { args = "month " .. month },
    staleAfter = untilMidnight(),
    buttons = { {
      label = "Set a day", icon = "edit_calendar", args = "set",
      form = {
        title = "Set a day",
        fields = {
          { name = "day", kind = "date", label = "Date", value = "today", max = "today" },
          { name = "state", kind = "choice", label = "Done", value = "done",
            choices = { { value = "done", label = "Done" }, { value = "clear", label = "Not done" } } },
        },
      },
    } },
  }
end

-- The month in the log, where no page opens: a grid with a ✓ for a day done, a dot for a day not,
-- and nothing for a day before the habit's first or still to come. Brackets take the spaces around
-- today. The terminal font (mono) keeps the columns in line. Buttons go to the month before and
-- after; a further card's month has none, as a button under a line runs for the first card.
local function logMonth(mo)
  local today = day(0)
  local cells = {}
  -- The empty cells before the 1st: Monday is the first column.
  for _ = 1, (tonumber(os.date("%w", mo.first)) + 6) % 7 do cells[#cells + 1] = { text = " " } end
  for dd = 1, mo.length do
    local date = string.format("%04d-%02d-%02d", mo.y, mo.m, dd)
    local counts = date >= since and date <= today
    local text = (not counts and " ") or (done[date] and fmt.color("good", "✓")) or fmt.color("muted", "·")
    cells[#cells + 1] = { text = text, today = date == today, past = date <= today }
  end
  local grid = { " M T W T F S S" }
  for i = 1, #cells, 7 do
    local row, wasToday, shown = {}, false, false
    for j = i, math.min(i + 6, #cells) do
      local c = cells[j]
      row[#row + 1] = (c.today and "[") or (wasToday and "]") or " "
      row[#row + 1] = c.text
      wasToday, shown = c.today, shown or c.past
    end
    if wasToday then row[#row + 1] = "]" end
    if shown then grid[#grid + 1] = (table.concat(row):gsub(" +$", "")) end
  end
  local prevMonth, prevName = shift(mo, -1)
  local nextMonth, nextName = shift(mo, 1)
  local actions = {}
  if card == "1" then
    if prevMonth >= since:sub(1, 7) then actions[#actions + 1] = { label = "‹ " .. prevName, args = "month " .. prevMonth } end
    if nextMonth <= os.date("%Y-%m") then actions[#actions + 1] = { label = nextName .. " ›", args = "month " .. nextMonth } end
  end
  log(name .. " in " .. os.date("%B %Y", mo.first), table.concat(grid, "\n"), { mono = "1" })
  return log(mo.done .. " of " .. mo.counted .. " days done", "Streak " .. streak() .. ", longest " .. longest(),
    #actions > 0 and { actions = actions } or nil)
end

-- The page, or the month in the log where no page opens.
local function month(mo)
  if not showPage(mo) then logMonth(mo) end
end

-- The month the page (or the log) shows once the widget is filled: { year, month }, or nil.
local shownMonth

-- habit month [YYYY-MM]: from gui habit, the page's months or the widget's menu (the page), or typed
-- or a log line's button (the month in the log). A tap on the page's streak (done or undo with the
-- page's month) shows that month again.
if word == "month" or (started == "page" and askedMonth and (word == "done" or word == "undo")) then
  local y, m = now.year, now.month
  if askedMonth then
    local yy, mm = askedMonth:match("^(%d%d%d%d)%-(%d%d?)$")
    if tonumber(mm) < 1 or tonumber(mm) > 12 then
      return log(fmt.color("muted", "Usage: habit month [YYYY-MM]"), "Such as 'habit month " .. os.date("%Y-%m") .. "'")
    end
    y, m = tonumber(yy), tonumber(mm)
  end
  if string.format("%04d-%02d", y, m) > os.date("%Y-%m") then
    return log("No days of " .. os.date("%B %Y", os.time({ year = y, month = m, day = 1, hour = 12 })) .. " yet")
  end
  shownMonth = { y, m }
end

-- habit set <YYYY-MM-DD> <done|clear>: the page's Set a day, whose form gives the day and
-- whether it was done, or typed. A day before the habit's first one makes it the first. Clearing
-- the first day when it was done makes the oldest day done after it the first, or today: a day set
-- far back by mistake and cleared again leaves no missed days behind. The page then shows that
-- day's month.
if word == "set" then
  local values = (event and event.values) or {}
  local date = values.day or askedDay
  local state = values.state or askedState
  local y, m, d = tostring(date or ""):match("^(%d%d%d%d)%-(%d%d)%-(%d%d)$")
  local real = y and os.date("%Y-%m-%d", os.time({ year = tonumber(y), month = tonumber(m), day = tonumber(d), hour = 12 })) == date
  if not real then return form.error("Not a day: such as " .. day(1), "day") end
  if date > day(0) then return form.error("Not after today", "day") end
  if state ~= "done" and state ~= "clear" then return form.error("Pick done or clear", "state") end
  local wasDone = done[date] == true
  done[date] = state == "done" or nil
  save()
  if date < since then since = date end
  if state == "clear" and wasDone and date == since then
    since = nil
    for dd in pairs(done) do
      if dd > date and (not since or dd < since) then since = dd end
    end
    since = since or day(0)
  end
  if since ~= store.get("since" .. slot) then store.set("since" .. slot, since) end
  if started == nil then log(name .. " on " .. dayMonth(date) .. ": " .. (state == "done" and "done" or "not done")) end
  shownMonth = { tonumber(y), tonumber(m) }
end

local current = streak()
local label = current == 1 and "Day in a row" or "Days in a row"

-- Its widget: the streak large, over a dot for each day since its first, the oldest first: 1 for a
-- day you did it, 0 for any other. Kolahal lays the dots out as a calendar, with today's dot
-- larger: a day done is a filled dot, and a day missed a ring. Once today is done, the widget is
-- in the theme's good color, with "Done today" as the note at the foot of a large one. A tap runs this plugin
-- again with "done", or with "undo" once today is done: a second tap takes the first one back.
-- An undo changes only today, so the streak, the dots and the first day are as they were before.
-- A long-press shows Done (or Undo) and Month, which opens this card's page at once.
if widget then
  local points = {}
  for back = DAYS - 1, 0, -1 do
    if day(back) >= since then points[#points + 1] = done[day(back)] and 1 or 0 end
  end
  -- Only the first widget gets the run at 00:01. Each widget's content is old at midnight, so the
  -- widgets page runs it for the new day as soon as it is seen, and after 15 minutes at most.
  local midnight = os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 })
  local action = done[day(0)] and { args = "undo", label = "Undo" } or { args = "done", label = "Done today" }
  widget.show{
    title = name, icon = "check",
    value = current,
    label = label,
    points = points,
    style = "dots",
    color = done[day(0)] and "good" or nil,
    note = done[day(0)] and "Done today" or nil,
    tap = action,
    menu = {
      { label = done[day(0)] and "Undo" or "Done", args = action.args },
      { label = "Month", args = "month", page = "plugin" },
    },
    staleAfter = math.max(60, math.min(900, midnight - os.time())),
  }
end

-- habit month and habit set: the month's page, or the month in the log.
if shownMonth then return month(monthOf(shownMonth[1], shownMonth[2])) end

-- A run by hand: the streak and the week in the log, for habit, habit done and habit undo. A run
-- for the widgets page, for a tap or at its daily time logs nothing.
if started == nil then
  local marks = {}
  for back = 6, 0, -1 do
    marks[#marks + 1] = (back == 0 and "Today" or os.date("%a", noon(back))) .. " " .. (done[day(back)] and "✓" or "·")
  end
  log(name, fmt.stats({ { tostring(current), label } }) .. "\n" .. table.concat(marks, "  "))
end
