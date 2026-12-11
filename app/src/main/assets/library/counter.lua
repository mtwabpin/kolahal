-- counter.lua — a count for each day, such as glasses of water, on a widget with Undo, and a page of a month. No network.
-- @command
-- @desc A count for each day, such as glasses of water, toward a target if you set one: a widget. gui counter opens a page of the month
-- @usage [add|undo|month [YYYY-MM]] [<card>]
-- @title Daily counter
-- @icon exposure_plus_1
-- @author Kolahal
-- @version 1.3
-- @widget buttons 2x1
-- @page month
-- @option name Water What you count
-- @option unit glasses What you count it in, such as glasses or cups; empty for none
-- @option target 8 How many a day; 0 for no target
-- @option icon drop The widget's icon: a name such as drop or coffee, or an emoji
-- @tags counter, water, tally
-- @requires 0.5.38
--
-- Usage:
--   counter                     today's count and the last 7 days
--   counter add                 add one
--   counter undo                take one back
--   counter month               this month's days
--   counter month 2026-11       another month
--   counter month 2026-11 2     another month of the second card's count
--   gui counter                 this month's page
--
-- Its widget, once you placed it on the widgets page, has two buttons. The first shows today's
-- count, "5 of 8" with a target or "5 glasses" without one, and a tap on it adds one. Undo takes
-- one back, so a tap by mistake is easy to fix. Once the count reaches the target, the widget is
-- in the theme's good colour. Each day starts again at 0. A long-press shows Month, which opens
-- the month's page.
--
-- The page shows a month: a bar for each day's count, in the good colour from the target, with the
-- target as a dashed line, and today's count with the average day, the days at the target and the
-- best day. Its buttons go to the month before and after, and Add one adds one to today. Pages are
-- in Lab (Plugin pages on Settings' Lab page). A typed command writes to the log: counter month
-- writes the month's days there.
--
-- Its options say what it counts: name (Water), unit (glasses), target (8 a day; 0 for none) and
-- icon (drop, another icon name such as coffee, or an emoji). To count two things, place the
-- widget twice and set the second one's options: each widget keeps its own count, and its menu
-- opens its own page.
--
-- Every day's count is kept in its own store (about 4 KB a year). It needs no access.

-- What started this run: a tap or a menu ("action"), the widgets page ("widget"), a page's button
-- ("page"), or you (nil).
local started = event and event.name

local word = (args or {})[1]
if word ~= nil and word ~= "add" and word ~= "undo" and word ~= "month" then
  return log(fmt.color("muted", "Usage: counter [add|undo|month [YYYY-MM]] [<card>]"))
end
-- The words after the first: a month ("2026-11") and the card's number ("2"), in either order.
local askedMonth, askedCard
for i = 2, #(args or {}) do
  local w = tostring(args[i])
  if w:match("^%d%d%d%d%-%d%d?$") then askedMonth = w elseif w:match("^%d+$") then askedCard = w end
end

-- The days the log shows: today and the 6 before it.
local DAYS = 7

-- The day that was `back` days before today, as "2026-11-21". Noon keeps clear of the hour that a
-- clock change adds or removes.
local now = os.date("*t")
local function noon(back)
  return os.time({ year = now.year, month = now.month, day = now.day - back, hour = 12 })
end
local function day(back) return os.date("%Y-%m-%d", noon(back)) end

-- Which card's count: the card's number in the words, or the card that was tapped (event.instance
-- is "2", "3"… for a second or later widget), or the first. The run fills a widget only when it is
-- that card's: a page's button runs with no card, so it fills none but the first.
local card = askedCard or (event and event.instance) or "1"
local own = card == ((event and event.instance) or "1")
local slot = card == "1" and "" or card
local cardWord = card == "1" and "" or (" " .. card)
local key = "days" .. slot

-- The counts, kept as one text, the oldest first: "2026-11-20=8 2026-11-21=5". A day that isn't
-- there counted 0.
local counts = {}
for d, n in (store.get(key) or ""):gmatch("(%d+%-%d+%-%d+)=(%d+)") do counts[d] = tonumber(n) end
local count = counts[day(0)] or 0

-- add counts one more. undo takes one back, down to 0: with nothing to take back it changes nothing.
if word == "add" or (word == "undo" and count > 0) then
  count = count + (word == "add" and 1 or -1)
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
-- of 0, nothing or a word is no target. A page's run has the first card's options, so each card's
-- are kept for its page: "Water<tab>glasses<tab>8<tab>drop".
local function trim(s) return ((s or ""):gsub("^%s+", ""):gsub("%s+$", "")) end
local name, unit, targetText, icon
if own then
  name, unit, targetText, icon = trim(options.name), trim(options.unit), trim(options.target), trim(options.icon)
  local kept = table.concat({ name, unit, targetText, icon }, "\t"):gsub("\n", " ")
  if store.get("card" .. slot) ~= kept then store.set("card" .. slot, kept) end
else
  name, unit, targetText, icon = (store.get("card" .. slot) or ""):match("^([^\t]*)\t([^\t]*)\t([^\t]*)\t([^\t]*)$")
  name, unit, targetText, icon = name or "", unit or "", targetText or "", icon or ""
end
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

-- Today's count as the widget shows it: "5 of 8" with a target, "5 glasses" without one.
local shown = target and (count .. " of " .. target) or counted(count)
local reached = target ~= nil and count >= target

-- Its widget: two buttons. The first shows today's count, and a tap on it runs this script again
-- with "add". Undo, in the muted colour, runs it with "undo": a tap by mistake is taken back. Once
-- the count reaches the target, the widget is in the theme's good colour. A long-press shows Month,
-- which opens this card's page.
-- The widget counts as old after 15 minutes (a count added on the page fills only the first card),
-- and at midnight at the latest: the widgets page then runs this script again when it shows it, so
-- the new day starts at 0.
if widget and own then
  local midnight = os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 })
  widget.show{
    title = name,
    icon = icon,
    color = reached and "good" or nil,
    staleAfter = math.max(60, math.min(900, midnight - os.time())),
    items = {
      { label = shown, icon = icon, tap = { args = "add", label = "Add " .. counted(1) } },
      { label = "Undo", color = "muted", tap = { args = "undo", label = "Undo" } },
    },
    menu = { { label = "Month", args = "month" .. cardWord } },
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

-- The month's page: a bar for each day's count, in the good colour from the target, with the target
-- as a dashed line; today's count (a past month's total) with the average day, the days at the
-- target and the best day. Buttons: the month before (from the first month with a count), Add one,
-- and the month after (up to this month). Returns false where no page can open.
local function showPage(mo)
  local points, total, best, atTarget = {}, 0, 0, 0
  for i, date in ipairs(mo.days) do
    local n = counts[date] or 0
    points[i] = n
    total = total + n
    if n > best then best = n end
    if target and n >= target then atTarget = atTarget + 1 end
  end
  local this = string.format("%04d-%02d", mo.y, mo.m) == os.date("%Y-%m")
  local monthName = os.date("%B", mo.first)
  local more = { { value = (string.format("%.1f", #points > 0 and total / #points or 0):gsub("%.0$", "")), label = "A day" } }
  if target then more[#more + 1] = { value = atTarget .. " of " .. #points, label = "Days at target" } end
  more[#more + 1] = { value = counted(best), label = "Best day" }
  local prevMonth, prevName = shift(mo, -1)
  local nextMonth, nextName = shift(mo, 1)
  local buttons = {}
  if prevMonth >= firstMonth() then
    buttons[#buttons + 1] = { label = prevName, icon = "chevron_left", args = "month " .. prevMonth .. cardWord }
  end
  buttons[#buttons + 1] = { label = "Add one", icon = "add", args = "add" .. cardWord }
  if nextMonth <= os.date("%Y-%m") then
    buttons[#buttons + 1] = { label = nextName, icon = "chevron_right", args = "month " .. nextMonth .. cardWord }
  end
  local said = {}
  for i, n in ipairs(points) do said[i] = tostring(n) end
  return page.show{
    title = name,
    subtitle = os.date("%B %Y", mo.first) .. " · " .. counted(total),
    cards = {
      {
        kind = "chart", size = "4x4", style = "bars", points = points, min = 0,
        labels = #points > 1 and { dayMonth(mo.days[1]), this and "Today" or dayMonth(mo.days[#mo.days]) } or nil,
        goal = target and { value = target, label = "Target" } or nil,
        zones = target and { { from = target, color = "good" } } or nil,
        summary = name .. " in " .. monthName .. (target and (", target " .. target) or "") .. ": " .. table.concat(said, ", "),
      },
      {
        kind = "stat", size = "4x1",
        value = this and shown or counted(total), label = this and "Today" or ("In " .. monthName),
        color = this and reached and "good" or nil,
        more = more,
      },
    },
    buttons = buttons,
  }
end

-- The month's days in the log, where no page opens, each with its bar, on the target's scale.
local function logMonth(mo)
  local rows, total = {}, 0
  for i, date in ipairs(mo.days) do
    rows[i] = { tostring(tonumber(date:sub(9, 10))), counts[date] or 0 }
    total = total + (counts[date] or 0)
  end
  local prevMonth, prevName = shift(mo, -1)
  local nextMonth, nextName = shift(mo, 1)
  local actions = {}
  if prevMonth >= firstMonth() then actions[#actions + 1] = { label = "‹ " .. prevName, args = "month " .. prevMonth .. cardWord } end
  if nextMonth <= os.date("%Y-%m") then actions[#actions + 1] = { label = nextName .. " ›", args = "month " .. nextMonth .. cardWord } end
  if #rows == 0 then return log(name .. " in " .. os.date("%B %Y", mo.first), "No days of it yet") end
  log(name .. " in " .. os.date("%B %Y", mo.first) .. ": " .. counted(total), fmt.bars(rows, { max = target }),
    #actions > 0 and { actions = actions } or nil)
end

-- counter month [YYYY-MM] [<card>]: typed, from gui counter, a page's or a log line's buttons, or
-- the widget's menu. A page's Add one shows this month again.
if word == "month" or (word == "add" and started == "page") then
  local y, m = now.year, now.month
  if askedMonth and word == "month" then
    local yy, mm = askedMonth:match("^(%d%d%d%d)%-(%d%d?)$")
    if tonumber(mm) < 1 or tonumber(mm) > 12 then
      return log(fmt.color("muted", "Usage: counter month [YYYY-MM] [<card>]"), "Such as 'counter month " .. os.date("%Y-%m") .. "'")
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

-- A run by hand: counter alone asks for this month's page, which a typed command doesn't get. Then,
-- and for counter add and counter undo: today's count large, and the last 7 days, each with its
-- bar, on the target's scale when there is one. A run for the widgets page or for a tap logs nothing.
if started == nil then
  if word == nil and showPage(monthOf(now.year, now.month)) then return end
  local week = {}
  for back = DAYS - 1, 0, -1 do
    week[#week + 1] = { back == 0 and "Today" or os.date("%a", noon(back)), counts[day(back)] or 0 }
  end
  local today = target and (shown .. (unit ~= "" and " " .. unit or "")) or shown
  log(name, fmt.stats({ { today, "Today" } }) .. "\n" .. fmt.bars(week, { max = target }))
end
