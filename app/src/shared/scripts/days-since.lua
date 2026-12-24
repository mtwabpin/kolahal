-- days-since.lua — the days since you last did things, such as watering the plants: a tap sets one to today. No network.
-- @command
-- @desc The days since you last did things, such as watering the plants: a widget, and a page of them all. days-since [list|add|done|set|every|rename|rm|undo]
-- @usage [list|add [<YYYY-MM-DD>] <what>|done <n>|set <n> <YYYY-MM-DD>|every <n> <days>|rename <n> <what>|rm <n>|undo]
-- @title Days since
-- @icon check
-- @author Kolahal
-- @version 1.10
-- @widget list 4x2
-- @page list
-- @tags days since, reminder, chores, list
-- @requires 0.5.38
--
-- Usage:
--   days-since                                the list, with the days since each
--   days-since list                           the same
--   gui days-since                            the page of every thing
--   days-since add Watered the plants         add one, last done today
--   days-since add 2026-11-02 Haircut         add one, last done on that day (a thing already
--                                             in the list, in any capitals, isn't added again)
--   days-since done 2                         set #2 to today
--   days-since set 2 2026-11-20               set the day #2 was last done
--   days-since every 2 60                     #2 is due every 60 days; every 2 off takes that away
--   days-since rename 2 Haircut               give #2 another name
--   days-since rm 2                           delete #2
--   days-since undo                           take back the last change of a day, or the last rm
--
-- Its widget, once you placed it on the widgets page, shows a row for each thing, in the order you
-- added them, with the days since you last did it. Nothing needs typing there. The + at the end of
-- the card's title adds a thing: what it is, the day you last did it (today unless you pick
-- another), and how often it is due, if it is. On a small card the + is the first entry of the
-- menu that a long-press on the card shows. The order stays the same when you tap, so a row never
-- moves out from under your finger. A tap on a row sets it to today, and the row turns to the good
-- color. A long-press on a row shows its menu: Set a day, Due every (empty takes it away), Rename,
-- and Remove, which asks first; the row whose day the last change set starts its menu with Undo.
-- A thing that is due every 60 days says when it is due, and from the day it is due its row is in
-- the warning color and says so on a chip; the card's badge counts those. The card shows its first
-- 12 things, the page every one. A long-press on the card outside the rows
-- shows Undo the last change, which puts back the day that a tap or Set a day replaced, or the
-- last thing removed. A tap on the card elsewhere opens the page. It needs no access: the list is
-- kept in its own store.
--
-- The page shows the things that are due in a list of their own, the longest over first, then the
-- rest, the soonest due first and those never due last, with the same rows as the card: a tap sets
-- one to today and a long-press shows its menu, and the page changes in place. Its buttons add a
-- thing and, while there is something to take back, undo the last change. A typed command writes to the log:
-- days-since writes the list there.

-- What started this run: a tap, a menu entry or a form on the card ("action"), the page's rows and
-- buttons ("page"), the widgets page ("widget"), or you (nil).
local started = event and event.name
-- A form's values, by field name: only in the run that a form's Save started.
local values = event and event.values
-- A change from the card or the page logs nothing: they show it.
local quiet = started == "action" or started == "page"

-- At most this many things: a page's list keeps 60 rows.
local MAX = 60
local DAY = 86400

-- Today at local noon, and the day of a time as "2026-12-04". Noon keeps clear of the hour that a
-- clock change adds or removes.
local now = os.date("*t")
local today = os.time({ year = now.year, month = now.month, day = now.day, hour = 12 })
local function dayOf(t) return os.date("%Y-%m-%d", t) end

-- "2026-11-02" as that day at noon, or nil when it isn't a real date (2026-02-31) or is after today.
local function parseDay(s)
  local y, m, d = (s or ""):match("^(%d%d%d%d)-(%d%d?)-(%d%d?)$")
  if not y then return nil end
  y, m, d = tonumber(y), tonumber(m), tonumber(d)
  local t = os.time({ year = y, month = m, day = d, hour = 12 })
  local back = os.date("*t", t)
  if back.year ~= y or back.month ~= m or back.day ~= d then return nil end
  return t
end

-- The whole days from [t]'s day to today: 0 for a day ahead, as after a flight west over midnight.
local function daysAgo(t) return math.max(0, math.floor(os.difftime(today, t) / DAY + 0.5)) end

-- The day as the other plugins write it: "2 Nov", with the year when it isn't this one.
local function dayMonth(t)
  local text = tonumber(os.date("%d", t)) .. " " .. os.date("%b", t)
  if os.date("%Y", t) ~= os.date("%Y", today) then text = text .. " " .. os.date("%Y", t) end
  return text
end

-- [s]'s length in characters; in bytes when it isn't valid UTF-8.
local function length(s) return utf8.len(s) or #s end

-- [s] cut to [n] characters, never in the middle of a letter. Text that isn't valid UTF-8 is
-- measured in bytes, so it is cut in bytes too: Lua can't find its letters.
local function cut(s, n)
  if length(s) <= n then return s end
  local at = utf8.offset(s, n + 1)
  if not utf8.len(s) or not at then at = n + 1 end
  return s:sub(1, at - 1)
end

local function plural(n, one) return n .. " " .. one .. (n == 1 and "" or "s") end

-- The list, kept as JSON, in the order added: { id, what, since = "2026-11-02", every = 60 or nil }.
-- The id stays with a thing, so a tap on a card drawn before an rm still finds the right one.
local function load(key)
  local raw = store.get(key)
  if not raw then return nil end
  local ok, value = pcall(json.decode, raw)
  if ok and type(value) == "table" then return value end
  return nil
end

local list = load("items") or {}
-- The last change that undo takes back: { id, since, day } for a day that was replaced (day: when
-- it was replaced), or { item, at, day } for a thing that rm deleted (at: its place in the list).
local undo = load("undo")

local function save()
  store.set("items", #list > 0 and json.encode(list) or nil)
end

local function keepUndo(value)
  undo = value
  store.set("undo", value and json.encode(value) or nil)
end

-- Sets [item]'s day to [t]. The day it replaces is kept for undo; when nothing changes, the undo
-- kept before stays, so a second tap on a row can't wipe out the day the first one replaced.
local function setDay(item, t)
  local day = dayOf(t)
  if item.since == day then return false end
  keepUndo({ id = item.id, since = item.since, day = dayOf(today) })
  item.since = day
  save()
  return true
end

local function byId(id)
  for _, item in ipairs(list) do
    if item.id == id then return item end
  end
  return nil
end

-- The thing a word names: its place in the list, from 1, as a person types it, or "@" and its id,
-- as the card's menus give it.
local function numbered(word)
  local id = (word or ""):match("^@(%d+)$")
  if id then return byId(tonumber(id)) end
  local n = tonumber(word)
  if n and list[n] then return list[n] end
  return nil
end

-- [item]'s place in the list, from 1.
local function numberOf(item)
  for i, it in ipairs(list) do
    if it == item then return i end
  end
  return nil
end

-- A name as two things are compared: without the spaces around it, one space between words, and
-- in small letters (A to Z only: Lua knows no other capitals).
local function key(what) return (what:gsub("^%s+", ""):gsub("%s+$", ""):gsub("%s+", " "):lower()) end

-- The thing in the list that is [what] already, or nil.
local function sameAs(what)
  local k = key(what)
  for _, item in ipairs(list) do
    if key(item.what) == k then return item end
  end
  return nil
end

-- How a thing stands: the days since, how many are left until it is due (nil without every),
-- and its role on the card.
local function standing(item)
  local t = parseDay(item.since) or today
  local days = daysAgo(t)
  local left = item.every and (item.every - days) or nil
  local color = nil
  if left and left <= 0 then color = "warn" elseif days == 0 then color = "good" end
  return t, days, left, color
end

-- The row's second line: "Every 60 days, due in 6 days", or the day it was last done, "Since
-- 2 Nov". A thing that is due says so on a chip: "Due today", "3 days over".
local function detail(item, t, left)
  if not left then return "Since " .. dayMonth(t) end
  local every = "Every " .. plural(item.every, "day")
  if left > 1 then return every .. ", due in " .. left .. " days" end
  if left == 1 then return every .. ", due tomorrow" end
  if left == 0 then return every .. " " .. fmt.tag("warn", "Due today") end
  return every .. " " .. fmt.tag("warn", plural(-left, "day") .. " over")
end

-- The days on a row: "Today", or "54 days".
local function trailing(days) return days == 0 and "Today" or plural(days, "day") end

-- A form's title of up to 40 characters: [name] between [before] and [after], cut with "…" to fit.
local function titled(before, name, after)
  local room = 40 - length(before) - length(after)
  if length(name) > room then name = cut(name, room - 1) .. "…" end
  return before .. name .. after
end

-- Undo has something to take back: a removed thing, or the day of a thing still in the list.
local function canUndo()
  return undo ~= nil and (undo.item ~= nil or byId(undo.id) ~= nil)
end

-- A thing's menu, on a long-press on its row. Each entry names the thing by its id ("@3"), so it
-- still finds the right one after an rm on another card. Rename refuses the other things' names once
-- it runs: every name in every row's form would make a page of about 35 things too large to open.
-- The row whose day the last change set (a tap, Done or Set a day) starts with Undo, as the usual
-- slip is a tap on the wrong row: 5 entries at most, of the 6 a menu may have.
local function rowMenu(item)
  local ref = "@" .. item.id
  local menu = {}
  if canUndo() and undo.id == item.id then menu[1] = { label = "Undo", args = "undo" } end
  for _, entry in ipairs({
    { label = "Set a day", args = "set " .. ref, form = { title = titled("", item.what, ""), fields = {
      { name = "day", kind = "date", label = "Last done", value = parseDay(item.since) and item.since or nil, max = "today" },
    } } },
    { label = "Due every", args = "every " .. ref, form = { title = titled("", item.what, ""), fields = {
      { name = "every", kind = "number", label = "Due every", value = item.every, min = 1, max = 3650, unit = "days", optional = true },
    } } },
    { label = "Rename", args = "rename " .. ref, form = { title = titled("Rename ", item.what, ""), button = "Rename", fields = {
      { name = "what", kind = "text", label = "What", value = item.what, max = 80 },
    } } },
    { label = "Remove", args = "rm " .. ref, danger = true,
      form = { title = titled("Remove ", item.what, "?"), button = "Remove" } },
  }) do menu[#menu + 1] = entry end
  return menu
end

-- Its widget: a row for each thing, in the order added. A tap on a row runs this plugin with
-- "tap" and the thing's id; a long-press shows the thing's menu. Things that are due have the
-- warning color, and the badge counts them, so a small card that shows only the first rows still
-- says some are due. The + adds a thing, and the card's menu has Undo while there is something to
-- take back; so does the menu of the row whose day the last change set, as its first entry. The
-- content is old at midnight, when every count goes up.
-- The rows of the card and the page, and how many things are due.
local function rowsOf()
  local rows, due = {}, 0
  for i, item in ipairs(list) do
    local t, days, left, color = standing(item)
    if color == "warn" then due = due + 1 end
    rows[i] = {
      title = item.what, detail = detail(item, t, left), trailing = trailing(days), color = color,
      tap = { args = "tap " .. item.id, label = "Set to today" },
      menu = rowMenu(item),
    }
  end
  return rows, due
end

-- The form that adds a thing, on the card's + and the page's Add.
local function addForm()
  local names = {}
  for i, item in ipairs(list) do names[i] = item.what end
  return { button = "Add", fields = {
    { name = "what", kind = "text", label = "What", hint = "Watered the plants", max = 80, notIn = names },
    { name = "since", kind = "date", label = "Last done", value = "today", max = "today" },
    { name = "every", kind = "number", label = "Due every", unit = "days", min = 1, max = 3650, optional = true },
  } }
end

-- The page: the things that are due, in a list of their own, then the rest, each as on the card,
-- both lists by when they are due: the most days left last, and a thing that is never due after
-- them, the longest ago first. Each list has its count. Its buttons add a thing and, while there is
-- something to take back, undo the last change. The page is old at midnight, when every count goes
-- up. Returns false where no page can open.
local function showPage()
  local rows = rowsOf()
  local order = {}
  for i, item in ipairs(list) do
    local _, days, left = standing(item)
    order[i] = { row = rows[i], left = left, days = days, at = i }
  end
  table.sort(order, function(a, b)
    if (a.left == nil) ~= (b.left == nil) then return a.left ~= nil end
    if a.left and a.left ~= b.left then return a.left < b.left end
    if not a.left and a.days ~= b.days then return a.days > b.days end
    return a.at < b.at
  end)
  local due, rest = {}, {}
  for _, o in ipairs(order) do
    if o.row.color == "warn" then due[#due + 1] = o.row else rest[#rest + 1] = o.row end
  end
  local cards
  if #due == 0 then
    cards = { { kind = "list", items = rest, empty = "Nothing yet. Tap Add to add one" } }
  else
    cards = { { kind = "list", title = "Due", badge = tostring(#due), items = due } }
    if #rest > 0 then cards[2] = { kind = "list", title = "Not due", badge = tostring(#rest), items = rest } end
  end
  local buttons = { { label = "Add", icon = "add", args = "add", form = addForm() } }
  if canUndo() then buttons[2] = { label = "Undo", icon = "undo", args = "undo" } end
  return page.show{
    title = "Days since",
    subtitle = #list > 0 and plural(#list, "thing") or nil,
    cards = cards,
    refresh = { args = "list" },
    staleAfter = math.max(60, os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 }) - os.time()),
    buttons = buttons,
  }
end
-- [keepPage]: a run from the page that changed nothing leaves the page as it is, so the page says
-- the line the run logs.
local function fillWidget(keepPage)
  -- A run from the page shows the change there too.
  if started == "page" and not keepPage then showPage() end
  if not widget then return end
  local rows, due = rowsOf()
  local midnight = os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 })
  widget.show{
    title = "Days since", icon = "check",
    items = rows,
    empty = "Nothing yet. Tap + to add one",
    badge = due > 0 and (due .. " due") or nil,
    button = { icon = "add", tap = { args = "add", label = "Add a thing", form = addForm() } },
    menu = canUndo() and { { label = "Undo the last change", args = "undo" } } or nil,
    tap = { args = "list", page = "plugin", label = "Open the list" },
    -- A change on another card, or typed, fills only that card or the first one. So the content
    -- is old after 15 minutes, and at midnight at the latest: this card shows the change then.
    staleAfter = math.max(60, math.min(900, midnight - os.time())),
  }
end

-- The list in the log: one table, with the number that done, set, every and rm take.
local function logList()
  if #list == 0 then
    return log("Nothing in the list yet", "To add one: days-since add Watered the plants", { copy = "days-since add Watered the plants" })
  end
  local rows = { { "#", "What", "Days", "Since", "Every" } }
  for i, item in ipairs(list) do
    local t, days, left, color = standing(item)
    local count = tostring(days)
    if color then count = fmt.color(color, count) end
    rows[#rows + 1] = { tostring(i), item.what, count, dayMonth(t), item.every and plural(item.every, "day") or "" }
  end
  log("Days since", fmt.table(rows, { header = true, align = "llrll" }))
end

local function usage()
  log("Usage: days-since [<word> …]",
    "add [YYYY-MM-DD] <what>\ndone <n>, set <n> YYYY-MM-DD\nevery <n> <days>|off\nrename <n> <what>\nrm <n>, undo")
end

-- Values that can't be taken. In a form's run the sheet stays open, with [text] under the field
-- named [field] (or under its title); in any other run the log says it, with [hint] and [ctx].
local function refuse(text, hint, ctx, field)
  if values then return form.error(text, field) end
  return log(text, hint, ctx)
end

-- With no number typed the word is empty: the line then reads "No thing #? in the list". A word
-- from the card's menus ("@3") names a thing that was removed meanwhile.
local function noSuch(word)
  if (word or ""):match("^@") then return refuse("No longer in the list") end
  log("No thing #" .. ((word or "") ~= "" and word or "?") .. " in the list", "'days-since' lists them", { copy = "days-since" })
end

-- Adds [what], last done on [t], due every [every] days (nil: not due). A thing in the list
-- already, whatever its capitals and spaces, isn't added twice: its row is where its day changes.
local function add(what, t, every)
  what = cut(what, 80)
  local same = sameAs(what)
  if same then
    local n = numberOf(same)
    return refuse("Already in the list: #" .. n .. " " .. same.what,
      "A tap on its row sets it to today\n'days-since set " .. n .. " YYYY-MM-DD' sets another day",
      { copy = "days-since set " .. n .. " " .. dayOf(t) }, "what")
  end
  if #list >= MAX then
    return refuse("The list has " .. MAX .. " things already", "'days-since rm <n>' deletes one")
  end
  local id = (tonumber(store.get("next")) or 1)
  store.set("next", tostring(id + 1))
  list[#list + 1] = { id = id, what = what, since = dayOf(t), every = every }
  save()
  fillWidget()
  if quiet then return end
  local days = daysAgo(t)
  return log("Added #" .. #list .. ": " .. what,
    (days == 0 and "Last done today" or ("Last done " .. dayMonth(t) .. ", " .. plural(days, "day") .. " ago"))
      .. "\nA tap on its row sets it to today")
end

local cmd, rest = (argline or ""):match("^%s*(%S*)%s*(.-)%s*$")

-- A tap on a row: its thing is set to today. One that was removed meanwhile is left alone.
if cmd == "tap" then
  local item = byId(tonumber(rest))
  if item then setDay(item, today) end
  return fillWidget()
end

-- A tap elsewhere on the card, or gui days-since: the page. Typed, or where no page opens: the list
-- in the log.
if cmd == "list" then
  fillWidget()
  if started == "page" or showPage() then return end
  return logList()
end

if cmd == "add" then
  -- The + on the card: its form's what, day and every.
  if values then
    local t = parseDay(values.since)
    if not t or t > today then return refuse("Not a day up to today", nil, nil, "since") end
    return add(values.what or "", t, values.every and math.floor(values.every))
  end
  local first, after = rest:match("^(%S+)%s*(.*)$")
  local t, what = today, rest
  if first and first:match("^%d%d%d%d%-") then
    t = parseDay(first)
    if not t or t > today then return log("Not a day up to today: " .. first, "Such as 2026-11-02") end
    what = after
  end
  if what == "" then return usage() end
  return add(what, t)
end

if cmd == "done" or cmd == "set" then
  local word, date = rest:match("^(%S*)%s*(.-)$")
  -- Set a day on a row: its form's day.
  if values then date = values.day or "" end
  local item = numbered(word)
  if not item then return noSuch(word) end
  local t = today
  if cmd == "set" then
    t = parseDay(date)
    if not t or t > today then
      return refuse("Not a day up to today: " .. (date ~= "" and date or "?"), "Such as 2026-11-02", nil, "day")
    end
  end
  local before = parseDay(item.since)
  local changed = setDay(item, t)
  fillWidget()
  if quiet then return end
  if not changed then return log(item.what .. ": already " .. dayMonth(t)) end
  return log(item.what .. ": " .. (daysAgo(t) == 0 and "today" or dayMonth(t)),
    "It was " .. (before and dayMonth(before) or item.since) .. "\n'days-since undo' takes it back", { copy = "days-since undo" })
end

if cmd == "every" then
  local word, value = rest:match("^(%S*)%s*(.-)$")
  -- Due every on a row: its form's number, or off when the field was left empty.
  if values then value = values.every and tostring(math.floor(values.every)) or "off" end
  local item = numbered(word)
  if not item then return noSuch(word) end
  local n, was = tonumber(value), item.every
  if value == "off" then
    if not was then
      fillWidget()
      if quiet then return end
      return log(item.what .. " has no every")
    end
    item.every = nil
  elseif n and n >= 1 and n <= 3650 and n == math.floor(n) then
    item.every = math.floor(n)
  else
    return refuse("Not a number of days: " .. (value ~= "" and value or "?"),
      "Such as days-since every " .. word .. " 30\nOr off for none", nil, "every")
  end
  save()
  fillWidget()
  if quiet then return end
  local t, _, left = standing(item)
  return log(item.what .. ": " .. (item.every and ("every " .. plural(item.every, "day")) or ("no longer every " .. plural(was, "day"))),
    item.every and detail(item, t, left) or nil)
end

if cmd == "rename" then
  local word, what = rest:match("^(%S*)%s*(.-)$")
  -- Rename on a row: its form's what.
  if values then what = values.what or "" end
  local item = numbered(word)
  if not item then return noSuch(word) end
  if what == "" then return usage() end
  what = cut(what, 80)
  local same = sameAs(what)
  if same and same ~= item then
    return refuse("Already in the list: #" .. numberOf(same) .. " " .. same.what, nil, nil, "what")
  end
  local was = item.what
  item.what = what
  save()
  fillWidget()
  if quiet then return end
  return log("Renamed #" .. numberOf(item) .. ": " .. what, "It was " .. was)
end

if cmd == "rm" then
  local item = numbered(rest)
  if not item then return noSuch(rest) end
  local n = numberOf(item)
  table.remove(list, n)
  save()
  keepUndo({ item = item, at = n, day = dayOf(today) })
  fillWidget()
  if quiet then return end
  return log("Removed " .. item.what, "'days-since undo' puts it back", { copy = "days-since undo" })
end

if cmd == "undo" then
  local last = undo
  if not last then
    fillWidget(true)
    return log("Nothing to undo")
  end
  if last.item then
    -- A deleted thing goes back to its place. With the list full meanwhile, it waits.
    if #list >= MAX then return refuse("The list has " .. MAX .. " things already", "'days-since rm <n>' deletes one") end
    local at = math.max(1, math.min(tonumber(last.at) or (#list + 1), #list + 1))
    table.insert(list, at, last.item)
    save()
    keepUndo(nil)
    fillWidget()
    if quiet then return end
    return log("Put back #" .. at .. ": " .. last.item.what)
  end
  local item = byId(last.id)
  keepUndo(nil)
  if not item then
    fillWidget(true)
    return log("Nothing to undo", "The thing it changed was removed")
  end
  item.since = last.since
  save()
  fillWidget()
  if quiet then return end
  local t = parseDay(item.since) or today
  local days = daysAgo(t)
  return log(item.what .. ": back to " .. dayMonth(t), days == 0 and "Today" or (plural(days, "day") .. " ago"))
end

if cmd ~= "" then return usage() end

-- No words: the list in the log (gui days-since runs with list). A run the widgets page asked for
-- fills the card and logs nothing.
fillWidget()
if started == nil then logList() end
