-- packing.lua: packing lists you use again and again: tick things off, and clear them for the next trip. No network.
-- @command
-- @desc Packing lists you use again: tick things off on a page, clear them for the next trip, and see on a card what is left before the day. packing [list|<list>|add <item>, <item>]
-- @usage [list|<list>|add <item>, <item>]
-- @title Packing
-- @icon luggage
-- @author Kolahal
-- @version 1.0
-- @widget list 4x2
-- @page list
-- @option list "" The list its card shows, by name. Empty: the next trip
-- @tags packing, list, travel, trip, luggage, checklist, holiday
-- @requires 1.16.0
--
-- Usage:
--   packing                      what is left to pack for the next trip, in the log
--   packing Beach                what is left on that list
--   packing list                 your lists
--   packing add hat, book        adds these to the list for the next trip
--   gui packing                  a page of your lists
--
-- New list takes a name and, if you like, what goes on it with commas between, the day you leave, and a
-- start with the basics: a dozen things most trips need. A tap on a list opens it. There a tap ticks a
-- thing off, or back; Left, under the title, hides what is packed. Add puts more on the list. Start over
-- takes all the ticks away for the next trip and asks for its day. A long-press renames or deletes, and
-- Undo takes back a delete or a clear. A list has up to 60 things.
--
-- Its widget, once you placed it on the widgets page, shows what is left for the next trip: the list
-- with the nearest day from today on, else the one without a day that you used last. A tap packs a
-- thing. It keeps its place with a check mark until you tap another, and a second tap takes it back. +
-- adds to that list, and a tap elsewhere opens it. The list option, on the card's settings page, gives
-- a card a list of its own.
--
-- Nothing is fetched. The lists are kept in its own database, and it needs no access.

local MAX_LISTS, MAX_ITEMS, NAME_MAX, ITEM_MAX = 60, 60, 40, 60
local CARD_ROWS = 12
-- What was deleted can be brought back for a day, then it is gone.
local KEEP = 86400
local BASICS = "Passport or ID, Tickets, Wallet, Keys, Phone charger, Medicine, Toothbrush, Toothpaste, Underwear, Socks, Shirts, Trousers"

local started = event and event.name
local values = event and event.values
local tapped = started == "page" or started == "action"

local now = os.date("*t")
local today = os.date("%Y-%m-%d")
local midnight = os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 })

local function oneLine(s) return ((tostring(s or ""):gsub("%s+", " ")):gsub("^ ", ""):gsub(" $", "")) end
local function key(s) return oneLine(s):lower() end
local function plural(n, one, many) return n .. " " .. (n == 1 and one or many) end

-- [s] cut to [n] characters, never in the middle of a letter.
local function cut(s, n)
  if (utf8.len(s) or #s) <= n then return s end
  local at = utf8.offset(s, n + 1)
  if not utf8.len(s) or not at then at = n + 1 end
  return s:sub(1, at - 1)
end

-- A day as "2026-12-05" at local noon, which keeps clear of the hour that a clock change adds or
-- removes; nil when it isn't a real day.
local function timeOf(date)
  local y, m, d = tostring(date):match("^(%d%d%d%d)-(%d%d)-(%d%d)$")
  if not y then return nil end
  local t = os.time({ year = tonumber(y), month = tonumber(m), day = tonumber(d), hour = 12 })
  return os.date("%Y-%m-%d", t) == date and t or nil
end

-- How many days from today to [day], and that in words: "Today", "Tomorrow", "In 3 days", then the day.
local function daysUntil(day) return math.floor(os.difftime(timeOf(day), timeOf(today)) / 86400 + 0.5) end
local function when(day)
  local n = daysUntil(day)
  if n > 1 and n < 14 then return "In " .. n .. " days" end
  return fmt.day(timeOf(day))
end
-- The same within a sentence: "in 3 days", "Sat 20 Feb".
local function inLine(day)
  local n = daysUntil(day)
  return n >= -1 and n < 14 and when(day):lower() or when(day)
end

-- ---- its database -----------------------------------------------------------------------------------------

-- list: day is the day you leave, or empty; oldday the one before Clear, for Undo; used is when it was
-- last changed. item: done is when it was ticked, or 0; was the same before Clear. gone is when a row was
-- deleted, or 0.
if db.query("PRAGMA user_version")[1].user_version == 0 then
  db.transaction(function()
    db.exec("CREATE TABLE IF NOT EXISTS list (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, day TEXT NOT NULL DEFAULT '', "
      .. "oldday TEXT NOT NULL DEFAULT '', used INTEGER NOT NULL DEFAULT 0, gone INTEGER NOT NULL DEFAULT 0)")
    db.exec("CREATE TABLE IF NOT EXISTS item (id INTEGER PRIMARY KEY AUTOINCREMENT, list INTEGER NOT NULL, name TEXT NOT NULL, "
      .. "done INTEGER NOT NULL DEFAULT 0, was INTEGER NOT NULL DEFAULT 0, gone INTEGER NOT NULL DEFAULT 0)")
    db.exec("CREATE INDEX IF NOT EXISTS item_list ON item (list)")
    db.exec("PRAGMA user_version = 1")
  end)
end

-- Deletes for good what was deleted over a day ago, before anything else is.
local function purge()
  local old = os.time() - KEEP
  db.transaction(function()
    db.exec("DELETE FROM list WHERE gone > 0 AND gone < ?", { old })
    db.exec("DELETE FROM item WHERE (gone > 0 AND gone < ?) OR list NOT IN (SELECT id FROM list)", { old })
  end)
end

-- The lists, each with how many things it has and how many are packed: those with a day to come first, the
-- nearest day first, then those without a day and those whose day has passed, the last used first.
local function load()
  local lists = db.query("SELECT id, name, day, used, (SELECT count(*) FROM item WHERE list = list.id AND gone = 0) AS total, "
    .. "(SELECT count(*) FROM item WHERE list = list.id AND gone = 0 AND done > 0) AS packed FROM list WHERE gone = 0")
  local function rank(l) return l.day == "" and 2 or l.day >= today and 1 or 3 end
  table.sort(lists, function(a, b)
    if rank(a) ~= rank(b) then return rank(a) < rank(b) end
    if rank(a) == 1 and a.day ~= b.day then return a.day < b.day end
    if a.used ~= b.used then return a.used > b.used end
    return a.id > b.id
  end)
  return lists
end

local function itemsOf(l) return db.query("SELECT id, name, done FROM item WHERE list = ? AND gone = 0 ORDER BY id", { l.id }) end
local function byId(lists, id)
  id = math.tointeger(tonumber(id))
  for _, l in ipairs(lists) do if l.id == id then return l end end
end
local function byName(lists, name)
  for _, l in ipairs(lists) do if key(l.name) == key(name) then return l end end
end
-- The list for the next trip: the first, unless its day has passed.
local function nextOf(lists)
  local l = lists[1]
  return l and (l.day == "" or l.day >= today) and l or nil
end
local function touch(id) db.exec("UPDATE list SET used = ? WHERE id = ?", { os.time(), id }) end

-- What [text] names, split at commas, each once and none that [have] has already.
local function split(text, have)
  local out, seen = {}, {}
  for _, i in ipairs(have or {}) do seen[key(i.name)] = true end
  for part in (text or ""):gmatch("[^,;\n]+") do
    local name = cut(oneLine(part), ITEM_MAX)
    if name ~= "" and not seen[key(name)] then
      seen[key(name)] = true
      out[#out + 1] = name
    end
  end
  return out
end

-- Puts what [text] names on the list with this [id]. Returns the names, or nil and why not.
local function put(id, text)
  local have = db.query("SELECT name FROM item WHERE list = ? AND gone = 0", { id })
  local names = split(text, have)
  if #names == 0 then return nil, #split(text) == 0 and "Required" or "Already in the list" end
  if #have + #names > MAX_ITEMS then return nil, "A list has at most " .. MAX_ITEMS .. " things" end
  local rows = {}
  for i, name in ipairs(names) do rows[i] = { id, name } end
  db.batch("INSERT INTO item (list, name) VALUES (?, ?)", rows)
  touch(id)
  return names
end

-- ---- the forms --------------------------------------------------------------------------------------------

local function dayField(day)
  return { name = "day", kind = "date", label = "You leave on", optional = true, value = day and day ~= "" and day or nil }
end
local function newList()
  return { label = "New list", args = "new", form = { title = "New list", button = "Save", fields = {
    { name = "name", kind = "text", label = "Name", hint = "Beach", max = NAME_MAX },
    { name = "items", kind = "text", label = "Things, with commas", hint = "Towel, sunscreen, book", max = 200, optional = true },
    { name = "basics", kind = "switch", label = "Start with the basics", value = true },
    dayField(),
  } } }
end
local function addItems(l)
  return { label = "Add", args = "put " .. l.id, form = { title = cut("Add to " .. l.name, 40), button = "Add", fields = {
    { name = "items", kind = "text", label = "Things, with commas", hint = "Hat, book", max = 200 },
  } } }
end
local function editList(l)
  return { label = "Edit", args = "edit " .. l.id, form = { title = "Edit the list", button = "Save", fields = {
    { name = "name", kind = "text", label = "Name", max = NAME_MAX, value = l.name }, dayField(l.day),
  } } }
end

-- ---- the card ---------------------------------------------------------------------------------------------

-- [keep]: the thing just ticked on the card. It keeps its place, with a check mark, so nothing moves
-- under the finger and a second tap takes the tick back.
local function fillWidget(lists, keep)
  if not widget then return end
  local own = oneLine(options.list)
  local l
  if own ~= "" then l = byName(lists, own) else l = nextOf(lists) end
  local card = {
    title = l and l.name or "Packing", icon = "luggage", items = {},
    tap = { args = l and ("open " .. l.id) or "list", page = "plugin", label = "Open the list" },
    menu = l and { { label = "All lists", args = "list", page = "plugin" } } or nil,
    button = { icon = "add", tap = l and addItems(l) or newList() },
    -- A change on another card, or typed, fills only that card or the first one. So the content is old
    -- after 15 minutes, and at midnight at the latest.
    staleAfter = math.max(60, math.min(900, midnight - os.time())),
  }
  if not l then
    card.empty = own ~= "" and cut("No list called " .. own, 60) or #lists == 0 and "No lists yet. Tap + to add one" or "No trip to pack for"
    if own == "" and #lists > 0 then card.emptyDetail = "Open a list and tap Start over for the next trip" end
    return widget.show(card)
  end
  for _, i in ipairs(itemsOf(l)) do
    if #card.items < CARD_ROWS and (i.done == 0 or i.id == keep) then
      card.items[#card.items + 1] = {
        title = i.name, done = i.done > 0,
        tap = { args = (i.done > 0 and "untick " or "tick ") .. l.id .. " " .. i.id, label = i.done > 0 and "Take it back" or "Packed" },
      }
    end
  end
  local left = l.total - l.packed
  local day = l.day ~= "" and (", " .. inLine(l.day)) or ""
  if l.total == 0 then
    card.empty, card.emptyDetail = "Nothing on this list yet", "Tap + to add to it"
  else
    -- In the title: as a big line it would leave room for one row only.
    if left > 0 then card.title = left .. " left for " .. cut(l.name, 22) end
    card.footer = l.day ~= "" and "You leave " .. inLine(l.day) or nil
    card.empty, card.emptyDetail = "Everything is packed", l.name .. day
    if left > 0 and l.day ~= "" and daysUntil(l.day) <= 1 then card.color = "warn" end
  end
  return widget.show(card)
end

-- ---- the pages --------------------------------------------------------------------------------------------

local function undoButton(undo) return { label = "Undo", icon = "undo", args = undo } end
local function untilMidnight() return math.max(60, midnight - os.time()) end

local function listsPage(lists, undo)
  local rows = {}
  for i, l in ipairs(lists) do
    rows[i] = {
      title = l.name, detail = l.total == 0 and "Nothing on it yet" or l.packed .. " of " .. l.total .. " packed",
      trailing = l.day ~= "" and when(l.day) or nil,
      tap = { args = "open " .. l.id, page = "plugin", label = "Open" },
      menu = { editList(l), { label = "Delete", args = "rmlist " .. l.id, danger = true,
        form = { title = cut("Delete " .. l.name, 39) .. "?", button = "Delete" } } },
    }
  end
  local add = newList()
  add.icon = "add"
  return {
    title = "Packing",
    cards = { {
      kind = "list", title = #rows > 0 and "Lists" or nil, badge = #rows > 0 and tostring(#rows) or nil, items = rows,
      empty = "No lists yet. Tap New list to add one",
    } },
    buttons = { add, undo and undoButton(undo) or nil }, refresh = { args = "list" }, staleAfter = untilMidnight(),
  }
end

-- A list's page. [view]: "left" hides what is packed.
local function listPage(l, view, undo)
  view = view == "left" and "left" or "all"
  local rows = {}
  for _, i in ipairs(itemsOf(l)) do
    if view == "all" or i.done == 0 then
      local at = l.id .. " " .. i.id .. " " .. view
      rows[#rows + 1] = {
        title = i.name, done = i.done > 0,
        tap = { args = (i.done > 0 and "untick " or "tick ") .. at, label = i.done > 0 and "Take it back" or "Packed" },
        menu = {
          { label = "Rename", args = "name " .. at, form = { title = "Rename", button = "Rename", fields = {
            { name = "name", kind = "text", label = "Name", max = ITEM_MAX, value = i.name },
          } } },
          { label = "Delete", args = "rm " .. at, danger = true },
        },
      }
    end
  end
  local cards, left = {}, l.total - l.packed
  if l.total > 0 then
    cards[1] = {
      kind = "progress", size = "4x1", style = "bar", value = l.packed, max = l.total, text = l.packed .. " of " .. l.total,
      label = left == 0 and "All packed" or left .. " left", color = left == 0 and "good" or nil,
    }
  end
  cards[#cards + 1] = {
    kind = "list", title = l.total > 0 and (view == "left" and "Left" or "Things") or nil, items = rows,
    empty = l.total == 0 and "Nothing on this list yet. Tap Add to add to it" or "Everything is packed",
  }
  local add = addItems(l)
  add.icon, add.args = "add", add.args .. " " .. view
  local buttons = { add }
  if undo then buttons[2] = undoButton(undo) end
  -- Also with nothing packed once the day has passed: it asks for the day of the next trip.
  if l.packed > 0 or (l.day ~= "" and l.day < today) then
    buttons[#buttons + 1] = { label = "Start over", icon = "restart_alt", args = "clear " .. l.id .. " " .. view, form = {
      title = "Start over for the next trip", button = "Start over", fields = { dayField() },
    } }
  end
  local subtitle
  if l.day ~= "" then
    local n = daysUntil(l.day)
    subtitle = (n >= 0 and "You leave " or "You left ") .. ((n < -1 or n > 13) and "on " or "") .. inLine(l.day)
  end
  return {
    title = l.name, subtitle = subtitle,
    cards = cards, buttons = buttons, refresh = { args = "open " .. l.id .. " " .. view }, staleAfter = untilMidnight(),
    views = l.total > 0 and {
      { label = "All", args = "open " .. l.id .. " all", on = view == "all" },
      { label = "Left", args = "open " .. l.id .. " left", on = view == "left" },
    } or nil,
  }
end

-- ---- the log ----------------------------------------------------------------------------------------------

local function logList(l)
  local names = {}
  for _, i in ipairs(itemsOf(l)) do if i.done == 0 then names[#names + 1] = i.name end end
  local day = l.day ~= "" and (", " .. inLine(l.day)) or ""
  if l.total == 0 then return log("Nothing on " .. l.name .. " yet", "gui packing " .. l.name .. " opens it") end
  if #names == 0 then return log("All packed: " .. l.name .. day) end
  return log(#names .. " left for " .. l.name .. day, fmt.list(names))
end

local function logLists(lists)
  if #lists == 0 then return log("No packing lists yet", "gui packing adds one", { copy = "gui packing" }) end
  local rows = {}
  for i, l in ipairs(lists) do
    if i > 50 then break end
    rows[i] = { l.name, l.packed .. " of " .. l.total .. " packed", l.day ~= "" and when(l.day) or "" }
  end
  return log("Packing lists", fmt.table(rows, { align = "lrr" }))
end

-- ---- what to do -------------------------------------------------------------------------------------------

local word = (args[1] or ""):lower()
local lists = load()

if started == "widget" then fillWidget(lists) return end

-- After a change: the card, and the page it came from: the list with this [id], or all lists without one.
local function after(id, line, undo, view, keep)
  lists = load()
  fillWidget(lists, keep)
  local l = byId(lists, id)
  if started == "page" and page.show(l and listPage(l, view, undo) or listsPage(lists, undo)) then return end
  if event and event.widget then return end
  return log(line, nil, undo and { actions = { { label = "Undo", args = undo } } } or nil)
end

if tapped and word == "new" and values then
  local name = cut(oneLine(values.name), NAME_MAX)
  if name == "" then return form.error("Required", "name") end
  if byName(lists, name) then return form.error("Already in the list", "name") end
  if #lists >= MAX_LISTS then return form.error("There are " .. MAX_LISTS .. " lists already") end
  if values.day and not timeOf(values.day) then return form.error("Not a day", "day") end
  local things = (values.basics and BASICS .. "," or "") .. (values.items or "")
  if #split(things) > MAX_ITEMS then return form.error("A list has at most " .. MAX_ITEMS .. " things", "items") end
  local id
  db.transaction(function()
    id = db.exec("INSERT INTO list (name, day, used) VALUES (?, ?, ?)", { name, values.day or "", os.time() }).id
    if #split(things) > 0 then put(id, things) end
  end)
  return after(id, "Added " .. name)
end

if tapped and word == "undo" then
  local what, id = args[2], math.tointeger(tonumber(args[3])) or 0
  if what == "list" then
    local old = db.query("SELECT name FROM list WHERE id = ? AND gone > 0", { id })[1]
    -- Its name may be another list's by now.
    if old and byName(lists, old.name) then old = nil end
    if old then db.exec("UPDATE list SET gone = 0 WHERE id = ?", { id }) end
    return after(nil, old and "Brought back " .. old.name or "Nothing to bring back")
  end
  if what == "clear" then
    db.transaction(function()
      db.exec("UPDATE item SET done = was WHERE list = ? AND done = 0", { id })
      db.exec("UPDATE list SET day = oldday WHERE id = ?", { id })
    end)
    return after(id, "Brought the ticks back", nil, args[4])
  end
  local item = db.query("SELECT list FROM item WHERE id = ?", { id })[1]
  if item then db.exec("UPDATE item SET gone = 0 WHERE id = ?", { id }) end
  return after(item and item.list, "Brought back", nil, args[4])
end

-- The other words of its taps, each with a list's number, most with a thing's too, then the page's view.
local TAPS = { open = true, put = true, edit = true, rmlist = true, clear = true, tick = true, untick = true, name = true, rm = true }
if tapped and TAPS[word] then
  local l, id = byId(lists, args[2]), math.tointeger(tonumber(args[3]))
  local view = args[#args]
  if not l then
    if values then return form.error("This list was deleted") end
    return after(nil, "This list was deleted")
  end

  if word == "open" then
    fillWidget(lists)
    if page.show(listPage(l, view)) then return end
    return logList(l)
  end

  if word == "put" and values then
    local names, why = put(l.id, values.items)
    if not names then return form.error(why, "items") end
    return after(l.id, "Added " .. plural(#names, "thing", "things") .. " to " .. l.name, nil, view)
  end

  if word == "edit" and values then
    local name = cut(oneLine(values.name), NAME_MAX)
    if name == "" then return form.error("Required", "name") end
    local other = byName(lists, name)
    if other and other.id ~= l.id then return form.error("Already in the list", "name") end
    if values.day and not timeOf(values.day) then return form.error("Not a day", "day") end
    db.exec("UPDATE list SET name = ?, day = ? WHERE id = ?", { name, values.day or "", l.id })
    return after(nil, "Changed " .. name)
  end

  if word == "rmlist" and values then
    purge()
    db.exec("UPDATE list SET gone = ? WHERE id = ?", { os.time(), l.id })
    return after(nil, "Deleted " .. l.name, "undo list " .. l.id)
  end

  if word == "clear" and values then
    if values.day and not timeOf(values.day) then return form.error("Not a day", "day") end
    db.transaction(function()
      db.exec("UPDATE item SET was = done, done = 0 WHERE list = ?", { l.id })
      db.exec("UPDATE list SET oldday = day, day = ?, used = ? WHERE id = ?", { values.day or "", os.time(), l.id })
    end)
    return after(l.id, "Cleared " .. l.name, "undo clear " .. l.id .. " " .. view, view)
  end

  if (word == "tick" or word == "untick") and id then
    db.exec("UPDATE item SET done = ? WHERE id = ? AND list = ?", { word == "tick" and os.time() or 0, id, l.id })
    touch(l.id)
    -- With what is packed hidden, a tick takes the row away: Undo brings it back.
    local undo = word == "tick" and view == "left" and "untick " .. l.id .. " " .. id .. " left" or nil
    return after(l.id, word == "tick" and "Packed" or "Not packed", undo, view, id)
  end

  if word == "name" and id and values then
    local name = cut(oneLine((tostring(values.name):gsub("[,;]", " "))), ITEM_MAX)
    if name == "" then return form.error("Required", "name") end
    for _, i in ipairs(itemsOf(l)) do
      if i.id ~= id and key(i.name) == key(name) then return form.error("Already in the list", "name") end
    end
    db.exec("UPDATE item SET name = ? WHERE id = ? AND list = ?", { name, id, l.id })
    return after(l.id, "Renamed to " .. name, nil, view)
  end

  if word == "rm" and id then
    purge()
    db.exec("UPDATE item SET gone = ? WHERE id = ? AND list = ?", { os.time(), id, l.id })
    return after(l.id, "Deleted", "undo item " .. id .. " " .. view, view)
  end
end

-- ---- typed, and the page ----------------------------------------------------------------------------------

fillWidget(lists)
if word == "list" and not args[2] then
  if page.show(listsPage(lists)) then return end
  return logLists(lists)
end
if word == "" then
  local l = nextOf(lists)
  if l then return logList(l) end
  return logLists(lists)
end

if word == "add" and args[2] then
  local text = table.concat(args, " ", 2)
  local l = nextOf(lists)
  if not l then return log("No list for a next trip", "gui packing adds one", { copy = "gui packing" }) end
  local names, why = put(l.id, text)
  if not names then return log(why .. ": " .. text) end
  fillWidget(load())
  return log("Added to " .. l.name .. ": " .. table.concat(names, ", "))
end

local name = table.concat(args, " ")
local l = byName(lists, name)
if not l then return log("No list called " .. name, "'packing list' shows them", { copy = "packing list" }) end
if page.show(listPage(l)) then return end
return logList(l)
