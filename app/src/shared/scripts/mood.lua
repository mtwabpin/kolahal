-- mood.lua — one mood a day, from awful to great, each in its color: a widget of the last 30 days, and a page of a month. No network.
-- @command
-- @desc Today's mood over a dot for each of the last 30 days, each in its mood's color: a widget, long-press it to pick a mood. gui mood opens a page of the month
-- @usage [awful|bad|okay|good|great|<1-5>|next|clear|month [YYYY-MM]|set <YYYY-MM-DD> <mood>]
-- @title Daily mood
-- @icon mood
-- @author Kolahal
-- @version 2.6
-- @widget chart 2x2
-- @page month
-- @tags mood, diary, chart
-- @requires 0.5.38
--
-- Usage:
--   mood                        today's mood and the last 7 days
--   mood good                   set today's mood: awful, bad, okay, good or great
--   mood 4                      the same by number, from 1 (awful) to 5 (great)
--   mood next                   one level down, as a tap on the widget does
--   mood clear                  take today's mood away
--   mood month                  this month in the log; gui mood opens its page
--   mood month 2026-11          another month
--   mood set 2026-12-08 good    set the mood of a day up to today, as the page's Set a day does
--
-- Its widget, once you placed it on the widgets page, shows today's mood large, over a dot for
-- each of the last 30 days: the better the mood, the larger the dot, and each dot in its mood's
-- color. A day with no mood is the smallest dot of all. The card takes the color of today's mood,
-- unless you chose a color for it. A tap on the widget moves today's mood one level down, from
-- great to awful and round to great again, so the first tap of a day sets it to great. A long-press
-- shows a menu of the five moods, from great to awful, and Month, which opens the month's page at
-- once.
-- Its content is old at midnight, so the widgets page runs it again when it next shows the card:
-- the new day starts with no mood.
--
-- The page shows a month: a dot a day in its mood's color, with the day of the month under it and
-- its mood under a finger, how many days had each mood, and the current and the longest streak
-- (days in a row with a mood, up to today or, while today has none yet, up to yesterday). A month
-- with no mood set says so in one line. A swipe or the arrows at the bottom go to the month before
-- (back to the first month with a mood) and after, and Set a day sets the mood of any
-- day up to today. The page opens with gui mood. A typed command writes to the log, as mood does
-- where no page opens: mood month writes the month there as a grid, a square a day in its mood's
-- color, two dots for a day with no mood, and today in brackets.
--
-- Every day with a mood is kept in its own store, and every widget of it shows the same days. It
-- needs no access.

-- What started this run: the widgets page ("widget"), a tap or a button ("action"), a page's
-- button ("page"), or you (nil).
local started = event and event.name

-- The days its widget shows.
local DAYS = 30
-- The five levels, from 1 to 5.
local WORDS = { "Awful", "Bad", "Okay", "Good", "Great" }
-- The color of each level, by its role in the theme (the names fmt.color, a card's color and zones
-- take), so every theme gives the colors and they follow a change of theme. Five roles that stay
-- apart in rose-pine, its light version and the other themes: bad and warn for the low moods, muted
-- for okay, text for good and good for great. Info is left out: in rose-pine it is close to good
-- (both blue-green, the light version most of all), and accent is the same green as good in green.
local ROLES = { "bad", "warn", "muted", "text", "good" }
-- A chart's points: a day with a mood is its level plus 1 (2 for awful, 6 for great) and a day
-- without one is 0, below the scale from 1 to 6: the smallest dot, smaller than awful's. The plus 1
-- also keeps the days from being all 0 and 1, which Kolahal draws as a habit's days done and
-- missed. Each zone colors one level's dots in its role; a day with no mood keeps the card's color.
local ZONES = {}
for i, role in ipairs(ROLES) do ZONES[i] = { from = i + 1, color = role } end

-- The day that was `back` days before today, as "2026-11-14". Noon keeps clear of the hour that a
-- clock change adds or removes.
local now = os.date("*t")
local function noon(back)
  return os.time({ year = now.year, month = now.month, day = now.day - back, hour = 12 })
end
local function day(back) return os.date("%Y-%m-%d", noon(back)) end
-- A day as the other plugins write it: "5 Nov".
local function dayMonth(back) return tonumber(os.date("%d", noon(back))) .. " " .. os.date("%b", noon(back)) end
-- The day `n` days after `date` ("2026-11-14").
local function after(date, n)
  local y, m, d = date:match("^(%d+)-(%d+)-(%d+)$")
  return os.date("%Y-%m-%d", os.time({ year = tonumber(y), month = tonumber(m), day = tonumber(d) + n, hour = 12 }))
end

-- The moods, kept as one digit a day from the first day with one: "2026-11-20:4020005", where 0 is a
-- day with no mood. About 365 bytes a year, so every day is kept. Up to 2.5, a mood typed as "4."
-- was kept as "4.0" in the middle of the digits: its ".0" is left out.
local moods = {}
local start, digits = (store.get("history") or ""):match("^(%d+%-%d+%-%d+):([%d.]*)$")
if start then
  digits = digits:gsub("%.0", "")
  local d = start
  for i = 1, #digits do
    local n = tonumber(digits:sub(i, i))
    if n >= 1 and n <= 5 then moods[d] = n end
    d = after(d, 1)
  end
end
-- Up to 1.1 it kept the last 30 days as "2026-11-20=4 2026-11-21=2". They are read once and kept
-- as above.
local old = store.get("days")
for d, n in (old or ""):gmatch("(%d+%-%d+%-%d+)=(%d)") do moods[d] = moods[d] or tonumber(n) end

-- Keeps every day with a mood, from the first to the last.
local function save()
  local first, last
  for d in pairs(moods) do
    if not first or d < first then first = d end
    if not last or d > last then last = d end
  end
  local out, d = {}, first
  while d and d <= last do
    out[#out + 1] = tostring(moods[d] or 0)
    d = after(d, 1)
  end
  store.set("history", first and (first .. ":" .. table.concat(out)) or nil)
  store.set("days", nil)
end

-- A level from a word or a number ("good", "Good", "4", "4."), or nil. math.floor makes it an
-- integer: 4.0 would be kept as "4.0".
local function levelOf(w)
  w = tostring(w or ""):lower()
  for i, name in ipairs(WORDS) do if name:lower() == w then return i end end
  local n = tonumber(w)
  if n and n >= 1 and n <= 5 and n == math.floor(n) then return math.floor(n) end
end

-- What to do: a level to set (1 to 5), "next", "clear", "month", "set", or nothing.
local word = ((args or {})[1] or ""):lower()
local level
if word ~= "" and word ~= "next" and word ~= "clear" and word ~= "month" and word ~= "set" then
  level = levelOf(word)
  if not level then
    return log(fmt.color("muted", "Usage: mood [<1-5>|<word>|clear|month [YYYY-MM]]"), "Words: awful, bad, okay, good, great")
  end
end

local before = moods[day(0)]
if word == "next" then
  -- One level down, and from awful round to great. With no mood yet, great: the moods of most
  -- days are then one or two taps away.
  moods[day(0)] = before and ((before - 2) % 5 + 1) or 5
elseif word == "clear" then
  moods[day(0)] = nil
elseif level then
  moods[day(0)] = level
end
local mood = moods[day(0)]
if mood ~= before or old then save() end

-- The days in a row with a mood, up to today, or up to yesterday while today has none yet.
local function streak()
  local back, n = moods[day(0)] and 0 or 1, 0
  while moods[day(back)] do back, n = back + 1, n + 1 end
  return n
end

-- The most days in a row with a mood, of all that are kept.
local function longest()
  local first, last
  for d in pairs(moods) do
    if not first or d < first then first = d end
    if not last or d > last then last = d end
  end
  local best, run, d = 0, 0, first
  while d and d <= last do
    run = moods[d] and run + 1 or 0
    if run > best then best = run end
    d = after(d, 1)
  end
  return best
end

-- A month: its year and month, its first day's time, its length, and for each mood how many of its
-- days had it, how many had one, and how many have come (up to today).
local function monthOf(y, m)
  local mo = { y = y, m = m, first = os.time({ year = y, month = m, day = 1, hour = 12 }) }
  mo.length = tonumber(os.date("%d", os.time({ year = y, month = m + 1, day = 0, hour = 12 })))
  mo.count, mo.set, mo.past = { 0, 0, 0, 0, 0 }, 0, 0
  for dd = 1, mo.length do
    local date = string.format("%04d-%02d-%02d", y, m, dd)
    if date <= day(0) then mo.past = mo.past + 1 end
    local n = moods[date]
    if n then mo.set, mo.count[n] = mo.set + 1, mo.count[n] + 1 end
  end
  return mo
end
-- The month `n` months after mo's, as "2026-11", and its name.
local function shift(mo, n)
  local t = os.time({ year = mo.y, month = mo.m + n, day = 1, hour = 12 })
  return os.date("%Y-%m", t), os.date("%B", t)
end
local function plural(n, one) return n .. " " .. one .. (n == 1 and "" or "s") end

-- The seconds to the next midnight, when today's dot and the streak move on: at least a minute.
local function untilMidnight()
  return math.max(60, os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 }) - os.time())
end

-- The month's page: a dot a day up to today or the month's end, in its mood's color, with its mood
-- in words under a finger; how many days had each mood, great first, each row in its color with a
-- bar on one scale; the streaks. A month with no mood set is one line that says so, with no zeros.
-- The month before (back to the first month with a mood) and after (up to this month) are the
-- page's previous and next, and Set a day (a form of a day and a mood) its button. Returns false where no
-- page can open.
local function showPage(mo)
  local points, texts, lastDay = {}, {}, math.min(mo.length, mo.past)
  for dd = 1, lastDay do
    local n = moods[string.format("%04d-%02d-%02d", mo.y, mo.m, dd)]
    points[#points + 1] = n and n + 1 or 0
    texts[#texts + 1] = n and WORDS[n] or "Not set"
  end
  local rows = {}
  for i = 5, 1, -1 do
    rows[#rows + 1] = {
      title = WORDS[i], color = ROLES[i], trailing = tostring(mo.count[i]),
      range = mo.count[i] > 0 and { low = 0, high = mo.count[i] } or nil,
    }
  end
  local prevMonth, prevName = shift(mo, -1)
  local nextMonth, nextName = shift(mo, 1)
  -- The first month with a mood, as "2026-11": the page goes no further back.
  local firstMonth = os.date("%Y-%m")
  for d in pairs(moods) do if d:sub(1, 7) < firstMonth then firstMonth = d:sub(1, 7) end end
  local cards = {
    {
      kind = "chart", size = "4x4", style = "dots", color = "muted",
      points = points, texts = texts, min = 1, max = 6, zones = ZONES,
      last = string.format("%04d-%02d-%02d", mo.y, mo.m, lastDay),
      summary = "Mood on " .. mo.set .. " of " .. lastDay .. " days of " .. os.date("%B", mo.first) .. ".",
    },
    { kind = "list", title = "Days by mood", items = rows },
    {
      kind = "stat", size = "4x1",
      value = plural(streak(), "day"), label = "Current streak",
      more = { { value = plural(longest(), "day"), label = "longest" } },
    },
  }
  local figure = ", " .. mo.set .. " of " .. plural(lastDay, "day")
  -- No mood set in the month: one line that says so, and where none is set at all, the button that
  -- sets one.
  if mo.set == 0 then
    cards = { {
      kind = "list", items = {},
      empty = next(moods) == nil and "No moods yet. Tap Set a day to set one" or ("No mood set in " .. os.date("%B", mo.first)),
    } }
    figure = ""
  end
  return page.show{
    title = "Mood",
    subtitle = os.date("%B %Y", mo.first) .. figure,
    cards = cards,
    previous = prevMonth >= firstMonth and { label = prevName, args = "month " .. prevMonth } or nil,
    ["next"] = nextMonth <= os.date("%Y-%m") and { label = nextName, args = "month " .. nextMonth } or nil,
    refresh = { args = "month " .. string.format("%04d-%02d", mo.y, mo.m) },
    staleAfter = untilMidnight(),
    buttons = { {
      label = "Set a day", icon = "edit_calendar", args = "set",
      form = {
        title = "Set a day",
        fields = {
          { name = "day", kind = "date", label = "Date", value = "today", max = "today" },
          { name = "mood", kind = "choice", label = "Mood", choices = { "awful", "bad", "okay", "good", "great" } },
        },
      },
    } },
  }
end

-- The month in the log, where no page opens: a grid with a space before each cell, two characters
-- wide: a square in its mood's color, two dots (dim, as the body is) for a day with no mood, and
-- nothing for a day still to come. Brackets take the spaces around today. The terminal font (mono)
-- keeps the columns in line. Under it, how many days had each mood, and buttons for the month
-- before and after.
local function logMonth(mo)
  local today = day(0)
  local cells = {}
  -- The empty cells before the 1st: Monday is the first column.
  for _ = 1, (tonumber(os.date("%w", mo.first)) + 6) % 7 do cells[#cells + 1] = { text = "  " } end
  for dd = 1, mo.length do
    local date = string.format("%04d-%02d-%02d", mo.y, mo.m, dd)
    local n = moods[date]
    local text = (date > today and "  ") or (n and fmt.color(ROLES[n], "██")) or "··"
    cells[#cells + 1] = { text = text, today = date == today, past = date <= today }
  end
  -- A week with no day up to today (the rest of this month, a month to come) is left out.
  local grid = { " M  T  W  T  F  S  S" }
  for i = 1, #cells, 7 do
    local row, wasToday, shown = {}, false, false
    for j = i, math.min(i + 6, #cells) do
      local c = cells[j]
      row[#row + 1] = (c.today and fmt.color("text", "[")) or (wasToday and fmt.color("text", "]")) or " "
      row[#row + 1] = c.text
      wasToday, shown = c.today, shown or c.past
    end
    if wasToday then row[#row + 1] = fmt.color("text", "]") end
    if shown then grid[#grid + 1] = (table.concat(row):gsub(" +$", "")) end
  end
  local counts = {}
  for i = 5, 1, -1 do counts[#counts + 1] = fmt.color(ROLES[i], WORDS[i]:lower() .. " " .. mo.count[i]) end
  local summary = mo.past == 0 and "No days of it yet"
    or (mo.set .. " of " .. mo.past .. " days set, streak " .. streak())
  local prevMonth, prevName = shift(mo, -1)
  local nextMonth, nextName = shift(mo, 1)
  local actions = { { label = "‹ " .. prevName, args = "month " .. prevMonth } }
  if nextMonth <= os.date("%Y-%m") then actions[#actions + 1] = { label = nextName .. " ›", args = "month " .. nextMonth } end
  log(os.date("%B %Y", mo.first), table.concat(grid, "\n"), { mono = "1" })
  return log(table.concat(counts, "  "), summary, { actions = actions })
end

-- The page, or the month in the log where no page opens.
local function month(mo)
  if not showPage(mo) then logMonth(mo) end
end

-- mood month [YYYY-MM]: from gui mood, a page's buttons or the widget's menu (the page), or typed or
-- a log line's button (the month in the log).
if word == "month" then
  local y, m = now.year, now.month
  local which = (args or {})[2]
  if which then
    local yy, mm = tostring(which):match("^(%d%d%d%d)%-(%d%d?)$")
    if not yy or tonumber(mm) < 1 or tonumber(mm) > 12 then
      return log(fmt.color("muted", "Usage: mood month [YYYY-MM]"), "Such as 'mood month " .. os.date("%Y-%m") .. "'")
    end
    y, m = tonumber(yy), tonumber(mm)
  end
  if string.format("%04d-%02d", y, m) > os.date("%Y-%m") then
    return log("No days of " .. os.date("%B %Y", os.time({ year = y, month = m, day = 1, hour = 12 })) .. " yet")
  end
  return month(monthOf(y, m))
end

-- The month the page (or the log) shows once the widget is filled: { year, month }, or nil.
local shownMonth

-- mood set <YYYY-MM-DD> <mood>: the page's Set a day, whose form gives the day and the mood, or typed.
-- The widget then shows the change, and the page that day's month.
if word == "set" then
  local values = (event and event.values) or {}
  local date = values.day or (args or {})[2]
  local n = levelOf(values.mood or (args or {})[3])
  local y, m, d = tostring(date or ""):match("^(%d%d%d%d)%-(%d%d)%-(%d%d)$")
  local real = y and os.date("%Y-%m-%d", os.time({ year = tonumber(y), month = tonumber(m), day = tonumber(d), hour = 12 })) == date
  if not real then return form.error("Not a day: such as " .. day(1), "day") end
  if date > day(0) then return form.error("Not after today", "day") end
  if not n then return form.error("Pick a mood: awful, bad, okay, good or great", "mood") end
  moods[date] = n
  save()
  mood = moods[day(0)]
  if started == nil then log("Mood on " .. date .. ": " .. WORDS[n]) end
  shownMonth = { tonumber(y), tonumber(m) }
end

-- How many days of the last 30 have a mood, and the mood most of them had (the better one on a tie).
local set, count = 0, { 0, 0, 0, 0, 0 }
for back = DAYS - 1, 0, -1 do
  local m = moods[day(back)]
  if m then set, count[m] = set + 1, count[m] + 1 end
end
local most
for i = 5, 1, -1 do if count[i] > 0 and (not most or count[i] > count[most]) then most = i end end

-- Its widget: today's mood large, over a dot for each of the last 30 days, the oldest first, each
-- in its mood's color (ZONES) and sized by its level. With no mood in 30 days every day is 0, and
-- Kolahal draws a ring a day: an empty calendar. The summary is what a screen reader says for the
-- dots. The card is in today's mood's color (a color chosen for the card on its settings page
-- wins), and so is today's word; with no mood today, the card keeps the theme's accent.
-- A tap runs this plugin again with "next". A long-press shows a menu of the five moods, great
-- first as the taps go, each running it with that mood's word, and Month, which opens the page.
-- Each widget's content is old at midnight, so the widgets page runs it for the new day as soon as
-- it is seen.
if widget then
  local points = {}
  for back = DAYS - 1, 0, -1 do points[#points + 1] = moods[day(back)] and moods[day(back)] + 1 or 0 end
  local summary
  if set == 0 then
    summary = "No mood set in the last " .. DAYS .. " days."
  else
    -- "Mostly" only says something over a few days.
    summary = "Mood on " .. set .. " of the last " .. DAYS .. " days"
      .. (set >= 3 and (", mostly " .. WORDS[most]:lower()) or "")
      .. "; today " .. (mood and WORDS[mood]:lower() or "not set") .. "."
  end
  local menu = {}
  for i = 5, 1, -1 do menu[#menu + 1] = { label = WORDS[i], args = WORDS[i]:lower() } end
  menu[#menu + 1] = { label = "Month", args = "month", page = "plugin" }
  local midnight = os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 })
  widget.show{
    title = "Mood", icon = "heart",
    color = mood and ROLES[mood] or nil,
    style = "dots",
    points = points,
    min = 1, max = 6,
    zones = ZONES,
    value = mood and WORDS[mood] or "Not set",
    label = mood and "Today, tap to change" or "Tap to set today's mood",
    labels = { dayMonth(DAYS - 1), "Today" },
    summary = summary,
    tap = { args = "next", label = "Change today's mood" },
    menu = menu,
    -- A change on another card, or typed, fills only that card or the first one. So the content
    -- is old after 15 minutes, and at midnight at the latest: this card shows the change then.
    staleAfter = math.max(60, math.min(900, midnight - os.time())),
  }
end

-- mood set: the day's month on the page, or in the log.
if shownMonth then return month(monthOf(shownMonth[1], shownMonth[2])) end

-- A run by hand: mood good and mood clear say what they did; mood alone writes today's mood, then a
-- bar for each of the last 7 days. A run for the widgets page or for a tap logs nothing.
if started == nil then
  if word == "clear" then return log(before and "Took today's mood away" or "No mood set today") end
  if set == 0 then
    return log("No mood yet", "'mood good' sets today's", { copy = "mood good" })
  end
  local week = {}
  for back = 6, 0, -1 do
    local m = moods[day(back)]
    week[#week + 1] = { back == 0 and "Today" or os.date("%a", noon(back)), m or 0, m and WORDS[m] or "Not set" }
  end
  log(mood and ("Today's mood: " .. WORDS[mood]) or "No mood set today", fmt.bars(week, { max = 5 }))
end
