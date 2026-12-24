-- birthdays.lua: birthdays, the next one first, with the age if you know the year and a reminder. No network.
-- @command
-- @desc Birthdays, the next one first, with the age each person turns and a reminder on the day or some days before: a widget and a page. birthdays [add [YYYY-]MM-DD <name>|rm <n>]
-- @usage [add <[YYYY-]MM-DD> <name>|rm <n>]
-- @title Birthdays
-- @icon cake
-- @author Kolahal
-- @version 1.0
-- @widget list 4x2
-- @page list
-- @at 09:00
-- @notify
-- @option feb29 feb28|mar1 The day of a 29 February birthday in a year without one: feb28 or mar1
-- @tags birthday, reminder, age, family, friends
-- @requires 1.16.0
--
-- Usage:
--   birthdays                         the birthdays in the log, the next one first
--   birthdays add 1987-05-14 Sam      add one with its year, for the age
--   birthdays add 05-14 Sam           add one without a year
--   birthdays rm 2                    remove #2
--   gui birthdays                     the page
--
-- The widget shows the next birthday large, and the ones after it in rows. Its + adds one, and a tap opens
-- the page. There, a tap on a row opens that person, with Edit, and a long-press removes them (it asks first).
--
-- Every day at 9:00 it looks for a birthday to remind you of: on the day, and 1 day to 2 weeks before for
-- those you set so. The reminder is a line in the log, and a notification once you turn those on for this
-- plugin. After a day with the phone off, it says that a birthday was yesterday. Its timer changes the time.
--
-- The names are kept in its own database on the phone. It asks for no access. One removed at the prompt can
-- be brought back for a day with the line's Undo.

local DAY = 86400
-- A page shows them all, in lists of at most 60 rows.
local MAX = 100
local MAX_NAME = 40
local MONTHS = { "Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec" }
-- The reminder before the day: how many days, and its words in the form and on the person's page.
local BEFORE = {
  { days = 0, label = "Only on the day" }, { days = 1, label = "1 day before" }, { days = 3, label = "3 days before" },
  { days = 7, label = "1 week before" }, { days = 14, label = "2 weeks before" },
}

-- What started this run: the timer ("at"), the widgets page ("widget"), a form on the card ("action"), the
-- page ("page"), or you (nil).
local started = event and event.name
local values = event and event.values
local now = os.date("*t")

local function whole(v) return math.floor(tonumber(v) or 0) end
local function clean(s) return ((s or ""):gsub("%s+", " "):gsub("^ ", ""):gsub(" $", "")) end
-- [s] cut to [n] characters with "…", never in the middle of a letter.
local function cut(s, n)
  if (utf8.len(s) or #s) <= n then return s end
  return s:sub(1, (utf8.len(s) and utf8.offset(s, n) or n) - 1) .. "…"
end
local function isLeap(y) return (y % 4 == 0 and y % 100 ~= 0) or y % 400 == 0 end
-- Noon keeps clear of the hour that a clock change adds or removes.
local function noon(y, m, d) return os.time({ year = y, month = m, day = d, hour = 12 }) end
local today = noon(now.year, now.month, now.day)
local midnight = os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 })
local function daysTo(t) return math.floor(os.difftime(t, today) / DAY + 0.5) end

-- Whether there is such a day. Without a year, 29 February is one.
local function isDate(y, m, d)
  if m < 1 or m > 12 or d < 1 then return false end
  local days = { 31, isLeap(y or 2000) and 29 or 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31 }
  return d <= days[m]
end

-- The birthday in the year [y], at noon. 29 February in a year without one is the day the option says.
local function inYear(p, y)
  if p.month == 2 and p.day == 29 and not isLeap(y) then
    if options.feb29 == "mar1" then return noon(y, 3, 1) end
    return noon(y, 2, 28)
  end
  return noon(y, p.month, p.day)
end

-- ---- The people -----------------------------------------------------------------------------------

-- year is NULL when it isn't known. early and told are the years of the birthdays that the reminder before
-- the day and the one on the day were last given for. gone is when a person was removed, or 0. Each change
-- writes its own row alone, as the timer's run may be on at the same time.
if db.query("PRAGMA user_version")[1].user_version == 0 then
  db.transaction(function()
    db.exec("CREATE TABLE IF NOT EXISTS person (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, year INTEGER, "
      .. "month INTEGER NOT NULL, day INTEGER NOT NULL, before INTEGER NOT NULL DEFAULT 0, early INTEGER NOT NULL DEFAULT 0, "
      .. "told INTEGER NOT NULL DEFAULT 0, gone INTEGER NOT NULL DEFAULT 0)")
    db.exec("PRAGMA user_version = 1")
  end)
end
local people = db.query("SELECT id, name, year, month, day, before, early, told FROM person WHERE gone = 0")

-- Works out the next birthday of everyone: when (next), in how many days (days), and the age (turns).
local function order()
  for _, p in ipairs(people) do
    p.next = inYear(p, now.year)
    p.turns = p.year and now.year - p.year or nil
    if daysTo(p.next) < 0 then
      p.next = inYear(p, now.year + 1)
      p.turns = p.year and p.turns + 1 or nil
    end
    p.days = daysTo(p.next)
  end
  table.sort(people, function(a, b)
    if a.days ~= b.days then return a.days < b.days end
    if a.name ~= b.name then return a.name < b.name end
    return a.id < b.id
  end)
end
order()

-- That a reminder of [p] was given.
local function given(p) db.exec("UPDATE person SET early = ?, told = ? WHERE id = ?", { p.early, p.told, p.id }) end
-- Removes a person, who can be brought back for a day.
local function remove(p)
  db.exec("DELETE FROM person WHERE gone > 0 AND gone < ?", { os.time() - DAY })
  db.exec("UPDATE person SET gone = ? WHERE id = ?", { os.time(), p.id })
end

local function byId(id)
  for i, p in ipairs(people) do if p.id == whole(id) then return p, i end end
end

local function yearOf(t) return tonumber(os.date("%Y", t)) end

-- A birthday that was just added or changed: you know about one that is due already or has passed, so there is
-- no reminder for it.
local function known(p)
  order()
  local coming = yearOf(p.next)
  p.told = p.days == 0 and coming or coming - 1
  p.early = p.days <= p.before and coming or coming - 1
end

-- ---- Words ----------------------------------------------------------------------------------------

local function count(n) return n == 0 and "Today" or n == 1 and "1 day" or n .. " days" end
local function inDays(n) return n == 0 and "today" or n == 1 and "tomorrow" or "in " .. n .. " days" end
-- "Turns 40". Nothing without a year, or for someone born today.
local function turns(p) return p.turns and p.turns > 0 and "Turns " .. p.turns or nil end
-- "14 May 1987", with the year when it is known.
local function born(p) return p.day .. " " .. MONTHS[p.month] .. (p.year and " " .. p.year or "") end
-- [words] with the day after them: "Turns 40, Fri 14 May". On the day itself they stand alone.
local function withDay(words, p)
  if p.days == 0 then return words end
  local day = fmt.day(p.next)
  if not words then return day end
  -- "Tomorrow" is a word inside the line there.
  return words .. ", " .. (p.days == 1 and day:lower() or day)
end

-- ---- Forms ----------------------------------------------------------------------------------------

local function fields(p)
  local months, before = {}, {}
  for i, name in ipairs(MONTHS) do months[i] = { value = tostring(i), label = name } end
  for i, b in ipairs(BEFORE) do before[i] = { value = tostring(b.days), label = b.label } end
  return {
    { name = "name", kind = "text", label = "Name", max = MAX_NAME, value = p and p.name or nil },
    { name = "day", kind = "number", label = "Day", min = 1, max = 31, value = p and p.day or nil },
    { name = "month", kind = "choice", label = "Month", choices = months, value = p and tostring(p.month) or nil },
    { name = "year", kind = "number", label = "Year of birth", min = 1850, max = math.max(now.year, p and p.year or 0),
      optional = true, value = p and p.year or nil },
    { name = "before", kind = "choice", label = "Remind me", choices = before, value = tostring(p and p.before or 0) },
  }
end
local addForm = { title = "Add a birthday", button = "Add", fields = fields() }

-- The form's values as a person, or nil after showing what is wrong under its field.
local function fromForm()
  local name, y = clean(values.name), values.year and whole(values.year) or nil
  local m, d = whole(values.month), whole(values.day)
  if name == "" then form.error("Write a name", "name") return nil end
  if not isDate(y, m, d) then
    form.error((MONTHS[m] or "That month") .. (y and " " .. y or "") .. " has no day " .. d, "day")
    return nil
  end
  if y and noon(y, m, d) > today then form.error("That day is still to come", "year") return nil end
  return { name = name, year = y, month = m, day = d, before = whole(values.before) }
end

-- ---- The card -------------------------------------------------------------------------------------

local function row(p, onPage)
  local r = {
    title = p.name, detail = withDay(turns(p), p), trailing = p.days == 0 and fmt.tag("good", "Today") or count(p.days),
    color = p.days == 0 and "good" or p.days <= 7 and "warn" or nil,
  }
  if onPage then
    r.tap = { args = "person " .. p.id, page = "plugin", label = "Open " .. cut(p.name, 18) }
    r.menu = { { label = "Remove", args = "remove " .. p.id, danger = true,
      form = { title = "Remove " .. cut(p.name, 30) .. "?", button = "Remove" } } }
  end
  return r
end

local function fillWidget()
  local first, rows = people[1], {}
  for i = 2, math.min(#people, 13) do rows[#rows + 1] = row(people[i]) end
  local lead
  if first then
    local n = first.days
    local label = cut(first.name, 24) .. (turns(first) and " turns " .. first.turns or "")
    lead = {
      value = n == 0 and "Today" or tostring(n), unit = n > 0 and (n == 1 and "day" or "days") or nil,
      label = withDay(label, first),
    }
  end
  widget.show{
    kind = "list", title = "Birthdays", icon = "cake",
    color = first and (first.days == 0 and "good" or first.days <= 7 and "warn") or nil,
    lead = lead, items = rows,
    empty = "No birthdays yet", emptyDetail = "Tap to add the first one",
    button = { icon = "add", tap = { args = "add", label = "Add a birthday", form = addForm } },
    tap = #people > 0 and { args = "list", page = "plugin", label = "Open the birthdays" }
      or { args = "add", label = "Add a birthday", form = addForm },
    staleAfter = math.max(60, midnight - os.time()),
  }
end

-- ---- The pages ------------------------------------------------------------------------------------

local function listPage()
  local soon, later = {}, {}
  for _, p in ipairs(people) do
    local group = p.days <= 30 and soon or later
    group[#group + 1] = row(p, true)
  end
  local cards = {}
  if #soon > 0 then cards[1] = { kind = "list", title = "In the next 30 days", items = {} } end
  -- A list keeps 60 rows: the rest go on in the next list.
  for i, r in ipairs(soon) do
    if i <= 60 then table.insert(cards[1].items, r) else table.insert(later, i - 60, r) end
  end
  for from = 1, #later, 60 do
    cards[#cards + 1] = { kind = "list", title = from == 1 and "Later" or "Later still", items = { table.unpack(later, from, from + 59) } }
  end
  if #cards == 0 then
    cards[1] = { kind = "list", items = {}, empty = "No birthdays yet. Tap Add to save one" }
  end
  local first = people[1]
  return {
    title = "Birthdays",
    subtitle = first and "Next: " .. first.name .. ", " .. inDays(first.days) or nil,
    cards = cards,
    refresh = { args = "list" },
    staleAfter = math.max(60, midnight - os.time()),
    buttons = { { label = "Add", icon = "add", args = "add", form = addForm } },
  }
end

local function personPage(p)
  local rows = { { "Born", (p.year and os.date("%a ", noon(p.year, p.month, p.day)) or "") .. born(p) } }
  if p.year and p.turns > 0 then
    local age = p.days == 0 and p.turns or p.turns - 1
    rows[#rows + 1] = { p.days == 0 and "Turns" or "Age now", tostring(math.max(0, age)) }
    -- The next age that ends in 0, and its year.
    local round = (p.turns + 9) // 10 * 10
    if round > p.turns then rows[#rows + 1] = { "Turns " .. round, tostring(p.year + round) } end
  end
  local before = "On the day"
  for _, b in ipairs(BEFORE) do
    if b.days == p.before and b.days > 0 then before = "On the day and " .. b.label end
  end
  rows[#rows + 1] = { "Reminder", before }
  if p.month == 2 and p.day == 29 and tonumber(os.date("%d", p.next)) ~= 29 then
    rows[#rows + 1] = { "This time", "On " .. fmt.day(p.next) .. ", as that year has no 29 Feb" }
  end
  return {
    title = p.name,
    subtitle = p.days == 0 and "Today" or fmt.day(p.next),
    cards = {
      { kind = "stat", size = "4x1", icon = "cake", value = count(p.days), label = turns(p) or (p.days == 0 and "Birthday" or "To the birthday"),
        color = p.days == 0 and "good" or p.days <= 7 and "warn" or nil },
      { kind = "table", rows = rows },
    },
    refresh = { args = "person " .. p.id },
    staleAfter = math.max(60, midnight - os.time()),
    buttons = { { label = "Edit", icon = "edit", args = "edit " .. p.id, form = { title = "Edit the birthday", fields = fields(p) } } },
  }
end

local function open(p)
  if not page.show(p) then page.log(p) end
end

local function logList()
  if #people == 0 then return log("No birthdays yet", "'birthdays add 05-14 Sam' adds one", { copy = "birthdays add 05-14 Sam" }) end
  local rows = { { "#", "Name", "Birthday", "In" } }
  -- A table has 50 rows at most.
  for i = 1, math.min(#people, 49) do
    local p = people[i]
    rows[#rows + 1] = { tostring(i), p.name .. (turns(p) and " (" .. p.turns .. ")" or ""), born(p), count(p.days) }
  end
  log("Birthdays", fmt.table(rows, { header = true, align = "rllr" })
    .. (#people > 49 and "\n" .. #people - 49 .. " more on the page: 'gui birthdays'" or ""))
end

-- ---- Reminders ------------------------------------------------------------------------------------

local function tell(p)
  local age = turns(p)
  local title = p.days == 0 and "It's " .. p.name .. "'s birthday" or p.name .. "'s birthday is " .. inDays(p.days)
  local date = os.date("%A", p.next) .. " " .. tonumber(os.date("%d", p.next)) .. " " .. MONTHS[tonumber(os.date("%m", p.next))]
  local body = age and age .. ", " .. date or date
  log(p.days == 0 and fmt.color("good", title) or title, body)
  notify(title, body)
end

-- A birthday whose day has passed since the last run, because the phone was off: said once, for 2 days.
local function missed(p)
  local last = inYear(p, now.year)
  if daysTo(last) >= 0 then last = inYear(p, now.year - 1) end
  local ago = -daysTo(last)
  if ago > 2 or p.told >= yearOf(last) then return false end
  p.told = yearOf(last)
  local title = p.name .. "'s birthday was " .. (ago == 1 and "yesterday" or ago .. " days ago")
  log(title, fmt.day(last))
  notify(title, fmt.day(last))
  return true
end

local function remind()
  local posted = 0
  for _, p in ipairs(people) do
    -- A run posts 10 notifications at most: more wait for the next day's run.
    if posted < 9 then
      local year = yearOf(p.next)
      if missed(p) then
        posted = posted + 1
        given(p)
      end
      if p.days == 0 and p.told < year then
        tell(p)
        p.told, p.early, posted = year, year, posted + 1
        given(p)
      elseif p.days > 0 and p.days <= p.before and p.early < year then
        tell(p)
        p.early, posted = year, posted + 1
        given(p)
      end
    end
  end
end

-- ---- What was asked for ---------------------------------------------------------------------------

local word, rest = (argline or ""):match("^%s*(%S*)%s*(.-)%s*$")
local fromPage = started == "page"

if started == "at" or started == "every" then
  remind()
  return fillWidget()
end

if word == "add" then
  local p
  if values then
    p = fromForm()
    if not p then return end
  else
    local date, name = rest:match("^(%S+)%s+(.+)$")
    local y, m, d = (date or ""):match("^(%d%d%d%d)%-(%d%d?)%-(%d%d?)$")
    if not y then m, d = (date or ""):match("^(%d%d?)%-(%d%d?)$") end
    if not m then return log(fmt.color("muted", "Usage: birthdays add [YYYY-]MM-DD <name>"), "Such as 'birthdays add 05-14 Sam'") end
    y, m, d = y and whole(y), whole(m), whole(d)
    if not isDate(y, m, d) or (y and (y < 1850 or noon(y, m, d) > today)) then return log("Not a day of birth: " .. date) end
    p = { name = cut(clean(name), MAX_NAME), year = y, month = m, day = d, before = 0 }
  end
  if #people >= MAX then
    local full = "There are " .. MAX .. " birthdays already"
    if values then return form.error(full) end
    return log(full, "'birthdays rm <n>' removes one")
  end
  people[#people + 1] = p
  p.id = 0
  known(p)
  p.id = db.exec("INSERT INTO person (name, month, day, before, early, told, year) VALUES (?, ?, ?, ?, ?, ?, ?)",
    { p.name, p.month, p.day, p.before, p.early, p.told, p.year }).id
  fillWidget()
  if fromPage then return open(listPage()) end
  if started == nil then log("Added " .. p.name, born(p) .. ", " .. inDays(p.days)) end
  return
end

if word == "edit" and values then
  local p, new = byId(rest), fromForm()
  if not new then return end
  if not p then return form.error("This birthday was removed") end
  local moved = p.month ~= new.month or p.day ~= new.day or p.before ~= new.before
  p.name, p.year, p.month, p.day, p.before = new.name, new.year, new.month, new.day, new.before
  order()
  if moved then known(p) end
  db.exec("UPDATE person SET name = ?, month = ?, day = ?, before = ?, early = ?, told = ?, year = ? WHERE id = ?",
    { p.name, p.month, p.day, p.before, p.early, p.told, p.year, p.id })
  fillWidget()
  return open(personPage(p))
end

if word == "remove" and started ~= nil then
  local p, at = byId(rest)
  if p then
    remove(p)
    table.remove(people, at)
  end
  fillWidget()
  if fromPage then open(listPage()) end
  return
end

if word == "rm" and started == nil then
  local p = people[tonumber(rest) or 0]
  if not p then return log("No birthday #" .. (rest ~= "" and rest or "?"), "'birthdays' lists them", { copy = "birthdays" }) end
  remove(p)
  table.remove(people, tonumber(rest))
  fillWidget()
  return log("Removed " .. p.name, born(p), { actions = { { label = "Undo", args = "back " .. p.id } } })
end

if word == "back" and started ~= nil then
  local old = db.query("SELECT id, name FROM person WHERE id = ? AND gone > 0", { whole(rest) })[1]
  if not old then return log("Nothing to bring back") end
  db.exec("UPDATE person SET gone = 0 WHERE id = ?", { old.id })
  people = db.query("SELECT id, name, year, month, day, before, early, told FROM person WHERE gone = 0")
  order()
  fillWidget()
  return log("Brought back " .. old.name)
end

if word == "person" then
  local p = byId(rest)
  fillWidget()
  return open(p and personPage(p) or listPage())
end

if word == "list" then
  fillWidget()
  local p = listPage()
  if not page.show(p) then logList() end
  return
end

if word ~= "" then return log(fmt.color("muted", "Usage: birthdays [add [YYYY-]MM-DD <name>|rm <n>]")) end

fillWidget()
if started == nil then logList() end
