-- countdown.lua — days until (or since) dates, and to the next birthday or anniversary. No network.
-- @command
-- @desc Days until a date, or the next birthday or anniversary: countdown YYYY-MM-DD | add [yearly] YYYY-MM-DD label | rm N | list
-- @usage [<YYYY-MM-DD>|add [yearly] <YYYY-MM-DD> <label>|rm <n>|list]
-- @title Countdowns
-- @icon calendar
-- @author Kolahal
-- @version 1.9
-- @requires 0.5.38
-- @widget countdown 2x1
-- @page list
-- @at 00:05
--
-- Usage:
--   countdown 2026-12-25                          days until a date
--   countdown add 2026-12-25 Christmas            save a countdown
--   countdown add yearly 2001-06-15 Wedding anniversary
--                                                 one every year: to the next 15 June, and which one
--                                                 it is (25th)
--   countdown add 06-15 Mum's birthday            a date without a year comes every year too
--   countdown                                     the saved countdowns in the log, soonest first
--   countdown list                                the same
--   gui countdown                                 a page of the saved countdowns
--   countdown rm 2                                delete saved countdown #2
--
-- On a timer (e.g. daily) it sets the nearest upcoming countdown as its status line. Its widget,
-- once you placed it on the widgets page, counts the days to that one; a tap opens the page.
--
-- The page lists every saved countdown, those to come and the past ones, each with its day and the
-- days to it or since it, and says which comes next. A long-press on a row removes it, and Add
-- saves one (a name, a date and Every year). A typed command writes to the log: countdown writes
-- the list there.

local DAY = 86400
-- What started this run: the page's rows and buttons ("page"), a tap on the card ("action"), the
-- widgets page ("widget"), the timer ("at"), or you (nil). A change on the page shows on the page.
local started = event and event.name
local values = event and event.values

local function isLeap(y) return (y % 4 == 0 and y % 100 ~= 0) or y % 400 == 0 end

-- A day at local noon (noon avoids DST edge cases). 29 February, in a year without one, is the 28th.
local function noon(y, m, d)
  if m == 2 and d == 29 and not isLeap(y) then d = 28 end
  return os.time({ year = y, month = m, day = d, hour = 12 })
end

-- "YYYY-MM-DD", or "MM-DD" for a date that comes every year: { year (nil without one), month, day }.
-- Nil when it isn't a date.
local function parseDate(s)
  local y, m, d = (s or ""):match("^(%d%d%d%d)-(%d%d?)-(%d%d?)$")
  if not y then m, d = (s or ""):match("^(%d%d?)-(%d%d?)$") end
  if not m then return nil end
  y, m, d = tonumber(y), tonumber(m), tonumber(d)
  -- os.time normalises 2026-02-31 to March; reject such dates. Without a year, 2000 (a leap year) lets 02-29 through.
  local back = os.date("*t", os.time({ year = y or 2000, month = m, day = d, hour = 12 }))
  if back.month ~= m or back.day ~= d then return nil end
  return { year = y, month = m, day = d }
end

local function today()
  local now = os.date("*t")
  return os.time({ year = now.year, month = now.month, day = now.day, hour = 12 })
end

local function daysUntil(t)
  return math.floor(os.difftime(t, today()) / DAY + 0.5)
end

-- When [date] comes: a one-time date is that day. One that comes every year ([yearly], or a date with
-- no year) is its next day, today or later; never before its first, for a first anniversary to come.
local function nextTime(date, yearly)
  if date.year and not yearly then return noon(date.year, date.month, date.day) end
  local y = os.date("*t").year
  if date.year and date.year > y then y = date.year end
  local t = noon(y, date.month, date.day)
  if daysUntil(t) < 0 then t = noon(y + 1, date.month, date.day) end
  return t
end

-- 1st, 2nd, 3rd, 4th, 11th, 12th, 13th, 21st, 112th.
local function ordinal(n)
  local suffix = "th"
  if n % 100 < 11 or n % 100 > 13 then
    suffix = ({ "st", "nd", "rd" })[n % 10] or "th"
  end
  return n .. suffix
end

-- The name to show: for one that comes every year from a known year, which one is next ("25th").
local function title(label, date, yearly, t)
  if not (yearly and date.year) then return label end
  local n = tonumber(os.date("%Y", t)) - date.year
  return n >= 1 and (label .. " · " .. ordinal(n)) or label
end

-- "today", "in 62 days", "3 days ago".
local function when(days)
  if days == 0 then return "today" end
  if days == 1 then return "tomorrow" end
  if days == -1 then return "yesterday" end
  if days > 0 then return "in " .. days .. " days" end
  return (-days) .. " days ago"
end

local function describe(days, label) return label .. ": " .. when(days) end

-- [text] colored by how near it is: past ones muted, today's in the good color, this week's in
-- the warning one, later ones as they are.
local function tint(days, text)
  if days < 0 then return fmt.color("muted", text) end
  if days == 0 then return fmt.color("good", text) end
  if days <= 7 then return fmt.color("warn", text) end
  return text
end

-- The date as it reads on a calendar: "25 Dec", with the year when it isn't this one.
local function dayMonth(t)
  local text = tonumber(os.date("%d", t)) .. " " .. os.date("%b", t)
  if os.date("%Y", t) ~= os.date("%Y") then text = text .. " " .. os.date("%Y", t) end
  return text
end

-- The date in words, for the widget: "To 20 December", with the year when it isn't this one.
local function toDay(t)
  -- With its year the month is short, so the text has room beside the number on a 2x1 card.
  local thisYear = os.date("%Y", t) == os.date("%Y")
  return "To " .. tonumber(os.date("%d", t)) .. os.date(thisYear and " %B" or " %b %Y", t)
end

-- Big numbers (Kolahal 0.4.16's fmt.stats): the days, large and colored by how near they are,
-- with what they count under them ([what]: "to go" by default, or "to Christmas"), then the date
-- with its weekday, smaller.
local function big(days, t, what)
  local count, under
  if days == 0 then
    count, under = "Today", what and what:gsub("^to ", "") or ""
  elseif days > 0 then
    count, under = tostring(days), (days == 1 and "day " or "days ") .. (what or "to go")
  else
    count, under = tostring(-days), (days == -1 and "day ago" or "days ago")
  end
  return fmt.stats({ { tint(days, count), under }, { dayMonth(t), os.date("%A", t) } })
end

-- One countdown: its name as the title, colored by how near it is, the big numbers under it, and
-- [after] (a note such as "Saved") under them.
local function show(label, t, after)
  local days = daysUntil(t)
  log(tint(days, label), big(days, t) .. (after and ("\n" .. after) or ""))
end

local function usage() log(fmt.color("muted", "Usage: countdown YYYY-MM-DD | add [yearly] YYYY-MM-DD label | rm N")) end

local function save(list)
  store.set("items", json.encode(list))
end

-- An id that no countdown had before.
local function newId()
  local id = tonumber(store.get("next")) or 1
  store.set("next", tostring(id + 1))
  return id
end

-- The saved countdowns: { id, date, label, yearly, added }. The id stays with a countdown, so Remove
-- on a page opened before another change still finds the right one. One saved up to 1.6 has none,
-- and gets one here.
local function load()
  local raw = store.get("items")
  if not raw then return {} end
  local ok, list = pcall(json.decode, raw)
  if not ok or type(list) ~= "table" then return {} end
  local given = false
  for _, item in ipairs(list) do
    if not item.id then item.id, given = newId(), true end
  end
  if given then save(list) end
  return list
end

-- The place in [list] that a word names: from 1, as a person types it, or "@" and an id, as the
-- page's rows send it. Nil when there is none.
local function placeOf(list, word)
  local id = word:match("^@(%d+)$")
  if not id then
    local n = tonumber(word)
    return n and list[n] and n
  end
  for i, item in ipairs(list) do if item.id == tonumber(id) then return i end end
  return nil
end

-- When a saved item comes next (0 for one that isn't a date).
local function itemTime(item)
  local date = parseDate(item.date)
  return date and nextTime(date, item.yearly) or 0
end

-- Saved items sorted by when they come: by the day, as 2026-11-5 sorts after 2026-11-20 as text,
-- and a yearly one by its next day. Two on the same day go by name, then by date, so every run
-- sorts them the same way and "rm N" removes the row that showed number N.
local function sorted(list)
  table.sort(list, function(a, b)
    local ta, tb = itemTime(a), itemTime(b)
    if ta ~= tb then return ta < tb end
    if a.label ~= b.label then return tostring(a.label) < tostring(b.label) end
    if a.date ~= b.date then return tostring(a.date) < tostring(b.date) end
    return not a.yearly and b.yearly == true
  end)
  return list
end

-- The date column: a one-time date as typed; a yearly one as "every 15 Jun".
local function dateText(item, date)
  if not (item.yearly or not date.year) then return item.date end
  return "every " .. date.day .. " " .. os.date("%b", noon(2000, date.month, date.day))
end

-- Midnight at the start of the day of [t].
local function dayStart(t)
  local d = os.date("*t", t)
  return os.time({ year = d.year, month = d.month, day = d.day, hour = 0 })
end

-- Where the wait for [item] started, for the bar under its widget: a yearly one's last day (a
-- year before its next), a one-time one's day it was saved. Nil when that isn't known (saved
-- before this was kept) or isn't before [to]: then the widget has no bar.
local function waitStart(item, date, yearly, t, to)
  local from
  if yearly then
    local d = os.date("*t", t)
    from = dayStart(noon(d.year - 1, date.month, date.day))
  elseif item.added then
    from = dayStart(item.added)
  end
  if from and from < to then return from end
  return nil
end

-- Its widget counts to the nearest saved date that is still to come. Kolahal counts the days
-- itself, to the start of that day, so this plugin only runs again to move on to the next date.
-- With no date to come, it asks for one. A tap opens the page of the whole list, where Add saves one.
local function fillWidget(list)
  if not widget then return end
  local nearestTime, nearestName, nearestItem, nearestDate, nearestYearly
  for _, item in ipairs(list) do
    local date = parseDate(item.date)
    if date then
      local yearly = item.yearly or not date.year
      local t = nextTime(date, yearly)
      if daysUntil(t) >= 0 and (nearestTime == nil or t < nearestTime) then
        nearestTime, nearestName = t, title(item.label, date, yearly, t)
        nearestItem, nearestDate, nearestYearly = item, date, yearly
      end
    end
  end
  local tap = { args = "list", page = "plugin", label = "Open the list" }
  if not nearestTime then
    return widget.show{ kind = "stat", title = "Countdowns", icon = "calendar", value = "–",
      label = "Tap to add a date", tap = tap }
  end
  local to = dayStart(nearestTime)
  widget.show{
    title = nearestName, icon = "calendar", label = toDay(nearestTime), style = "days", reached = "Today",
    to = to, from = waitStart(nearestItem, nearestDate, nearestYearly, nearestTime, to),
    tap = tap,
  }
end

-- The nearest date to come as the status line, or none. Every change of the list calls it, so a
-- countdown you removed doesn't stay at the top of home until the next day.
local function pinNearest(list)
  local time, text
  for _, item in ipairs(list) do
    local date = parseDate(item.date)
    if date then
      local yearly = item.yearly or not date.year
      local t = nextTime(date, yearly)
      local days = daysUntil(t)
      if days >= 0 and (time == nil or t < time) then
        time, text = t, describe(days, title(item.label, date, yearly, t))
      end
    end
  end
  status(text)
end

-- [s] cut to [n] characters with "…", never in the middle of a letter.
local function short(s, n)
  if (utf8.len(s) or #s) <= n then return s end
  local at = utf8.len(s) and utf8.offset(s, n) or n
  return s:sub(1, at - 1) .. "…"
end

-- One countdown's place on the page: its next time, its days, its name and its date in words.
local function standing(item)
  local date = parseDate(item.date)
  if not date then return nil end
  local yearly = item.yearly or not date.year
  local t = nextTime(date, yearly)
  return { t = t, days = daysUntil(t), name = title(item.label, date, yearly, t), date = date, yearly = yearly }
end

-- The seconds to the next midnight, when every count of days moves on: at least a minute.
local function untilMidnight()
  local now = os.date("*t")
  return math.max(60, os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 }) - os.time())
end

-- The page: every saved countdown in two lists, those to come (the nearest first) and the past
-- ones (the latest first), with the nearest to come in the line under the title. A long-press on a
-- row removes it; Add saves one. The page is old at midnight, when every count moves on. Returns
-- false where no page can open.
local function showPage(list)
  local coming, past = {}, {}
  for _, item in ipairs(list) do
    local s = standing(item)
    if s then
      s.item = item
      if s.days >= 0 then coming[#coming + 1] = s else table.insert(past, 1, s) end
    end
  end
  -- A row: the name, its day ("Fri 25 Dec, every year"), and the days to it or since it. Today's
  -- says so on a chip.
  local function rowsOf(group)
    local rows = {}
    for _, s in ipairs(group) do
      local count = s.days == 0 and fmt.tag("good", "Today") or (s.days > 0 and (s.days .. (s.days == 1 and " day" or " days")))
        or ((-s.days) .. (s.days == -1 and " day ago" or " days ago"))
      local color = (s.days < 0 and "muted") or (s.days == 0 and "good") or (s.days <= 7 and "warn") or nil
      local where
      if s.days ~= 0 then where = fmt.day(s.t) .. (s.yearly and ", every year" or "") elseif s.yearly then where = "Every year" end
      rows[#rows + 1] = {
        title = s.name, detail = where, trailing = count, color = color, icon = s.yearly and "cake" or "calendar",
        menu = { {
          label = "Remove", args = "rm @" .. s.item.id, danger = true,
          form = { title = "Remove " .. short(s.item.label, 31) .. "?", button = "Remove" },
        } },
      }
    end
    return rows
  end
  local cards
  if #coming + #past == 0 then
    cards = { { kind = "list", items = {}, empty = "No countdowns yet. Tap Add to save one" } }
  else
    cards = { {
      kind = "list", title = "Coming", badge = #coming > 0 and tostring(#coming) or nil,
      items = rowsOf(coming), empty = "None to come. Tap Add to save one",
    } }
    if #past > 0 then cards[2] = { kind = "list", title = "Past", badge = tostring(#past), items = rowsOf(past) } end
  end
  local first = coming[1]
  return page.show{
    title = "Countdowns",
    subtitle = first and ("Next: " .. first.name .. ", " .. when(first.days)) or nil,
    cards = cards,
    refresh = { args = "list" },
    staleAfter = untilMidnight(),
    buttons = { {
      label = "Add", icon = "add", args = "add",
      form = { title = "Add a countdown", button = "Add", fields = {
        { name = "label", kind = "text", label = "Name", hint = "Christmas", max = 60 },
        { name = "date", kind = "date", label = "Date" },
        { name = "yearly", kind = "switch", label = "Every year" },
      } },
    } },
  }
end

local cmd, rest = (argline or ""):match("^%s*(%S*)%s*(.-)%s*$")

if cmd == "add" then
  local yearly = false
  local date, label
  if values then
    -- The page's Add: its form's name, date and Every year.
    date, label, yearly = values.date, values.label, values.yearly == true
  else
    local first, after = rest:match("^(%S+)%s*(.*)$")
    if first == "yearly" then yearly, rest = true, after end
    date, label = rest:match("^(%S+)%s*(.*)$")
  end
  local parsed = parseDate(date)
  if not parsed then
    if values then return form.error("Not a date", "date") end
    return usage()
  end
  -- A date without a year can only come every year.
  if not parsed.year then yearly = true end
  if label == nil or label == "" then label = date end
  local list = load()
  list[#list + 1] = { id = newId(), date = date, label = label, yearly = yearly or nil, added = os.time() }
  save(sorted(list))
  fillWidget(list)
  pinNearest(list)
  if started == "page" then return showPage(list) end
  local t = nextTime(parsed, yearly)
  local note = yearly and "Saved · every year · countdown lists them" or "Saved · countdown lists them"
  -- A date over a year ago is most likely a birthday or an anniversary: say how to have it every year.
  if not yearly and daysUntil(t) < -365 then note = note .. "\nEvery year instead: countdown add yearly " .. date .. " " .. label end
  return show(title(label, parsed, yearly, t), t, fmt.color("muted", note))
end

if cmd == "rm" then
  local list = sorted(load())
  local n = placeOf(list, rest)
  if not n then
    -- Removed since the page was opened: the page shows the list as it is.
    if started == "page" then return showPage(list) end
    if rest:match("^@") then return log("No longer in the list") end
    return log(fmt.color("muted", "No countdown #" .. (rest ~= "" and rest or "?") .. ": countdown lists them"))
  end
  local removed = table.remove(list, n)
  save(list)
  fillWidget(list)
  pinNearest(list)
  if started == "page" then return showPage(list) end
  return log("Removed " .. removed.label, removed.date .. (removed.yearly and " · every year" or ""))
end

if cmd ~= "" and cmd ~= "list" then
  -- A date without a year counts to its next day.
  local date = parseDate(cmd)
  if not date then return usage() end
  return show(rest ~= "" and rest or cmd, nextTime(date, false))
end

-- list (gui countdown, the card's tap): the page where one opens. Else, and with no arguments,
-- the saved countdowns in the log; and the nearest upcoming one as the status line. A run the
-- widgets page or the timer started fills the widget and logs nothing.
local noLog = started == "widget" or started == "at" or started == "every"
local list = sorted(load())
fillWidget(list)
pinNearest(list)
local asked = started == "page" or ((started == nil or started == "action") and cmd == "list")
local shown = asked and showPage(list)
if #list == 0 then
  if noLog or shown then return end
  return log(fmt.color("muted", "No countdowns yet: countdown add 2026-12-25 Christmas"))
end

-- One table: each countdown with its date and when it is, colored by how near (past ones muted).
-- The number is the one `countdown rm` takes.
local rows = { { "#", "Countdown", "Date", "When" } }
local nearestBig = nil
for i, item in ipairs(list) do
  local date = parseDate(item.date)
  if date then
    local yearly = item.yearly or not date.year
    local t = nextTime(date, yearly)
    local days = daysUntil(t)
    local name = title(item.label, date, yearly, t)
    local function quiet(text) return days < 0 and fmt.color("muted", text) or text end
    rows[#rows + 1] = { tostring(i), quiet(name), quiet(dateText(item, date)), tint(days, when(days)) }
    if days >= 0 and nearestBig == nil then
      nearestBig = big(days, t, "to " .. item.label)
    end
  end
end
-- The next one first, in big numbers, then the table.
if not noLog and not shown then
  log("Countdowns", (nearestBig and (nearestBig .. "\n") or "") .. fmt.table(rows, { header = true, align = "rllr" }))
end
