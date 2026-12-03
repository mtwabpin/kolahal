-- habit.lua — one thing you do every day: your streak, over a dot for each day, a row for each week. No network.
-- @command
-- @desc A daily habit's streak, over a dot for each day, a row for each week: a widget. habit [done|undo]
-- @usage [done|undo]
-- @title Habit streak
-- @icon fire
-- @author Kolahal
-- @version 1.6
-- @widget chart 2x2
-- @at 00:01
-- @option name Exercise What you count
-- @tags habit, streak, chart
-- @requires 0.5.16
--
-- Usage:
--   habit                       the streak and the last 7 days
--   habit done                  mark today done
--   habit undo                  take today's mark away
--
-- Its widget, once you placed it on the widgets page, shows the streak large: the days in a row
-- that you did it. Under it is a dot for each day, a row for each week (five weeks at 4x2), so the
-- day you tend to skip shows. A tap on the widget marks today done. Once today is done, a tap
-- takes the mark away again, so a tap by mistake is easy to undo. habit undo does the same.
-- It runs a minute after midnight, so the widget starts the new day with an open dot.
--
-- The days are kept in its own store. It needs no access. A second widget, with a name option of
-- its own, counts another habit: each widget keeps its own days.

-- What started this run: its daily time ("at"), the widgets page ("widget"), a tap ("action"), or you (nil).
local started = event and event.name
-- Its daily time only starts the widget's new day. With no widget placed, there is nothing to do.
if started == "at" and not (widget and allowed("widget")) then return end

local word = (args or {})[1]
if word ~= nil and word ~= "done" and word ~= "undo" then
  return log(fmt.color("muted", "Usage: habit [done|undo]"))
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

-- Each widget keeps its own days: event.instance is "2", "3"… in a run for a second or later
-- widget, and nil for the first one and for a run you start.
local slot = (event and event.instance) or ""

-- The days you did it, kept as one text: "2026-11-12 2026-11-13".
local done = {}
for d in (store.get("days" .. slot) or ""):gmatch("%S+") do done[d] = true end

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

local changed = false
if word == "done" and not done[day(0)] then
  done[day(0)], changed = true, true
elseif word == "undo" and done[day(0)] then
  done[day(0)], changed = nil, true
end

-- The streak: the days in a row, up to today. While today is still open, it counts up to yesterday.
local first = done[day(0)] and 0 or 1
local streak = 0
while done[day(first + streak)] do streak = streak + 1 end

-- Only the streak's days and the widget's days are kept: an older day changes nothing shown here.
if changed then
  local keep = {}
  for back = math.max(first + streak, DAYS) - 1, 0, -1 do
    if done[day(back)] then keep[#keep + 1] = day(back) end
  end
  store.set("days" .. slot, table.concat(keep, " "))
end

-- The last 7 days, the oldest first: the day's name, and whether you did it.
local week = {}
for back = 6, 0, -1 do
  week[#week + 1] = { back == 0 and "Today" or os.date("%a", noon(back)), done[day(back)] or false }
end

local name = (options.name or ""):gsub("^%s+", ""):gsub("%s+$", "")
if name == "" then name = "Habit" end
local label = streak == 1 and "Day in a row" or "Days in a row"

-- Its widget: the streak large, over a dot for each day since its first, the oldest first: 1 for a
-- day you did it, 0 for any other. Kolahal lays the dots out as a calendar, with today's dot
-- larger: a day done is a filled dot, and a day missed a ring. Once today is done, the widget is
-- in the theme's good colour, with "Done today" as the note at the foot of a large one. A tap runs this script
-- again with "done", or with "undo" once today is done: a second tap takes the first one back.
-- An undo changes only today, so the streak, the dots and the first day are as they were before.
if widget then
  local points = {}
  for back = DAYS - 1, 0, -1 do
    if day(back) >= since then points[#points + 1] = done[day(back)] and 1 or 0 end
  end
  -- Only the first widget gets the run at 00:01. Each widget's content is old at midnight, so the
  -- widgets page runs it for the new day as soon as it is seen.
  local midnight = os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 })
  widget.show{
    title = name, icon = "check",
    value = streak,
    label = label,
    points = points,
    style = "dots",
    color = done[day(0)] and "good" or nil,
    note = done[day(0)] and "Done today" or nil,
    tap = done[day(0)] and { args = "undo", label = "Undo" } or { args = "done", label = "Done today" },
    staleAfter = math.max(60, midnight - os.time()),
  }
end

-- A run by hand: the streak and the week in the log. A run for the widgets page, for a tap or at
-- its daily time logs nothing.
if started == nil then
  local marks = {}
  for i, d in ipairs(week) do marks[i] = d[1] .. " " .. (d[2] and "✓" or "·") end
  log(name, fmt.stats({ { tostring(streak), label } }) .. "\n" .. table.concat(marks, "  "))
end
