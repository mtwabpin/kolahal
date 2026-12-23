-- counter.lua — a count for each day, such as glasses of water, on a widget with − and +, and a page of a month. No network.
-- @command
-- @desc A count for each day, such as glasses of water, toward a target if you set one: a widget. gui counter opens a page of the month
-- @usage [add|undo|set <number>|month [YYYY-MM]]
-- @title Daily counter
-- @icon exposure_plus_1
-- @author Kolahal
-- @version 1.8
-- @widget counter 2x1
-- @page month
-- @option name Water What you count
-- @option unit glasses What you count it in, such as glasses or cups; empty for none
-- @option target 8 How many a day; 0 for no target
-- @option icon drop The widget's icon: a name such as drop or coffee, or an emoji
-- @tags counter, water, tally
-- @requires 1.12.0
--
-- Usage:
--   counter                     today's count and the last 7 days
--   counter add                 add one
--   counter undo                take one back
--   counter set 7               make today's count 7
--   counter month               this month's days
--   counter month 2026-11       another month
--   gui counter                 this month's page
--
-- Its widget, once you placed it on the widgets page, shows today's count between − and +, with the
-- target under it ("of 8 glasses"), or the unit without one. Quick taps add up on the card, and this
-- plugin runs once, a moment after the last one, with the new count. Once the count reaches the
-- target, the widget is in the theme's good color. Each day starts again at 0. A long-press shows
-- Month, which opens the month's page at once.
--
-- The page shows a month: a bar for each day's count, in the good color from the target, with the
-- target as a dashed line, and today's count with the average day and the days at the target (a
-- past month leads with its average day). A month with nothing counted says so in one line. A swipe or the arrows at the bottom go to the
-- month before and after. This month's page has Add one, and Undo on a long-press on today's
-- count. A typed command writes to the log: counter month writes the month's days there.
--
-- Its options say what it counts: name (Water), unit (glasses), target (8 a day; 0 for none) and
-- icon (drop, another icon name such as coffee, or an emoji). To count two things, place the
-- widget twice and set the second one's options: each widget keeps its own count, and its menu
-- opens its own page. A typed command is the first widget's count.
--
-- Every day's count is kept in its own store (about 4 KB a year). It needs no access.

-- What started this run: a tap or a menu ("action"), the widgets page ("widget"), a page's button
-- ("page"), or you (nil).
local started = event and event.name

-- The largest count that can be set.
local MOST = 999999

local word = (args or {})[1]
-- counter set 7: the new count. − and + write the day they counted on before it: "set 2026-11-21 7".
local setDay, setTo
if word == "set" then
  setDay, setTo = args[2], args[3]
  if setTo == nil then setDay, setTo = nil, args[2] end
  setTo = tostring(setTo or ""):match("^%d+$") and tonumber(setTo)
end
if (word ~= nil and word ~= "add" and word ~= "undo" and word ~= "set" and word ~= "month")
  or (word == "set" and not (setTo and setTo <= MOST)) then
  return log(fmt.color("muted", "Usage: counter [add|undo|set <number>|month [YYYY-MM]]"))
end
-- The word after the first: a month ("2026-11").
local askedMonth = (args or {})[2]
if askedMonth and not tostring(askedMonth):match("^%d%d%d%d%-%d%d?$") then askedMonth = nil end

-- The days the log shows: today and the 6 before it.
local DAYS = 7

-- The day that was `back` days before today, as "2026-11-21". Noon keeps clear of the hour that a
-- clock change adds or removes.
local now = os.date("*t")
local function noon(back)
  return os.time({ year = now.year, month = now.month, day = now.day - back, hour = 12 })
end
local function day(back) return os.date("%Y-%m-%d", noon(back)) end

-- Which card's count: the card that was tapped, or whose menu opened the page (event.instance is
-- "2", "3"… for a second or later widget), or the first. Its options are that card's too.
local card = (event and event.instance) or "1"
local key = "days" .. (card == "1" and "" or card)

-- The counts, kept as one text, the oldest first: "2026-11-20=8 2026-11-21=5". A day that isn't
-- there counted 0.
local counts = {}
for d, n in (store.get(key) or ""):gmatch("(%d+%-%d+%-%d+)=(%d+)") do counts[d] = tonumber(n) end
local count = counts[day(0)] or 0

-- add counts one more. undo takes one back, down to 0. set makes the count a number. A card still on
-- an earlier day at midnight sends that day's count and the taps after it: only the taps count today.
local new = count
if word == "add" then new = count + 1 end
if word == "undo" then new = math.max(0, count - 1) end
if word == "set" then
  new = setTo
  if setDay and setDay ~= day(0) then new = math.max(0, count + setTo - (counts[setDay] or 0)) end
end
if new ~= count then
  count = new
  counts[day(0)] = count
  -- Every day is kept, but a day with 0 isn't.
  local keep = {}
  for d, n in pairs(counts) do
    if n > 0 then keep[#keep + 1] = d .. "=" .. n end
  end
  table.sort(keep)
  store.set(key, #keep > 0 and table.concat(keep, " ") or nil)
end

-- What it counts, from its options: "Water", in "glasses", 8 a day, with the drop icon. A target
-- of 0, nothing or a word is no target.
local function trim(s) return ((s or ""):gsub("^%s+", ""):gsub("%s+$", "")) end
local name, unit, targetText, icon = trim(options.name), trim(options.unit), trim(options.target), trim(options.icon)
if name == "" then name = "Counter" end
local target = math.floor(tonumber(targetText) or 0)
if target <= 0 then target = nil end
if icon == "" then icon = nil end

-- The unit for a count of one: "glass" for "glasses", "cup" for "cups". A unit with no plural
-- ending, such as ml, stays as it is.
local function one(u)
  if u:match("sses$") or u:match("[xz]es$") or u:match("[cs]hes$") then return u:sub(1, -3) end
  if u:match("[^s]s$") then return u:sub(1, -2) end
  return u
end

-- A count with its unit: "5 glasses", "1 glass", or "5" with no unit.
local function counted(n)
  if unit == "" then return tostring(n) end
  return n .. " " .. (n == 1 and one(unit) or unit)
end

-- Today's count as the page and the log show it: "5 of 8" with a target, "5 glasses" without one.
local shown = target and (count .. " of " .. target) or counted(count)
local reached = target ~= nil and count >= target

-- Its widget: today's count with − and +. A moment after the last tap, this plugin runs again with the
-- words of tap and the new count, such as "set 2026-11-21 7". Once the count reaches the target, the
-- widget is in the theme's good color. A long-press shows Month, which opens this card's page at once.
-- The widget counts as old after 15 minutes, and at midnight at the latest: the widgets page then
-- runs this plugin again when it shows it, so the new day starts at 0.
if widget then
  local midnight = os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 })
  widget.show{
    title = name,
    icon = icon,
    color = reached and "good" or nil,
    staleAfter = math.max(60, math.min(900, midnight - os.time())),
    value = count,
    min = 0,
    goal = target,
    unit = unit ~= "" and ((target or count) == 1 and one(unit) or unit) or nil,
    tap = { args = "set " .. day(0) },
    menu = { { label = "Month", args = "month", page = "plugin" } },
  }
end

-- A month: its year and month, its first day's time, its length, and its days up to today.
local function monthOf(y, m)
  local mo = { y = y, m = m, first = os.time({ year = y, month = m, day = 1, hour = 12 }) }
  mo.length = tonumber(os.date("%d", os.time({ year = y, month = m + 1, day = 0, hour = 12 })))
  mo.days = {}
  for dd = 1, mo.length do
    local date = string.format("%04d-%02d-%02d", y, m, dd)
    if date <= day(0) then mo.days[#mo.days + 1] = date end
  end
  return mo
end
-- The month `n` months after mo's, as "2026-11", and its name.
local function shift(mo, n)
  local t = os.time({ year = mo.y, month = mo.m + n, day = 1, hour = 12 })
  return os.date("%Y-%m", t), os.date("%B", t)
end
-- The first month with a count, as "2026-11", or this month.
local function firstMonth()
  local first = os.date("%Y-%m")
  for d in pairs(counts) do if d:sub(1, 7) < first then first = d:sub(1, 7) end end
  return first
end
local function dayMonth(date)
  local y, m, d = date:match("^(%d+)-(%d+)-(%d+)$")
  return tonumber(d) .. " " .. os.date("%b", os.time({ year = tonumber(y), month = tonumber(m), day = tonumber(d), hour = 12 }))
end

-- The seconds to the next midnight, when today's count starts again: at least a minute.
local function untilMidnight()
  return math.max(60, os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 }) - os.time())
end

-- The month's page: a bar for each day's count, in the good color from the target, with the target
-- as a dashed line; today's count (a past month's average day) with two smaller values: the average
-- day and the days at the target, with the best day where one of those is missing (the chart calls
-- out the best day already). A month with nothing counted is one line that says so, with no chart
-- and no zeros. The month before (from the first month with a count) and after (up
-- to this month) are the page's previous and next. This month has Add one, and Undo in the menu of
-- today's count. Returns false where no page can open.
local function showPage(mo)
  local points, labels, texts, total, best, atTarget = {}, {}, {}, 0, 0, 0
  local this = string.format("%04d-%02d", mo.y, mo.m) == os.date("%Y-%m")
  for i, date in ipairs(mo.days) do
    local n = counts[date] or 0
    points[i], texts[i] = n, counted(n)
    labels[i] = (this and date == day(0)) and "Today" or dayMonth(date)
    total = total + n
    if n > best then best = n end
    if target and n >= target then atTarget = atTarget + 1 end
  end
  local monthName = os.date("%B", mo.first)
  local average = (string.format("%.1f", #points > 0 and total / #points or 0):gsub("%.0$", ""))
  local more = {}
  if this then more[1] = { value = average, label = "a day" } end
  if target then more[#more + 1] = { value = atTarget .. " of " .. #points, label = "at target" } end
  if #more < 2 then more[#more + 1] = { value = counted(best), label = "best day" } end
  local prevMonth, prevName = shift(mo, -1)
  local nextMonth, nextName = shift(mo, 1)
  local stat = {
    kind = "stat", size = "4x1",
    value = this and shown or average, label = this and "Today" or "A day",
    color = this and reached and "good" or nil,
    more = more,
  }
  if this and count > 0 then stat.menu = { { label = "Undo", args = "undo" } } end
  local cards = {
    {
      kind = "chart", size = "4x4", style = "bars", points = points, min = 0,
      labels = labels, texts = texts,
      goal = target and { value = target, label = "Target" } or nil,
      zones = target and { { from = target, color = "good" } } or nil,
    },
    stat,
  }
  -- Nothing counted in the month: one line that says so, and on this month's page the button that
  -- fills it.
  if total == 0 then
    local none = unit ~= "" and ("No " .. unit .. " counted") or "Nothing counted"
    cards = { {
      kind = "list", items = {},
      empty = this and (none .. " this month yet. Tap Add one to count one") or (none .. " in " .. monthName),
    } }
  end
  return page.show{
    title = name,
    subtitle = os.date("%B %Y", mo.first) .. (total > 0 and ", " .. counted(total) or ""),
    cards = cards,
    previous = prevMonth >= firstMonth() and { label = prevName, args = "month " .. prevMonth } or nil,
    ["next"] = nextMonth <= os.date("%Y-%m") and { label = nextName, args = "month " .. nextMonth } or nil,
    refresh = { args = "month " .. string.format("%04d-%02d", mo.y, mo.m) },
    staleAfter = untilMidnight(),
    buttons = this and { { label = "Add one", icon = "add", args = "add" } } or nil,
  }
end

-- The month's days in the log, where no page opens, each with its bar, on the target's scale.
-- Buttons go to the month before and after; a further card's month has none, as a button under a
-- line runs for the first card.
local function logMonth(mo)
  local rows, total = {}, 0
  for i, date in ipairs(mo.days) do
    rows[i] = { tostring(tonumber(date:sub(9, 10))), counts[date] or 0 }
    total = total + (counts[date] or 0)
  end
  local prevMonth, prevName = shift(mo, -1)
  local nextMonth, nextName = shift(mo, 1)
  local actions = {}
  if card == "1" then
    if prevMonth >= firstMonth() then actions[#actions + 1] = { label = "‹ " .. prevName, args = "month " .. prevMonth } end
    if nextMonth <= os.date("%Y-%m") then actions[#actions + 1] = { label = nextName .. " ›", args = "month " .. nextMonth } end
  end
  if #rows == 0 then return log(name .. " in " .. os.date("%B %Y", mo.first), "No days of it yet") end
  log(name .. " in " .. os.date("%B %Y", mo.first) .. ": " .. counted(total), fmt.bars(rows, { max = target }),
    #actions > 0 and { actions = actions } or nil)
end

-- counter month [YYYY-MM]: typed, from gui counter, the page's months or a log line's buttons, or
-- the widget's menu. The page's Add one and Undo show this month again.
if word == "month" or ((word == "add" or word == "undo") and started == "page") then
  local y, m = now.year, now.month
  if askedMonth and word == "month" then
    local yy, mm = askedMonth:match("^(%d%d%d%d)%-(%d%d?)$")
    if tonumber(mm) < 1 or tonumber(mm) > 12 then
      return log(fmt.color("muted", "Usage: counter month [YYYY-MM]"), "Such as 'counter month " .. os.date("%Y-%m") .. "'")
    end
    y, m = tonumber(yy), tonumber(mm)
  end
  if string.format("%04d-%02d", y, m) > os.date("%Y-%m") then
    return log("No days of " .. os.date("%B %Y", os.time({ year = y, month = m, day = 1, hour = 12 })) .. " yet")
  end
  local mo = monthOf(y, m)
  if not showPage(mo) then logMonth(mo) end
  return
end

-- A run by hand, counter, counter add, counter undo and counter set: today's count large, and the
-- last 7 days, each with its bar, on the target's scale when there is one. A run for the widgets page
-- or for a tap logs nothing.
if started == nil then
  local week = {}
  for back = DAYS - 1, 0, -1 do
    week[#week + 1] = { back == 0 and "Today" or os.date("%a", noon(back)), counts[day(back)] or 0 }
  end
  local today = target and (shown .. (unit ~= "" and " " .. unit or "")) or shown
  log(name, fmt.stats({ { today, "Today" } }) .. "\n" .. fmt.bars(week, { max = target }))
end
