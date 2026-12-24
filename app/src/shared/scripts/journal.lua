-- journal.lua: one line about each day, with the earlier ones by month and the same day in earlier years. No network.
-- @command
-- @desc One line about each day: a widget that asks for today's, and a page of the earlier ones by month, with the same day a year ago. journal [<today's line>|month [YYYY-MM]|export]
-- @usage [<today's line>|month [YYYY-MM]|export]
-- @title One line a day
-- @icon edit_note
-- @author Kolahal
-- @version 1.0
-- @widget text 4x2
-- @page month
-- @uses files
-- @tags journal, diary, memory, writing
-- @requires 1.16.0
--
-- Usage:
--   journal Rain all day, soup    write today's line
--   journal                       today's line and the last few
--   journal month                 this month's lines in the log; journal month 2026-11 for another
--   journal export                save every line as journal.txt in the folder you picked for this plugin
--   gui journal                   the page
--
-- The widget asks for today's line until you wrote it: a tap opens a sheet for it. Then it shows the line,
-- and a tap opens the page. Its last words are your line from this day a year ago, when there is one.
--
-- The page shows a month, the newest day first, and the arrows or a swipe turn to the other months that have
-- lines. Write takes any day up to today, so a day you missed can be filled in. A tap on a line opens
-- its day, where Edit changes it, with the same day in other years under it. A long-press offers Edit and Delete,
-- which asks first.
--
-- The lines stay on the phone, in the plugin's own database. Settings, Backup, Export everything takes
-- them along. The files access is for the export alone: leave it off and everything else works.
-- journal.txt is plain text, a line a day, which any app can open and share.

local MAX = 200
-- A page is at most 64 KB as Kolahal keeps it, with each card as text in a text.
local PAGE_BYTES = 58000
local FILE = "journal.txt"

-- What started this run: a tap or a form on the card ("action"), the page ("page"), the widgets page ("widget"),
-- or you (nil).
local started = event and event.name
local values = event and event.values
local now = os.date("*t")

-- Noon keeps clear of the hour that a clock change adds or removes.
local function noon(day)
  local y, m, d = day:match("^(%d%d%d%d)%-(%d%d)%-(%d%d)$")
  return os.time({ year = tonumber(y), month = tonumber(m), day = tonumber(d), hour = 12 })
end
local function back(days) return os.date("%Y-%m-%d", os.time({ year = now.year, month = now.month, day = now.day - days, hour = 12 })) end
local today = back(0)
local thisMonth = today:sub(1, 7)
local function untilMidnight()
  return math.max(60, os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 }) - os.time())
end

local function clean(s) return ((s or ""):gsub("%s+", " "):gsub("^ ", ""):gsub(" $", "")) end
local function length(s) return utf8.len(s) or #s end
-- [s] cut to [n] characters with "…", never in the middle of a letter.
local function cut(s, n)
  if length(s) <= n then return s end
  return s:sub(1, (utf8.len(s) and utf8.offset(s, n) or n) - 1) .. "…"
end

-- "23 Dec", "Wed 23 Dec" and "Wed 23 Dec 2025".
local function short(day) return (os.date("%d %b", noon(day)):gsub("^0", "")) end
local function weekday(day) return os.date("%a ", noon(day)) .. short(day) end
local function full(day) return weekday(day) .. " " .. day:sub(1, 4) end
-- "December", with the year when it isn't this one.
local function monthName(month)
  local t = noon(month .. "-01")
  return os.date(month:sub(1, 4) == today:sub(1, 4) and "%B" or "%B %Y", t)
end
local function isDay(day)
  return day:match("^%d%d%d%d%-%d%d%-%d%d$") ~= nil and os.date("%Y-%m-%d", noon(day)) == day
end

-- ---- The lines ------------------------------------------------------------------------------------

if db.query("PRAGMA user_version")[1].user_version == 0 then
  db.transaction(function()
    db.exec("CREATE TABLE IF NOT EXISTS lines (day TEXT PRIMARY KEY, text TEXT NOT NULL)")
    db.exec("PRAGMA user_version = 1")
  end)
end

local function lineOf(day)
  local r = db.query("SELECT text FROM lines WHERE day = ?", { day })[1]
  return r and r.text
end
local function put(day, text) db.exec("INSERT OR REPLACE INTO lines (day, text) VALUES (?, ?)", { day, text }) end
-- The same day in the other years, the newest first: { day, text }.
local function otherYears(day)
  return db.query("SELECT day, text FROM lines WHERE substr(day, 6) = ? AND day <> ? ORDER BY day DESC LIMIT 30", { day:sub(6), day })
end
local function yearsAgo(day, from)
  local n = tonumber(from:sub(1, 4)) - tonumber(day:sub(1, 4))
  if n == 1 then return "A year ago" end
  if n > 1 then return n .. " years ago" end
  return day:sub(1, 4)
end

-- ---- Forms ----------------------------------------------------------------------------------------

local function lineField(text)
  return { name = "text", kind = "text", label = "The day in one line", max = MAX, value = text }
end
local function writeForm(day) return { title = weekday(day), fields = { lineField() } } end
local function editForm(day, text) return { title = full(day), fields = { lineField(text) } } end
local function deleteForm(day)
  return { title = "Delete the line of " .. short(day) .. "?", button = "Delete" }
end

-- ---- The card -------------------------------------------------------------------------------------

local function fillWidget()
  local text = lineOf(today)
  local past = otherYears(today)[1]
  local open = { label = "Open the journal", args = "month", page = "plugin" }
  -- The day is in the words of the tap: a sheet opened before midnight saves the day it names.
  local write = { label = "Write today's line", args = "write " .. today, form = writeForm(today) }
  widget.show{
    kind = "text", title = weekday(today), icon = "edit_note",
    text = text or "What will you remember of today?",
    caption = past and cut(yearsAgo(past.day, today) .. ": " .. past.text, 60) or nil,
    tap = text and open or write,
    button = not text and { icon = "edit", tap = write } or nil,
    menu = text and { { label = "Edit", args = "edit " .. today, form = editForm(today, text) } } or { open },
    staleAfter = untilMidnight(),
  }
end

-- ---- The pages ------------------------------------------------------------------------------------

-- [from] is the page the row is on, "month 2026-12" or "day 2026-12-23": a change shows it again. [plain]
-- leaves Edit, which holds the whole line, to the day's own page.
local function row(day, text, trailing, from, plain)
  local menu = { { label = "Delete", args = "delete " .. day .. " " .. from, danger = true, form = deleteForm(day) } }
  if not plain then table.insert(menu, 1, { label = "Edit", args = "edit " .. day .. " " .. from, form = editForm(day, text) }) end
  return {
    title = cut(text, 80), trailing = trailing, menu = menu,
    tap = { args = "day " .. day, page = "plugin", label = "Open " .. short(day) },
  }
end

-- The days of a month up to today.
local function daysIn(month)
  if month == thisMonth then return now.day end
  return tonumber(os.date("%d", os.time({ year = tonumber(month:sub(1, 4)), month = tonumber(month:sub(6)) + 1, day = 0, hour = 12 })))
end

local function monthPage(month, plain)
  local rows, cards = {}, {}
  for _, r in ipairs(db.query("SELECT day, text FROM lines WHERE substr(day, 1, 7) = ? ORDER BY day DESC", { month })) do
    rows[#rows + 1] = row(r.day, r.text, (os.date("%a %d", noon(r.day)):gsub(" 0", " ")), "month " .. month, plain)
  end
  if month == thisMonth then
    local past = {}
    for _, r in ipairs(otherYears(today)) do
      if #past < 5 then past[#past + 1] = row(r.day, r.text, yearsAgo(r.day, today), "month " .. month, plain) end
    end
    if #past > 0 then cards[1] = { kind = "list", title = "This day in other years", items = past } end
  end
  cards[#cards + 1] = {
    kind = "list", title = #cards > 0 and "This month" or nil, items = rows,
    empty = month == thisMonth and "Nothing written this month yet. Tap Write to start" or "Nothing written in " .. monthName(month),
  }
  -- The months with lines on either side; this month always has a way back to it.
  local before = db.query("SELECT max(substr(day, 1, 7)) AS month FROM lines WHERE day < ?", { month .. "-01" })[1].month
  local after = db.query("SELECT min(substr(day, 1, 7)) AS month FROM lines WHERE day > ?", { month .. "-31" })[1].month
  if not after and month < thisMonth then after = thisMonth end
  local day = { name = "day", kind = "date", label = "Day", max = "today", value = not lineOf(today) and "today" or nil }
  local desc = {
    title = "Journal",
    subtitle = os.date("%B %Y", noon(month .. "-01")) .. (#rows > 0 and ", " .. #rows .. " of " .. daysIn(month) .. " days" or ""),
    cards = cards,
    previous = before and { label = monthName(before), args = "month " .. before } or nil,
    next = after and { label = monthName(after), args = "month " .. after } or nil,
    refresh = { args = "month " .. month },
    staleAfter = untilMidnight(),
    buttons = { { label = "Write", icon = "edit", args = "write", form = { title = "Write a line", fields = { lineField(), day } } } },
  }
  if not plain and #json.encode(json.encode(desc)) > PAGE_BYTES then return monthPage(month, true) end
  return desc
end

local function dayPage(day, text, plain)
  local cards = { { kind = "text", text = text } }
  local others = {}
  for _, r in ipairs(otherYears(day)) do others[#others + 1] = row(r.day, r.text, r.day:sub(1, 4), "day " .. day, plain) end
  if #others > 0 then cards[2] = { kind = "list", title = "This day in other years", items = others } end
  local desc = {
    title = weekday(day),
    subtitle = day:sub(1, 4),
    cards = cards,
    refresh = { args = "day " .. day },
    staleAfter = 604800,
    buttons = { { label = "Edit", icon = "edit", args = "edit " .. day .. " day " .. day, form = editForm(day, text) } },
  }
  if not plain and #json.encode(json.encode(desc)) > PAGE_BYTES then return dayPage(day, text, true) end
  return desc
end

local function logMonth(month)
  local rows = {}
  for _, r in ipairs(db.query("SELECT day, text FROM lines WHERE substr(day, 1, 7) = ? ORDER BY day", { month })) do
    rows[#rows + 1] = { short(r.day), r.text }
  end
  if #rows == 0 then return log("Nothing written in " .. monthName(month)) end
  log("Journal, " .. monthName(month), fmt.table(rows))
end

local function openMonth(month)
  if not page.show(monthPage(month)) then logMonth(month) end
end

-- A day's page, or its month's when the day has no line (any more).
local function openDay(day)
  local text = lineOf(day)
  if not text then return openMonth(day:sub(1, 7)) end
  local p = dayPage(day, text)
  if not page.show(p) then page.log(p) end
end

-- ---- The export -----------------------------------------------------------------------------------

local function export()
  local lines, year = {}, nil
  for _, r in ipairs(db.query("SELECT day, text FROM lines ORDER BY day")) do
    if r.day:sub(1, 4) ~= year then
      year = r.day:sub(1, 4)
      if #lines > 0 then lines[#lines + 1] = "" end
      lines[#lines + 1] = year
      lines[#lines + 1] = ""
    end
    lines[#lines + 1] = weekday(r.day) .. ": " .. r.text
  end
  if #lines == 0 then return log("Nothing to export yet") end
  -- Without its switch or a folder, this stops the run with a line that says what to do.
  files.write(FILE, table.concat(lines, "\n") .. "\n")
  log("Saved " .. FILE, "It is in the folder you picked for this plugin")
end

-- ---- What was asked for ---------------------------------------------------------------------------

local list = args or {}
local word, second = list[1], list[2]
local typed = started == nil

-- After a change on a page: the page it was made on.
local function openAgain()
  if list[3] == "day" then return openDay(list[4]) end
  return openMonth(list[4] or thisMonth)
end

-- From a tap or a form. The typed line that begins with one of these words is still a line.
if not typed and word == "write" and values then
  local day, text = second or values.day, clean(values.text)
  -- Today's sheet on the card has no field for the day: an error is then under its title.
  local field = not second and "day" or nil
  if text == "" then return form.error("Write a few words", "text") end
  if not isDay(day) or day > today then return form.error("Pick a day up to today", field) end
  if lineOf(day) then
    return form.error(short(day) .. " already has a line: a long-press on it offers Edit", field)
  end
  put(day, text)
  fillWidget()
  if started == "page" then openMonth(day:sub(1, 7)) end
  return
end

if not typed and word == "edit" and values then
  local text = clean(values.text)
  if text == "" then return form.error("Write a few words", "text") end
  put(second, text)
  fillWidget()
  if started == "page" then openAgain() end
  if list[3] == "log" then log("Changed the line of " .. short(second)) end
  return
end

if not typed and word == "delete" then
  db.exec("DELETE FROM lines WHERE day = ?", { second })
  fillWidget()
  if started == "page" then openAgain() end
  return
end

if not typed and word == "day" then return openDay(second) end

if word == "month" and (#list == 1 or (#list == 2 and second:match("^%d%d%d%d%-[01]%d$"))) then
  fillWidget()
  return openMonth(second and isDay(second .. "-01") and second <= thisMonth and second or thisMonth)
end

if word == "export" and #list == 1 then return export() end

if typed and word then
  local text = clean(argline)
  if length(text) > MAX then return log("A line has at most " .. MAX .. " characters", "This one has " .. length(text)) end
  local old = lineOf(today)
  if old then
    -- The button's sheet has both, to keep or to shorten.
    local both = old .. ", " .. text
    local fits = length(both) <= MAX
    return log("Today has its line already", fits and "Nothing was changed" or "Nothing was changed: both are too long for one line",
      { actions = { { label = fits and "Add to it" or "Edit it", args = "edit " .. today .. " log", form = editForm(today, fits and both or old) } } })
  end
  put(today, text)
  fillWidget()
  -- What an earlier line says stays off the log: that is on home, for all to see.
  local past = otherYears(today)[1]
  return log("Written for " .. weekday(today), past and "You wrote one on this day in " .. past.day:sub(1, 4) .. " too: 'gui journal' shows it" or nil)
end

fillWidget()
if typed then
  local rows = {}
  for _, r in ipairs(db.query("SELECT day, text FROM lines ORDER BY day DESC LIMIT 5")) do
    rows[#rows + 1] = { r.day == today and "Today" or r.day:sub(1, 4) == today:sub(1, 4) and short(r.day) or short(r.day) .. " " .. r.day:sub(1, 4), r.text }
  end
  if #rows == 0 then return log("Nothing written yet", "'journal Rain all day, soup' writes today's line", { copy = "journal Rain all day, soup" }) end
  log("Journal", fmt.table(rows))
end
