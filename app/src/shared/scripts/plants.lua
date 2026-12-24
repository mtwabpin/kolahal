-- plants.lua: your plants and how often each wants water: who is thirsty today, and one tap waters it. No network.
-- @command
-- @desc Your plants and how often each wants water: a card with those to water today, late ones first, and a page of them all. plants [list|add <days> <name>|water <name>]
-- @usage [list|add <days> <name>|water <name>|water all]
-- @title Plants
-- @icon potted_plant
-- @author Kolahal
-- @version 1.0
-- @widget list 4x2
-- @page list
-- @tags plants, water, watering, garden, home, routine, list
-- @requires 1.16.0
--
-- Usage:
--   plants                 who wants water today, and the others, in the log
--   plants list            the same
--   gui plants             a page of them
--   plants add 7 Fern      Fern wants water every 7 days, from today on
--   plants water Fern      Fern got water today
--   plants water all       all who want water today got it
--
-- A plant wants water again that many days after you last watered it, so a day late moves the next
-- time too. Days are the phone's own days, and change at midnight.
--
-- Its widget, once you placed it on the widgets page, shows who wants water today, the latest first.
-- A tap on a plant waters it: it gets a check mark, and a second tap takes that back. With the next tap
-- it moves to the end, where a tap takes it back too, for the rest of the day. + adds a plant, and a tap
-- elsewhere opens the page.
--
-- The page has those who want water today, where a tap waters one and Water all waters them all, and
-- the others with the day of their next water. Undo takes the last change back. A long-press waters a
-- plant early, asks again tomorrow when the soil is still wet, edits or deletes it. A plant can have a
-- place, such as Kitchen.
--
-- Nothing is fetched. The plants are kept in its own database, and it needs no access.

local MAX, NAME_MAX, PLACE_MAX, DAYS_MAX = 120, 40, 30, 365
-- A page's list keeps 60 rows, and a card's 12. A page is at most 64 KB as Kolahal keeps it, with each card
-- as text in a text: one that comes near that shows fewer rows, and says how many more there are.
local ROWS, CARD_ROWS, PAGE_BYTES = 60, 12, 58000
-- A deleted plant can be brought back for a day, then it is gone.
local KEEP = 86400

local started = event and event.name
local values = event and event.values
local tapped = started == "page" or started == "action"

local now = os.date("*t")
local today = os.date("%Y-%m-%d")
local midnight = os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 })

local function oneLine(s) return ((tostring(s or ""):gsub("%s+", " ")):gsub("^ ", ""):gsub(" $", "")) end
local function key(s) return oneLine(s):lower() end

-- [s] cut to [n] characters, never in the middle of a letter.
local function cut(s, n)
  if (utf8.len(s) or #s) <= n then return s end
  local at = utf8.offset(s, n + 1)
  if not utf8.len(s) or not at then at = n + 1 end
  return s:sub(1, at - 1)
end

-- ---- days -------------------------------------------------------------------------------------------------

-- A day as "2026-12-05", [more] days on, at local noon: that keeps clear of the hour that a clock change
-- adds or removes. Nil when it isn't a real day.
local function timeOf(date, more)
  local y, m, d = tostring(date):match("^(%d%d%d%d)-(%d%d)-(%d%d)$")
  if not y then return nil end
  local t = os.time({ year = tonumber(y), month = tonumber(m), day = tonumber(d) + (more or 0), hour = 12 })
  if not more and os.date("%Y-%m-%d", t) ~= date then return nil end
  return t
end
local function plus(date, days) return os.date("%Y-%m-%d", timeOf(date, days)) end
local function daysUntil(date) return math.floor(os.difftime(timeOf(date), timeOf(today)) / 86400 + 0.5) end

local function plural(n, one, many) return n .. " " .. (n == 1 and one or many) end

-- When a plant wants water: "2d late", "Today", "Tomorrow", "In 3 days", then its day.
local function when(due)
  local n = daysUntil(due)
  if n < 0 then return -n .. "d late" end
  if n == 0 then return "Today" end
  if n == 1 then return "Tomorrow" end
  if n < 7 then return "In " .. n .. " days" end
  return fmt.day(timeOf(due))
end

-- ---- its database -----------------------------------------------------------------------------------------

-- last is the day it last got water, and before the day before that one, for Undo; at is when that was
-- noted. later is a day from which it is asked for again. gone is when it was deleted, or 0.
if db.query("PRAGMA user_version")[1].user_version == 0 then
  db.transaction(function()
    -- AUTOINCREMENT: the Undo of an old line in the log never meets a newer plant with the same number.
    db.exec("CREATE TABLE IF NOT EXISTS plant (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, place TEXT NOT NULL DEFAULT '', "
      .. "every INTEGER NOT NULL, last TEXT NOT NULL, before TEXT, at INTEGER NOT NULL DEFAULT 0, later TEXT NOT NULL DEFAULT '', "
      .. "gone INTEGER NOT NULL DEFAULT 0)")
    db.exec("PRAGMA user_version = 1")
  end)
end

-- Every plant with the day it wants water (due), the earliest first; and of these the thirsty ones, those
-- who can wait, and those who got water today and can have it taken back.
local function load()
  local all = db.query("SELECT id, name, place, every, last, before, later FROM plant WHERE gone = 0")
  local thirsty, waiting, done = {}, {}, {}
  for _, p in ipairs(all) do
    p.due = plus(p.last, p.every)
    if p.later > p.due then p.due = p.later end
  end
  table.sort(all, function(a, b)
    if a.due ~= b.due then return a.due < b.due end
    if key(a.name) ~= key(b.name) then return key(a.name) < key(b.name) end
    return a.id < b.id
  end)
  for _, p in ipairs(all) do
    if p.due <= today then thirsty[#thirsty + 1] = p else waiting[#waiting + 1] = p end
    if p.due > today and p.last == today and p.before then done[#done + 1] = p end
  end
  return { all = all, thirsty = thirsty, waiting = waiting, done = done }
end

local function byId(plants, id)
  id = math.tointeger(tonumber(id))
  for _, p in ipairs(plants.all) do if p.id == id then return p end end
end
local function byName(plants, name)
  for _, p in ipairs(plants.all) do if key(p.name) == key(name) then return p end end
end

local function water(list)
  local at = os.time()
  db.transaction(function()
    for _, p in ipairs(list) do
      db.exec("UPDATE plant SET before = last, last = ?, at = ? WHERE id = ? AND last <> ?", { today, at, p.id, today })
    end
  end)
  return at
end

-- ---- the card and the page --------------------------------------------------------------------------------

local function plantForm(p)
  return { title = p and "Edit the plant" or "Add a plant", button = "Save", fields = {
    { name = "name", kind = "text", label = "Name", hint = "Fern", max = NAME_MAX, value = p and p.name or nil },
    { name = "every", kind = "number", label = "Water every", min = 1, max = DAYS_MAX, unit = "days", value = p and p.every or 7 },
    { name = "last", kind = "date", label = "Last watered", value = p and p.last or "today", max = (not p or p.last <= today) and "today" or nil },
    { name = "place", kind = "text", label = "Place", hint = "Kitchen", max = PLACE_MAX, optional = true, value = p and p.place ~= "" and p.place or nil },
  } }
end
local function editAction(p) return { label = "Edit", args = "edit " .. p.id, form = plantForm(p) } end
local function deleteAction(p) return { label = "Delete", args = "rm " .. p.id, danger = true } end

-- A plant's row, the same on the card and on the page: "Kitchen, every 7 days".
local function row(p)
  local late = daysUntil(p.due) < 0
  return {
    title = p.name,
    detail = (p.place ~= "" and (p.place .. ", every ") or "Every ") .. (p.every == 1 and "day" or p.every .. " days"),
    trailing = when(p.due), color = late and "warn" or nil,
  }
end

local function thirstyRow(p, menu)
  local r = row(p)
  r.done = false
  r.tap = { args = "water " .. p.id, label = "Water it" }
  if menu then r.menu = { { label = "Ask tomorrow", args = "later " .. p.id }, editAction(p), deleteAction(p) } end
  return r
end

local function nextWords(p)
  local w = when(p.due)
  if w:match("^In ") or w == "Tomorrow" then w = w:lower() end
  return "Next: " .. cut(p.name, 30) .. ", " .. w
end

-- [keep]: the plant just watered on the card, and [at] the place it had: it stays there, so nothing moves
-- under the finger.
local function fillWidget(plants, keep, at)
  if not widget then return end
  local rows = {}
  local function watered(p)
    local r = row(p)
    r.done, r.trailing, r.color, r.tap = true, "Watered", nil, { args = "dry " .. p.id, label = "Undo" }
    return r
  end
  for _, p in ipairs(plants.thirsty) do
    if #rows < CARD_ROWS then rows[#rows + 1] = thirstyRow(p) end
  end
  for _, p in ipairs(plants.done) do
    if p.id == keep then
      table.insert(rows, math.min(at, #rows + 1), watered(p))
      rows[CARD_ROWS + 1] = nil
    end
  end
  -- Those watered earlier only when none is left: they would count in "+3 more".
  for _, p in ipairs(#plants.thirsty == 0 and plants.done or {}) do
    if #rows < CARD_ROWS and p.id ~= keep then rows[#rows + 1] = watered(p) end
  end
  -- The count is in the title: as a big line it would leave room for one row only.
  local n, title, footer = #plants.thirsty, "Plants", nil
  if n > 0 then
    title = "Water " .. n .. " today"
  elseif #plants.done > 0 then
    title, footer = "All watered", plants.waiting[1] and nextWords(plants.waiting[1])
  end
  widget.show{
    title = title, icon = "potted_plant", color = "good",
    items = rows, footer = footer,
    empty = #plants.all == 0 and "No plants yet. Tap + to add one" or "Nothing to water today",
    emptyDetail = #plants.waiting > 0 and nextWords(plants.waiting[1]) or nil,
    tap = { args = "list", page = "plugin", label = "Open the list" },
    button = { icon = "add", tap = { args = "add", label = "Add a plant", form = plantForm() } },
    -- A change on another card, or typed, fills only that card or the first one. So the content is old
    -- after 15 minutes, and at midnight at the latest.
    staleAfter = math.max(60, math.min(900, midnight - os.time())),
  }
end

-- [undo]: the words that take the last change back. [most]: how many rows a list shows.
local function thePage(plants, undo, most)
  most = most or ROWS
  local cards, first, later = {}, {}, {}
  local function more(list) return #list > most and "And " .. (#list - most) .. " more" or nil end
  for i = 1, math.min(most, #plants.thirsty) do first[i] = thirstyRow(plants.thirsty[i], true) end
  for i = 1, math.min(most, #plants.waiting) do
    local p = plants.waiting[i]
    local r = row(p)
    r.menu = { editAction(p), deleteAction(p) }
    if p.last ~= today then table.insert(r.menu, 1, { label = "Water now", args = "water " .. p.id })
    elseif p.before then table.insert(r.menu, 1, { label = "Not watered today", args = "dry " .. p.id }) end
    later[i] = r
  end
  if #plants.all == 0 then
    cards[1] = { kind = "list", items = {}, empty = "No plants yet. Tap Add to add one" }
  else
    cards[1] = {
      kind = "list", title = "To water today", badge = #first > 0 and tostring(#plants.thirsty) or nil, items = first,
      empty = "Nothing to water today", footer = more(plants.thirsty),
    }
    if #later > 0 then
      cards[2] = { kind = "list", title = "Later", badge = tostring(#plants.waiting), items = later, footer = more(plants.waiting) }
    end
  end
  local buttons = { { label = "Add", icon = "add", args = "add", form = plantForm() } }
  if undo then buttons[#buttons + 1] = { label = "Undo", icon = "undo", args = undo } end
  if #plants.thirsty > 1 then buttons[#buttons + 1] = { label = "Water all", icon = "water_drop", args = "water all" } end
  local desc = {
    title = "Plants",
    subtitle = #plants.all > 0 and plural(#plants.all, "plant", "plants") or nil,
    cards = cards, buttons = buttons, refresh = { args = "list" },
    staleAfter = math.max(60, midnight - os.time()),
  }
  if most > 10 and #json.encode(json.encode(desc)) > PAGE_BYTES then return thePage(plants, undo, most - 10) end
  return desc
end

-- After a change: the card, and the page it came from; else a line, with Undo.
local function after(undo, title, body, keep, at)
  local plants = load()
  fillWidget(plants, keep, at)
  if started == "page" and page.show(thePage(plants, undo)) then return end
  if event and event.widget then return end
  return log(title, body, undo and { actions = { { label = "Undo", args = undo } } } or nil)
end

-- ---- what to do -------------------------------------------------------------------------------------------

local word = (args[1] or ""):lower()
local plants = load()

if started == "widget" then return fillWidget(plants) end

if word == "" or word == "list" and not args[2] then
  fillWidget(plants)
  if word == "list" and page.show(thePage(plants)) then return end
  if #plants.all == 0 then return log("No plants yet", "To add one: plants add 7 Fern", { copy = "plants add 7 Fern" }) end
  local rows = {}
  for i, p in ipairs(plants.all) do
    if i > 50 then break end
    rows[i] = { p.name, p.due < today and fmt.color("warn", when(p.due)) or when(p.due) }
  end
  local n = #plants.thirsty
  return log(n == 0 and "Nothing to water today" or plural(n, "plant wants", "plants want") .. " water today", fmt.table(rows, { align = "lr" }))
end

-- The words of a tap: with the number of a plant.
local p = tapped and byId(plants, args[2]) or nil

-- A name, from a form or typed: nil and why when it can't be used. [id] is the plant that has it now.
local function checked(text, id)
  local name = cut(oneLine(text), NAME_MAX)
  if name == "" then return nil, "Required" end
  local other = byName(plants, name)
  if other and other.id ~= id then return nil, "Already in the list" end
  return name
end

if (word == "add" or word == "edit" and tapped) and values then
  local name, why = checked(values.name, word == "edit" and math.tointeger(tonumber(args[2])) or nil)
  if not name then return form.error(why, "name") end
  local every = math.tointeger(tonumber(values.every))
  if not every or every < 1 or every > DAYS_MAX then return form.error("From 1 to " .. DAYS_MAX, "every") end
  if not timeOf(values.last) then return form.error("Not a day", "last") end
  local place = cut(oneLine(values.place), PLACE_MAX)
  if word == "edit" then
    if not p then return form.error("This plant was deleted") end
    -- Another day for its last water: there is nothing to take back then, and no "ask tomorrow".
    db.exec("UPDATE plant SET name = ?, place = ?, every = ?, last = ? WHERE id = ?", { name, place, every, values.last, p.id })
    if values.last ~= p.last then db.exec("UPDATE plant SET before = NULL, later = '' WHERE id = ?", { p.id }) end
    return after(nil, "Changed " .. name)
  end
  if #plants.all >= MAX then return form.error("There are " .. MAX .. " plants already") end
  db.exec("INSERT INTO plant (name, place, every, last) VALUES (?, ?, ?, ?)", { name, place, every, values.last })
  return after(nil, "Added " .. name)
end

if word == "add" then
  local every = math.tointeger(tonumber(args[2]))
  if not every or every < 1 or every > DAYS_MAX or not args[3] then
    return log("Usage: plants add <days> <name>", "Such as plants add 7 Fern, for every 7 days")
  end
  local name, why = checked(table.concat(args, " ", 3))
  if not name then return log(why .. ": " .. table.concat(args, " ", 3)) end
  if #plants.all >= MAX then return log("There are " .. MAX .. " plants already") end
  local id = db.exec("INSERT INTO plant (name, every, last) VALUES (?, ?, ?)", { name, every, today }).id
  return after("rm " .. id, "Added " .. name, "Next water: " .. when(plus(today, every)))
end

if word == "water" and args[2] then
  local name = table.concat(args, " ", 2)
  if key(name) == "all" then
    if #plants.thirsty == 0 then return after(nil, "Nothing to water today") end
    local at = water(plants.thirsty)
    return after("dryall " .. at, "Watered " .. plural(#plants.thirsty, "plant", "plants"))
  end
  p = p or not tapped and byName(plants, name)
  if not p then
    if tapped then return after(nil, "This plant was deleted") end
    return log("No plant called " .. name, "'plants' lists them", { copy = "plants" })
  end
  if p.last == today then return after(nil, p.name .. " got water today already") end
  local at = 1
  for i, other in ipairs(plants.thirsty) do if other.id == p.id then at = i end end
  water({ p })
  return after("dry " .. p.id, "Watered " .. p.name, "Next: " .. when(plus(today, p.every)), event and event.widget and p.id, at)
end

if tapped and word == "dry" then
  -- An Undo in the log can be older than today.
  if p and (p.last ~= today or not p.before) then return after(nil, "Nothing to undo: " .. p.name .. " wasn't watered today") end
  if p then db.exec("UPDATE plant SET last = before, before = NULL WHERE id = ?", { p.id }) end
  return after(nil, p and (p.name .. " wasn't watered") or "This plant was deleted")
end

if tapped and word == "dryall" then
  local n = db.exec("UPDATE plant SET last = before, before = NULL WHERE at = ? AND last = ? AND before IS NOT NULL",
    { math.tointeger(tonumber(args[2])) or 0, today }).changes
  return after(nil, n == 0 and "Nothing to undo: that was another day" or plural(n, "plant wasn't", "plants weren't") .. " watered")
end

if tapped and word == "later" then
  if p then db.exec("UPDATE plant SET later = ? WHERE id = ?", { plus(today, 1), p.id }) end
  return after(p and ("now " .. p.id) or nil, p and ("Tomorrow: " .. p.name) or "This plant was deleted")
end
if tapped and word == "now" then
  if p then db.exec("UPDATE plant SET later = '' WHERE id = ?", { p.id }) end
  return after(nil, p and ("Today: " .. p.name) or "This plant was deleted")
end

if tapped and word == "rm" then
  db.exec("DELETE FROM plant WHERE gone > 0 AND gone < ?", { os.time() - KEEP })
  if p then db.exec("UPDATE plant SET gone = ? WHERE id = ?", { os.time(), p.id }) end
  return after(p and ("back " .. p.id) or nil, p and ("Deleted " .. p.name) or "This plant was deleted")
end
if tapped and word == "back" then
  local old = db.query("SELECT id, name FROM plant WHERE id = ? AND gone > 0", { math.tointeger(tonumber(args[2])) })[1]
  -- Its name may be another plant's by now.
  if old and byName(plants, old.name) then return after(nil, old.name .. " is in the list") end
  if old then db.exec("UPDATE plant SET gone = 0 WHERE id = ?", { old.id }) end
  return after(nil, old and ("Brought back " .. old.name) or "Nothing to bring back")
end

return log("Usage: plants [<word> …]", "list\nadd <days> <name>, such as plants add 7 Fern\nwater <name>, or water all")
