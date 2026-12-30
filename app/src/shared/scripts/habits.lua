-- habits.lua — today's habits as a checklist, each with its streak and a month of its own, a dot for each day. No network.
-- @command
-- @desc Today's habits as a checklist, each with its streak: a widget. A widget can also show one habit, a dot for each day. gui habits opens a page with every habit's month. habits [add <name>|rm <n>|done <n>|undo <n>|month <n>|set <n> <day> <done|clear>|days|months]
-- @usage [add <name>|rm <n>|done <n>|undo <n>|month <n> [YYYY-MM]|set <n> <YYYY-MM-DD> <done|clear>|days|months]
-- @title Habits
-- @icon checklist
-- @author Kolahal
-- @version 2.0
-- @widget list 4x2
-- @page days
-- @option show checklist What a widget shows: checklist for all of today's habits, or one habit's name for its streak and a dot for each day
-- @tags habit, streak, checklist, chart
-- @requires 0.5.38
--
-- Usage:
--   habits                           the habits, done or not today, with their streaks
--   habits add Floss                 add a habit at the end of the list
--   habits rm 2                      remove habit #2, with all its days
--   habits done 2                    mark habit #2 done today
--   habits undo 2                    take today's mark from habit #2 away
--   habits month 2                   habit #2's month in the log; gui habits month 2 opens its page
--   habits month 2 2026-11           another month
--   habits set 2 2026-12-08 done     mark any day up to today done; clear takes the mark away
--   habits days                      the page in the log; gui habits opens it
--   habits months                    each habit's last 30 days and longest streak; gui habits months opens them
--
-- Its widget, once you placed it on the widgets page, shows a row for each habit: a checkbox, its
-- name and its streak, the days in a row that you did it. A tap on a row marks it done today, and a
-- second tap takes the mark away, as habits done and habits undo do. At midnight the checkboxes
-- clear. A streak carries on while today is still open, and ends when a whole day goes by without a
-- mark. Once every habit is done, the widget is in the theme's good color. A tap on the card outside
-- its rows opens the page, which shows every habit where the card shows its first 12. A long-press on
-- a row opens that habit's month.
--
-- With a habit's name as its show option, a widget is about that habit alone: its streak and its name, over a
-- dot for each day, a row for each week (five weeks at 4x2), so the day you tend to skip shows. A tap
-- marks today done, and a second one takes the mark away. A long-press shows its month and the page of
-- all habits. Each widget has an option of its own, on its settings page under This card, so one can
-- show the checklist, a second Read and a third Run.
--
-- The page has two views. Today: the checklist (a long-press on a row offers Month, and Remove, which
-- asks first) and, with two habits or more, a bar for each of the last 30 days with how many were done,
-- in the good color when all were. Months: the habits, each with how many of the last 30 days it was
-- done and its longest streak. Add habit saves a habit. A tap on a row of Months opens that habit's
-- month: a dot a day from its first day, filled for a day done, with the day of the month under it, and
-- the current and the longest streak. A swipe or the arrows go to the month before and after, and Set a
-- day marks any day up to today done or not. A typed command writes to the log, as habits does where no
-- page opens.
--
-- The habits are kept in its own store, with every day done since a habit's first, a digit a day (about
-- 365 bytes a year for each habit). It needs no access.

-- What started this run: the widgets page ("widget"), a tap or a menu ("action"), a page's button,
-- row or form ("page"), or you (nil).
local started = event and event.name
local fromPage = started == "page"
-- Typed, or a button under a line in the log: the answer goes to the log.
local inLog = started == nil or (started == "action" and not event.widget)
local values = (event and event.values) or {}

-- A page's list keeps 60 rows: more habits than that would not show there.
local MAX = 60
-- The days the page's bars and counts go back, and the days a habit's widget can show: five weeks, at 4x2.
local SHOWN, DOTS = 30, 35
-- The first day that can be set. With it, 60 habits stay well under the store's 1 MB for a value.
local EARLIEST = "2000-01-01"

-- A day is a whole number here, the days since 1970-01-01 in the calendar. So the day before is one
-- less, whatever the clock does: no hour that a clock change adds or removes, and no time zone.
local function number(y, m, d)
  if m <= 2 then y = y - 1 end
  local era = y // 400
  local year = y - era * 400
  local inYear = (153 * ((m + 9) % 12) + 2) // 5 + d - 1
  return era * 146097 + year * 365 + year // 4 - year // 100 + inYear - 719468
end
-- The year, the month and the day of the month of day `n`.
local function parts(n)
  n = n + 719468
  local era = n // 146097
  local inEra = n - era * 146097
  local year = (inEra - inEra // 1460 + inEra // 36524 - inEra // 146096) // 365
  local inYear = inEra - (365 * year + year // 4 - year // 100)
  local mp = (5 * inYear + 2) // 153
  local m = mp < 10 and mp + 3 or mp - 9
  return year + era * 400 + (m <= 2 and 1 or 0), m, inYear - (153 * mp + 2) // 5 + 1
end
-- Day `n` as "2026-11-14", and such a text as its day; nil for one that is no day ("2026-02-30").
local function text(n) return string.format("%04d-%02d-%02d", parts(n)) end
local function dayOf(date)
  local y, m, d = tostring(date or ""):match("^(%d%d%d%d)%-(%d%d)%-(%d%d)$")
  if not y then return nil end
  local n = number(math.tointeger(tonumber(y)), math.tointeger(tonumber(m)), math.tointeger(tonumber(d)))
  return text(n) == date and n or nil
end

local MONTHS = { "January", "February", "March", "April", "May", "June", "July", "August", "September",
  "October", "November", "December" }
-- 0 for a Monday to 6 for a Sunday: 1970-01-01 was a Thursday.
local function weekday(n) return (n + 3) % 7 end
-- Day `n` as "8 Dec".
local function dayMonth(n)
  local _, m, d = parts(n)
  return d .. " " .. MONTHS[m]:sub(1, 3)
end

local now = os.date("*t")
local today = number(now.year, now.month, now.day)
-- The seconds to the next midnight, when today's marks clear: at least a minute.
local function untilMidnight()
  return math.max(60, os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 }) - os.time())
end

-- An id that no habit had before.
local function newId()
  local id = math.tointeger(tonumber(store.get("next"))) or 1
  store.set("next", tostring(id + 1))
  return id
end

-- A habit is { id, name, from, marks, best }. The id stays with it, so a tap on a card or a page drawn
-- before another change still finds the right one. `from` is its first day, and `marks` a digit a day
-- from that one on, 1 for a day done and 0 for one not, up to the last day done. `best` is a longest
-- streak from before 2.0 whose days weren't kept; most habits have none.
local function has(h, n)
  return n >= h.from and h.marks:sub(n - h.from + 1, n - h.from + 1) == "1"
end
-- Marks day `n` done or not. A day done before the habit's first makes it the first. Clearing the first
-- day makes the next day done the first, or today: a day set far back by mistake and cleared again
-- leaves no missed days behind.
local function mark(h, n, done)
  if has(h, n) == done then return false end
  if n < h.from then h.from, h.marks = n, ("0"):rep(h.from - n) .. h.marks end
  local at = n - h.from + 1
  local before = h.marks:sub(1, at - 1)
  h.marks = (before .. ("0"):rep(at - 1 - #before) .. (done and "1" or "0") .. h.marks:sub(at + 1)):gsub("0+$", "")
  if not done and at == 1 then
    local first = h.marks:find("1", 1, true)
    if first then
      h.from, h.marks = h.from + first - 1, h.marks:sub(first)
    else
      h.from = today
    end
  end
  return true
end
-- How many of the days from `a` to `b` were done.
local function count(h, a, b)
  if b < h.from then return 0 end
  local _, n = h.marks:sub(math.max(a, h.from) - h.from + 1, b - h.from + 1):gsub("1", "")
  return n
end

-- A mark on tomorrow's day (after a flight west over midnight) counts as today's: the streak that it
-- ends has today in it. One further ahead, from a phone whose date was wrong, doesn't.
local function isDone(h) return has(h, today) or has(h, today + 1) end

-- The streak: the days in a row, up to today. While today is still open, it counts up to yesterday. A
-- day missed before that ends it.
local function streak(h)
  local last = has(h, today + 1) and today + 1 or has(h, today) and today or today - 1
  local n = 0
  while has(h, last - n) do n = n + 1 end
  return n
end

-- The most days in a row, of all that are kept, or the longest from before 2.0.
local function longest(h)
  local best = h.best or 0
  for run in h.marks:gmatch("1+") do best = math.max(best, #run) end
  return best
end

local function save(list)
  local out = {}
  for i, h in ipairs(list) do
    out[i] = { id = h.id, name = h.name, from = text(h.from), marks = h.marks, best = h.best }
  end
  store.set("habits", #out > 0 and json.encode(out) or nil)
end

-- A habit as 1.7 and older kept it: { id, name, last, run, days, best }. `last` is the last day done and
-- `run` the days in a row up to it, all of them done, however long ago they began. `days` are the days
-- done in the last 60 (1.0 kept none), and `best` the longest streak that had ended. So its days are
-- those of `days` and of the run together.
local function older(h)
  local habit = { id = h.id, name = h.name, from = today, marks = "" }
  local done, first, last = {}, nil, nil
  local function add(n)
    done[n] = true
    first, last = math.min(first or n, n), math.max(last or n, n)
  end
  for _, d in ipairs(type(h.days) == "table" and h.days or {}) do
    local n = dayOf(d)
    if n then add(n) end
  end
  local ends = dayOf(h.last)
  if ends then
    for back = 0, math.max(1, math.floor(tonumber(h.run) or 0)) - 1 do add(ends - back) end
  end
  if first then
    local digits = {}
    for n = first, last do digits[#digits + 1] = done[n] and "1" or "0" end
    habit.from, habit.marks = first, table.concat(digits)
  end
  local best = math.floor(tonumber(h.best) or 0)
  if best > longest(habit) then habit.best = best end
  return habit
end

-- The habits, in the order they were added. Those from an older version are saved in the new form at
-- once; one saved up to 1.5 has no id, and gets one here.
local function load()
  local ok, list = pcall(json.decode, store.get("habits") or "[]")
  if not ok or type(list) ~= "table" then return {} end
  local kept, changed = {}, false
  for _, h in ipairs(list) do
    if type(h) == "table" and type(h.name) == "string" then
      h.id = math.tointeger(tonumber(h.id))
      if not h.id then h.id, changed = newId(), true end
      local from = dayOf(h.from)
      if from and type(h.marks) == "string" then
        kept[#kept + 1] = { id = h.id, name = h.name, from = from, marks = h.marks, best = tonumber(h.best) }
      else
        kept[#kept + 1], changed = older(h), true
      end
    end
  end
  if changed then save(kept) end
  return kept
end

local function days(n) return n == 1 and "1 day" or (n .. " days") end
local function trim(s) return ((s or ""):gsub("^%s+", ""):gsub("%s+$", "")) end
-- [s] cut to [n] characters with "…", never in the middle of a letter.
local function cut(s, n)
  if (utf8.len(s) or #s) <= n then return s end
  local at = utf8.len(s) and utf8.offset(s, n) or n
  return s:sub(1, at - 1) .. "…"
end

local list = load()

local function doneToday()
  local n = 0
  for _, h in ipairs(list) do if isDone(h) then n = n + 1 end end
  return n
end
-- What a tap on a habit does: marks today done, or takes the mark away. By its id ("done @2").
local function toggle(h)
  return isDone(h) and { args = "undo @" .. h.id, label = "Undo" } or { args = "done @" .. h.id, label = "Done today" }
end
-- A menu's entry that opens a habit's month, and a tap that does.
local function openMonth(h, label) return { label = label, args = "month @" .. h.id, page = "plugin" } end

-- A change on another card, or typed, fills only that card or the first one. So a card's content is old
-- after 15 minutes, and at midnight at the latest: the widgets page then runs it as it shows the card.
local function cardLife() return math.min(900, untilMidnight()) end

-- The widget as a checklist: a row for each habit, with its checkbox, and its streak at the end. A tap
-- elsewhere on the card opens the page.
local function fillChecklist()
  local rows, done = {}, doneToday()
  for i, h in ipairs(list) do
    rows[i] = { title = h.name, trailing = days(streak(h)), done = isDone(h), tap = toggle(h), menu = { openMonth(h, "Month") } }
  end
  widget.show{
    title = #list > 0 and ("Today · " .. done .. " of " .. #list) or "Today",
    icon = "check",
    color = (#list > 0 and done == #list) and "good" or nil,
    items = rows,
    empty = "No habits yet. Tap to add one",
    tap = { args = "days", page = "plugin", label = "Open the habits" },
    staleAfter = cardLife(),
  }
end

-- The widget as one habit: the streak large, over a dot for each day since its first, the oldest first.
-- Kolahal lays the dots out as a calendar, with today's dot larger: a day done is a filled dot, and a
-- day missed a ring.
local function fillHabit(h)
  local points, done, n = {}, isDone(h), streak(h)
  for d = math.max(today - DOTS + 1, math.min(h.from, today)), today do points[#points + 1] = has(h, d) and 1 or 0 end
  local tap = toggle(h)
  widget.show{
    -- The label is the habit's name: two widgets with two habits are told apart by it.
    kind = "chart", style = "dots", title = "Habits", icon = "check",
    value = days(n), label = h.name,
    summary = h.name .. ", " .. days(n) .. " in a row" .. (done and ", done today" or ""),
    points = points,
    color = done and "good" or nil,
    note = done and "Done today" or nil,
    tap = tap,
    menu = { { label = tap.label, args = tap.args }, openMonth(h, "Month"), { label = "All habits", args = "days", page = "plugin" } },
    staleAfter = cardLife(),
  }
end

-- Fills the widget this run is for, as its own show option says. A name that no habit has (it was
-- removed, or is spelled another way) says so.
local function fillWidget()
  if not widget then return end
  local show = trim(options.show)
  if show == "" or show:lower() == "checklist" or #list == 0 then return fillChecklist() end
  for _, h in ipairs(list) do if h.name == show then return fillHabit(h) end end
  for _, h in ipairs(list) do if h.name:lower() == show:lower() then return fillHabit(h) end end
  widget.show{
    title = "Habits", icon = "check", items = {},
    empty = "No habit named " .. cut(show, 20) .. ". Change it in Settings",
    tap = { args = "days", page = "plugin", label = "Open the habits" },
    staleAfter = cardLife(),
  }
end

-- The page's two views. Today: the checklist, and a bar for each of the last 30 days with how many
-- habits were done. Months: the way to each habit's month. It is old at midnight, when the checkboxes
-- clear. A page is 64 KB at most, so the form leaves a name that is there already to the run that adds it.
local function pageOf(view)
  local rows, months = {}, {}
  if #list == 0 then view = "days" end
  for i, h in ipairs(list) do
    rows[i] = {
      title = h.name, done = isDone(h), trailing = days(streak(h)), tap = toggle(h),
      menu = {
        openMonth(h, "Month"),
        { label = "Remove", args = "rm @" .. h.id, danger = true, form = { title = "Remove " .. cut(h.name, 30) .. "?", button = "Remove" } },
      },
    }
    months[i] = {
      title = h.name, tap = openMonth(h, "Open the month"),
      detail = count(h, today - SHOWN + 1, today) .. " of the last " .. SHOWN .. " days, longest " .. days(longest(h)),
    }
  end
  local cards = { { kind = "list", items = view == "months" and months or rows, empty = "No habits yet. Tap Add habit to add one" } }
  if view == "days" and #list > 1 then
    local points, labels, texts, all = {}, {}, {}, 0
    for d = today - SHOWN + 1, today do
      local n = 0
      for _, h in ipairs(list) do if has(h, d) then n = n + 1 end end
      points[#points + 1] = n
      labels[#labels + 1] = d == today and "Today" or dayMonth(d)
      texts[#texts + 1] = n .. " of " .. #list
      if n == #list then all = all + 1 end
    end
    cards[2] = {
      kind = "chart", title = "The last " .. SHOWN .. " days", size = "4x2", style = "bars",
      points = points, labels = labels, texts = texts, min = 0, max = #list,
      label = "Habits done a day",
      goal = { value = #list, label = "All" },
      zones = { { from = #list, color = "good" } },
      summary = "All " .. #list .. " done on " .. all .. " of the last " .. SHOWN .. " days",
    }
  end
  return {
    title = "Habits",
    subtitle = #list > 0 and (doneToday() .. " of " .. #list .. " done today") or nil,
    views = #list > 0 and {
      { label = "Today", args = "days", on = view == "days" },
      { label = "Months", args = "months", on = view == "months" },
    } or nil,
    cards = cards,
    refresh = { args = view },
    staleAfter = untilMidnight(),
    buttons = { {
      label = "Add habit", icon = "add", args = "add",
      form = { title = "Add habit", fields = { { name = "name", kind = "text", label = "Habit", hint = "Floss", max = 80 } } },
    } },
  }
end

-- A month of a habit: its first day, its length, and the days of it that count (from the habit's first
-- up to today) with how many were done; and the months before and after it, nil where there is nothing
-- to see: before the habit's first month, and after this one.
local function monthOf(h, y, m)
  local function name(year, month) return string.format("%04d-%02d", year, month) end
  local ny, nm = y, m + 1
  if nm > 12 then ny, nm = y + 1, 1 end
  local py, pm = y, m - 1
  if pm < 1 then py, pm = y - 1, 12 end
  local mo = { id = name(y, m), name = MONTHS[m], title = MONTHS[m] .. " " .. y, first = number(y, m, 1), last = number(ny, nm, 1) - 1 }
  mo.from, mo.to = math.max(mo.first, math.min(h.from, today)), math.min(mo.last, today)
  mo.counted = math.max(0, mo.to - mo.from + 1)
  mo.done = mo.counted > 0 and count(h, mo.from, mo.to) or 0
  mo.this = today >= mo.first and today <= mo.last
  if mo.first > math.min(h.from, today) then mo.before = { id = name(py, pm), name = MONTHS[pm] } end
  if mo.last < today then mo.after = { id = name(ny, nm), name = MONTHS[nm] } end
  return mo
end

-- A habit's month as a page: a dot a day, filled for a day done, and the streaks, whose tap on this
-- month marks today done or takes the mark away. A habit with no day done yet is one line that names
-- the button that marks one. Returns false where no page can open.
local function showMonth(h, mo)
  local cards, figure = {}, ", " .. mo.done .. " of " .. days(mo.counted) .. " done"
  if not h.marks:find("1", 1, true) then
    cards[1], figure = { kind = "list", items = {}, empty = "No days done yet. Tap Set a day to mark one" }, ""
  else
    if mo.counted > 0 then
      local points = {}
      for d = mo.from, mo.to do points[#points + 1] = has(h, d) and 1 or 0 end
      cards[1] = {
        kind = "chart", size = "4x4", style = "dots", points = points, min = 0, max = 1, last = text(mo.to),
        summary = "Done on " .. mo.done .. " of " .. days(mo.counted) .. " of " .. mo.name .. ".",
      }
    else
      cards[1], figure = { kind = "list", items = {}, empty = "Nothing in " .. mo.name .. ": the first day is " .. dayMonth(h.from) }, ""
    end
    -- Only this month's page marks today, so only there the label says how.
    local done, tap = isDone(h), toggle(h)
    cards[2] = {
      kind = "stat", size = "4x1", value = days(streak(h)),
      label = not mo.this and "Current streak" or done and "Current streak, done today" or "Current streak, tap when done today",
      color = done and "good" or nil,
      more = { { value = days(longest(h)), label = "longest" } },
      tap = mo.this and { args = tap.args .. " " .. mo.id, label = tap.label } or nil,
    }
  end
  local args = "month @" .. h.id .. " "
  return page.show{
    title = h.name,
    subtitle = mo.title .. figure,
    cards = cards,
    previous = mo.before and { label = mo.before.name, args = args .. mo.before.id } or nil,
    ["next"] = mo.after and { label = mo.after.name, args = args .. mo.after.id } or nil,
    refresh = { args = args .. mo.id },
    staleAfter = untilMidnight(),
    buttons = { {
      label = "Set a day", icon = "edit_calendar", args = "set @" .. h.id,
      form = {
        title = "Set a day",
        fields = {
          { name = "day", kind = "date", label = "Date", value = "today", min = EARLIEST, max = "today" },
          { name = "state", kind = "choice", label = "Done", value = "done",
            choices = { { value = "done", label = "Done" }, { value = "clear", label = "Not done" } } },
        },
      },
    } },
  }
end

-- The month in the log, where no page opens: a grid with a ✓ for a day done, a dot for a day not, and
-- nothing for a day before the habit's first or still to come, nor a row for a week of such days. Brackets take the spaces around today.
-- The terminal font (mono) keeps the columns in line.
local function logMonth(h, mo)
  if mo.counted == 0 then
    return log("Nothing of " .. h.name .. " in " .. mo.title, "Its first day is " .. dayMonth(h.from) .. " " .. (parts(h.from)))
  end
  local cells = {}
  for _ = 1, weekday(mo.first) do cells[#cells + 1] = { text = " " } end
  for d = mo.first, mo.last do
    local counts = d >= mo.from and d <= mo.to
    cells[#cells + 1] = {
      text = (not counts and " ") or (has(h, d) and fmt.color("good", "✓")) or fmt.color("muted", "·"),
      today = d == today, counts = counts,
    }
  end
  local grid = { " M T W T F S S" }
  for i = 1, #cells, 7 do
    local row, wasToday, shown = {}, false, false
    for j = i, math.min(i + 6, #cells) do
      local c = cells[j]
      row[#row + 1] = (c.today and "[") or (wasToday and "]") or " "
      row[#row + 1] = c.text
      wasToday, shown = c.today, shown or c.counts
    end
    if wasToday then row[#row + 1] = "]" end
    if shown then grid[#grid + 1] = (table.concat(row):gsub(" +$", "")) end
  end
  local actions, args = {}, "month @" .. h.id .. " "
  if mo.before then actions[#actions + 1] = { label = "‹ " .. mo.before.name, args = args .. mo.before.id } end
  if mo.after then actions[#actions + 1] = { label = mo.after.name .. " ›", args = args .. mo.after.id } end
  log(h.name .. " in " .. mo.title, table.concat(grid, "\n"), { mono = "1" })
  log(mo.done .. " of " .. days(mo.counted) .. " done", "Streak " .. streak(h) .. ", longest " .. longest(h),
    #actions > 0 and { actions = actions } or nil)
end

-- The list in the log: a row for each habit, its number the one rm, done, undo, month and set take.
local function logList()
  if #list == 0 then
    return log("No habits yet", "'habits add Floss' adds one", { copy = "habits add Floss" })
  end
  local rows = { { "#", "Habit", "Today", "Streak" } }
  for i, h in ipairs(list) do
    rows[#rows + 1] = {
      tostring(i), h.name, isDone(h) and fmt.color("good", "✓") or fmt.color("muted", "·"), days(streak(h)),
    }
  end
  log("Habits: " .. doneToday() .. " of " .. #list .. " done today", fmt.table(rows, { header = true, align = "rllr" }))
end

-- The page or, where none opens, what it shows in the log.
local function openPage(view)
  local p = pageOf(view or "days")
  if not page.show(p) then page.log(p) end
end

-- After a change from the page: the page again.
local function again()
  if fromPage then openPage() end
end

local function usage()
  log(fmt.color("muted", "Usage: habits [add|rm|done|undo|month|set|days|months]"),
    "habits add <name>\nhabits rm|done|undo <n>\nhabits month <n> [YYYY-MM]\nhabits set <n> <YYYY-MM-DD> <done|clear>")
end

-- The habit that `who` names, and its place in the list: that place, as a person types it, or "@" and
-- its id, as a tap sends it. Nil after saying in the log that there is none (a tap on a card or the page
-- says nothing).
local function numbered(who)
  local id = tonumber(who:match("^@(%d+)$"))
  for i, h in ipairs(list) do if h.id == id then return h, i end end
  local n = tonumber(who)
  if n and list[n] then return list[n], n end
  if inLog and id then
    log("No longer in the list")
  elseif inLog then
    log("No habit #" .. (who ~= "" and who or "?"), "'habits' lists them", { copy = "habits" })
  end
  return nil
end

-- The habit's month, on the page or, where none opens, in the log.
local function openOrLog(h, y, m)
  local mo = monthOf(h, y, m)
  if not showMonth(h, mo) then logMonth(h, mo) end
end

local cmd, rest = (argline or ""):match("^%s*(%S*)%s*(.-)%s*$")

if cmd == "days" or cmd == "months" then
  fillWidget()
  return openPage(cmd)
end

if cmd == "add" then
  local name = trim(values.name or rest)
  if name == "" then return usage() end
  if #list >= MAX then
    if event and event.values then return form.error("There are " .. MAX .. " habits already: a page shows " .. MAX .. " at most") end
    return log("There are " .. MAX .. " habits already", "A page shows " .. MAX .. " at most\n'habits rm <n>' removes one")
  end
  for i, h in ipairs(list) do
    if h.name:lower() == name:lower() then
      if event and event.values then return form.error("Already in the list", "name") end
      return log(h.name .. " is already #" .. i)
    end
  end
  list[#list + 1] = { id = newId(), name = name, from = today, marks = "" }
  save(list)
  fillWidget()
  if fromPage then return again() end
  local n = #list
  return log("Added " .. name .. " as #" .. n, "'habits done " .. n .. "' marks it done today", { copy = "habits done " .. n })
end

if cmd == "rm" then
  local h, n = numbered(rest)
  if not h then return again() end
  table.remove(list, n)
  save(list)
  fillWidget()
  if fromPage then return again() end
  local was = streak(h)
  return log("Removed " .. h.name, was > 0 and ("Its streak was " .. days(was)) or nil)
end

if cmd == "done" or cmd == "undo" then
  -- The streak on a month's page adds that month, which shows again.
  local who, y, m = rest:match("^(%S+)%s+(%d%d%d%d)%-(%d%d)$")
  local h = numbered(who or rest)
  if h then
    local changed = isDone(h) ~= (cmd == "done")
    if changed and cmd == "done" then
      mark(h, today, true)
    elseif changed then
      mark(h, today + 1, false)
      mark(h, today, false)
    end
    if changed then save(list) end
    fillWidget()
    if fromPage and y then return openOrLog(h, math.tointeger(tonumber(y)), math.tointeger(tonumber(m))) end
    -- A tap logs nothing: the card, or the page, shows the change.
    if started ~= nil then return again() end
    if cmd == "done" then
      if not changed then return log(h.name .. " is already done today") end
      return log(h.name .. " done today", days(streak(h)) .. " in a row")
    end
    if not changed then return log(h.name .. " isn't done today") end
    return log("Took today's mark from " .. h.name)
  end
  -- A tap on a row that is gone (the list changed since the card was drawn) shows the list as it is.
  fillWidget()
  return again()
end

if cmd == "month" then
  local who, month = rest:match("^(%S*)%s*(%S*)$")
  local h = numbered(who or rest)
  fillWidget()
  if not h then
    -- A tap on a habit that is gone: the page of those there are.
    if not inLog then openPage() end
    return
  end
  local y, m = now.year, now.month
  if month ~= "" then
    local first = dayOf(month .. "-01")
    if not first then
      return log(fmt.color("muted", "Usage: habits month <n> [YYYY-MM]"), "Such as 'habits month 1 " .. text(today):sub(1, 7) .. "'")
    end
    y, m = parts(first)
    if first > today then return log("No days of " .. MONTHS[m] .. " " .. y .. " yet") end
  end
  return openOrLog(h, y, m)
end

-- The page's Set a day, whose form gives the day and whether it was done, or typed. The page then shows
-- that day's month.
if cmd == "set" then
  local who, date, state = rest:match("^(%S*)%s*(%S*)%s*(%S*)$")
  local h = numbered(who or rest)
  if not h then return again() end
  local n = dayOf(values.day or date)
  state = values.state or state
  if not n then return form.error("Not a day: such as " .. text(today - 1), "day") end
  if n > today then return form.error("Not after today", "day") end
  if n < dayOf(EARLIEST) then return form.error("Not before " .. EARLIEST, "day") end
  if state ~= "done" and state ~= "clear" then return form.error("Pick done or clear", "state") end
  if mark(h, n, state == "done") then save(list) end
  fillWidget()
  local y, m = parts(n)
  if inLog then
    return log(h.name .. " on " .. dayMonth(n) .. " " .. y .. ": " .. (state == "done" and "done" or "not done"),
      "Streak " .. days(streak(h)) .. ", longest " .. days(longest(h)))
  end
  return openOrLog(h, y, m)
end

if cmd ~= "" then return usage() end

-- No words: the list. A run for the widgets page fills the widget and logs nothing.
fillWidget()
if started == nil then logList() end
