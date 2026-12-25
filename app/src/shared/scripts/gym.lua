-- gym.lua: your exercises with the weights and reps of last time; a tap notes the same set again. No network.
-- @command
-- @desc Your exercises with the weights and reps of last time: a tap notes the same set again. The one that waited longest is on top, and each has a page with how its weight went. gym [<exercise> [<weight>x<reps> …]]
-- @usage [<exercise> [<weight>x<reps> …]|add <exercise>|list]
-- @title Gym
-- @icon fitness_center
-- @author Kolahal
-- @version 1.0
-- @widget list 4x2
-- @page list
-- @option unit kg|lb What the weights are in
-- @tags gym, workout, training, weights, sets, reps, exercise, strength, fitness
-- @requires 1.16.0
--
-- Usage:
--   gym                          your exercises, each with its last sets
--   gym bench press 60x8 60x7    two sets of bench press: 60 kg, 8 and 7 times. It is added when it is new
--   gym pull-ups x10             a set without a weight
--   gym bench                    the last times of it; the start of its name is enough
--   gui gym                      the page
--
-- The widget has your exercises with the sets of last time. The one that waited longest is on top, so with two or three
-- workouts in turn the next one is there, in the order you did it. Those done today go to the end. A tap on one opens
-- its page, and the + adds one.
--
-- An exercise's page has today's sets over those of last time, with the button for one more like it: at the bench one
-- tap is enough. Other set asks for the weight and the reps. Under them is a line of the heaviest set of each
-- workout. Undo takes the last set back.
--
-- For a plank or another exercise that goes by time, write the seconds as the reps. Nothing is fetched; all is kept in
-- the plugin's own database.

local MAX, NAME_MAX, ROWS, CARD_ROWS = 100, 40, 60, 12
local PAGE_BYTES = 58000
-- What wasn't done for this long isn't part of the training any more: it goes under the rest.
local OLD, KEEP = 45 * 86400, 86400
local MOST = 9999

local started = event and event.name
local values = event and event.values
local tapped = started == "page" or started == "action"
local now = os.time()
local UNIT = options.unit == "lb" and "lb" or "kg"

local function oneLine(s) return ((tostring(s or ""):gsub("%s+", " ")):gsub("^ ", ""):gsub(" $", "")) end
local function key(s) return oneLine(s):lower() end
local function cut(s, n)
  if (utf8.len(s) or #s) <= n then return s end
  return s:sub(1, (utf8.len(s) and utf8.offset(s, n) or n) - 1) .. "…"
end
local function whole(v) return math.tointeger(tonumber(v)) end
local function plural(n, one, many) return n .. " " .. (n == 1 and one or many) end
-- "62.5" and "62,5" to 62.5, and back without a zero too many.
local function weightOf(text)
  local n = tonumber((oneLine(text):gsub(",", ".")))
  return n and n >= 0 and n <= MOST and math.floor(n * 100 + 0.5) / 100 or nil
end
local function plain(n) return (string.format("%.2f", n):gsub("0+$", ""):gsub("%.$", "")) end
local function kilos(n) return n > 0 and plain(n) .. " " .. UNIT or "No weight" end
local function setWords(weight, reps) return weight > 0 and plain(weight) .. " " .. UNIT .. " × " .. reps or "× " .. reps end

local d = os.date("*t", now)
local today = os.date("%Y-%m-%d", now)
local midnight = os.time({ year = d.year, month = d.month, day = d.day + 1, hour = 0 })

-- ---- its database -----------------------------------------------------------------------------------------

-- gone: when an exercise was deleted, or 0. done: a set, on the day it was done.
if db.query("PRAGMA user_version")[1].user_version == 0 then
  db.transaction(function()
    db.exec("CREATE TABLE IF NOT EXISTS exercise (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, added INTEGER NOT NULL, gone INTEGER NOT NULL DEFAULT 0)")
    db.exec("CREATE TABLE IF NOT EXISTS done (id INTEGER PRIMARY KEY AUTOINCREMENT, exercise INTEGER NOT NULL, day TEXT NOT NULL, at INTEGER NOT NULL, "
      .. "weight REAL NOT NULL, reps INTEGER NOT NULL)")
    db.exec("CREATE INDEX IF NOT EXISTS done_exercise ON done (exercise, day)")
    db.exec("PRAGMA user_version = 1")
  end)
end

local all
local function load()
  all = db.query("SELECT e.id, e.name, e.added, (SELECT max(day) FROM done WHERE exercise = e.id) AS day FROM exercise e WHERE e.gone = 0 ORDER BY e.id")
  local sets = {}
  for _, s in ipairs(db.query("SELECT d.exercise, d.at, d.weight, d.reps FROM done d WHERE d.day = (SELECT max(day) FROM done WHERE exercise = d.exercise) ORDER BY d.id")) do
    sets[s.exercise] = sets[s.exercise] or {}
    table.insert(sets[s.exercise], s)
  end
  for _, e in ipairs(all) do
    e.sets = sets[e.id] or {}
    e.at = e.sets[1] and e.sets[1].at or e.added
    e.place = e.day == today and 2 or now - e.at > OLD and 3 or 1
  end
  table.sort(all, function(a, b)
    if a.place ~= b.place then return a.place < b.place end
    -- Of those from long ago the latest is first.
    if a.at ~= b.at then
      if a.place == 3 then return a.at > b.at end
      return a.at < b.at
    end
    return a.id < b.id
  end)
end
load()
local function byId(id)
  id = whole(id)
  for _, e in ipairs(all) do if e.id == id then return e end end
end
local function called(name, but)
  for _, e in ipairs(all) do if e ~= but and key(e.name) == key(name) then return e end end
end

-- Sets in short: "60 kg × 8, 8, 7, then 55 kg × 10".
local function short(sets)
  local parts, weight = {}, nil
  for _, s in ipairs(sets) do
    if s.weight == weight then parts[#parts] = parts[#parts] .. ", " .. s.reps
    else parts[#parts + 1], weight = setWords(s.weight, s.reps), s.weight end
  end
  return table.concat(parts, ", then ")
end

local function note(e, weight, reps)
  local id = db.exec("INSERT INTO done (exercise, day, at, weight, reps) VALUES (?, ?, ?, ?, ?)", { e.id, today, now, weight, reps }).id
  return id
end

-- ---- the card and the pages -------------------------------------------------------------------------------

local function nameForm(e)
  return { title = e and "Rename" or "Add an exercise", button = e and "Save" or "Add", fields = {
    { name = "name", kind = "text", label = "Name", max = NAME_MAX, value = e and e.name or nil } } }
end
local function setForm(e)
  local last = e.sets[#e.sets]
  return { title = cut(e.name, 40), button = "Add the set", fields = {
    { name = "weight", kind = "number", label = "Weight", unit = UNIT, decimals = 2, min = 0, max = MOST, optional = true, value = last and last.weight > 0 and last.weight or nil },
    { name = "reps", kind = "number", label = "Reps", min = 1, max = MOST, value = last and last.reps or 8 },
  } }
end

local function row(e)
  return {
    title = e.name, detail = #e.sets > 0 and cut(short(e.sets), 120) or "No sets yet",
    trailing = e.day == today and "Today" or #e.sets > 0 and fmt.ago(e.at) or nil, color = e.day == today and "good" or nil,
    tap = { args = "one " .. e.id, page = "plugin", label = "Open" },
  }
end

local function setsToday()
  local t = db.query("SELECT count(*) AS n, count(DISTINCT exercise) AS e FROM done WHERE day = ? AND exercise IN (SELECT id FROM exercise WHERE gone = 0)", { today })[1]
  return t.n > 0 and plural(t.n, "set", "sets") .. " of " .. plural(t.e, "exercise", "exercises") .. " today" or nil
end

local function fillWidget()
  if not widget then return end
  local rows = {}
  for i = 1, math.min(CARD_ROWS, #all) do rows[i] = row(all[i]) end
  widget.show{
    title = "Gym", icon = "fitness_center", items = rows, empty = "No exercises yet. Tap + to add one", footer = setsToday(),
    tap = { args = "list", page = "plugin", label = "Open the list" },
    button = { icon = "add", tap = { args = "add", label = "Add an exercise", form = nameForm() } },
    staleAfter = math.max(60, math.min(900, midnight - now + 1)),
  }
end

local function listPage(undo)
  local rows = {}
  for i = 1, math.min(ROWS, #all) do
    local e = all[i]
    rows[i] = row(e)
    rows[i].menu = { { label = "Rename", args = "name " .. e.id, form = nameForm(e) }, { label = "Delete", args = "rm " .. e.id, danger = true } }
  end
  local days, seen = 0, {}
  for _, s in ipairs(db.query("SELECT DISTINCT day FROM done WHERE at > ? AND exercise IN (SELECT id FROM exercise WHERE gone = 0)", { now - 28 * 86400 })) do
    if not seen[s.day] then days, seen[s.day] = days + 1, true end
  end
  local buttons = { { label = "Add", icon = "add", args = "add", form = nameForm() } }
  if undo then buttons[2] = { label = "Undo", icon = "undo", args = undo } end
  local desc = {
    title = "Gym", subtitle = setsToday() or days > 0 and plural(days, "workout", "workouts") .. " in the last 4 weeks" or nil,
    cards = { { kind = "list", items = rows, empty = "No exercises yet. Tap Add to add one", footer = #all > ROWS and "And " .. #all - ROWS .. " more" or nil } },
    buttons = buttons, refresh = { args = "list" }, staleAfter = 900,
  }
  -- Long lists leave the renaming to an exercise's own page.
  if #json.encode(json.encode(desc)) > PAGE_BYTES then for _, r in ipairs(rows) do table.remove(r.menu, 1) end end
  return desc
end

-- The workouts of one exercise, the latest first: { day, at, sets, best }.
local function workouts(e, n)
  local out, by = {}, {}
  for _, s in ipairs(db.query("SELECT id, day, at, weight, reps FROM done WHERE exercise = ? AND day IN (SELECT DISTINCT day FROM done WHERE exercise = ? ORDER BY day DESC LIMIT ?) ORDER BY day DESC, id", { e.id, e.id, n })) do
    local w = by[s.day]
    if not w then
      w = { day = s.day, at = s.at, sets = {}, best = 0, most = 0 }
      by[s.day], out[#out + 1] = w, w
    end
    w.sets[#w.sets + 1] = s
    w.best, w.most = math.max(w.best, s.weight), math.max(w.most, s.reps)
  end
  return out
end

local function onePage(e)
  local list = workouts(e, 40)
  local mine = list[1] and list[1].day == today and list[1] or nil
  local last = mine and list[2] or not mine and list[1] or nil
  -- The set to do next: the same place in last time's workout, else the set just done.
  local count = mine and #mine.sets or 0
  local like = last and last.sets[count + 1] or mine and mine.sets[count] or nil
  local rows, cards = {}, {}
  for i, s in ipairs(mine and mine.sets or {}) do
    if i > 20 then break end
    rows[i] = { title = setWords(s.weight, s.reps), trailing = fmt.clock(s.at), menu = { { label = "Delete", args = "unset " .. s.id .. " " .. e.id, danger = true } } }
  end
  cards[1] = { kind = "list", title = "Today", badge = count > 0 and tostring(count) or nil, items = rows, empty = last and "Nothing yet today" or "No sets yet. Tap Add a set for the first one" }
  if last then
    local then_ = {}
    for i, s in ipairs(last.sets) do
      if i > 20 then break end
      then_[i] = { title = setWords(s.weight, s.reps), color = i == count + 1 and "accent" or nil }
    end
    cards[2] = { kind = "list", title = "Last time, " .. fmt.day(last.at):gsub("^%a+day$", string.lower), items = then_ }
  end
  if #list >= 2 then
    local points, names, texts, heavy = {}, {}, {}, false
    for _, w in ipairs(list) do heavy = heavy or w.best > 0 end
    for i = #list, 1, -1 do
      local w = list[i]
      points[#points + 1] = heavy and w.best or w.most
      names[#names + 1] = (os.date("%d %b", w.at):gsub("^0", ""))
      texts[#texts + 1] = heavy and kilos(w.best) or plural(w.most, "rep", "reps")
    end
    cards[#cards + 1] = { kind = "chart", size = "4x2", title = heavy and "Heaviest set" or "Most reps in a set", points = points, labels = names, texts = texts,
      summary = (heavy and "The heaviest set" or "The most reps in a set") .. " of the last " .. #list .. " workouts, from " .. texts[1] .. " to " .. texts[#texts] }
  end
  if #list > (mine and 2 or 1) then
    local before = {}
    for i = mine and 3 or 2, math.min(#list, 22) do before[#before + 1] = { title = fmt.day(list[i].at), detail = cut(short(list[i].sets), 120) } end
    cards[#cards + 1] = { kind = "list", title = "Before", items = before }
  end
  local buttons = {}
  if like then buttons[1] = { label = cut(setWords(like.weight, like.reps):gsub("^× (%d+)$", "%1 reps"), 24), icon = "add", args = "set " .. e.id .. " " .. plain(like.weight) .. " " .. like.reps } end
  buttons[#buttons + 1] = { label = like and "Other set" or "Add a set", icon = not like and "add" or "edit", args = "set " .. e.id, form = setForm(e) }
  if count > 0 then buttons[#buttons + 1] = { label = "Undo", icon = "undo", args = "unset " .. mine.sets[count].id .. " " .. e.id } end
  return { title = e.name, subtitle = list[1] and plural(#list, "workout", "workouts") .. (#list == 40 and " or more" or "") or nil, cards = cards, buttons = buttons,
    refresh = { args = "one " .. e.id }, staleAfter = 3600 }
end

-- After a change: the card, and the page of the exercise or the list; else a line, with Undo.
local function after(title, body, undo, e)
  load()
  fillWidget()
  if started == "page" then return page.show(e and onePage(byId(e.id)) or listPage(undo)) end
  if event and event.widget then return end
  return log(title, body, undo and { actions = { { label = "Undo", args = undo } } } or nil)
end

-- ---- what to do -------------------------------------------------------------------------------------------

args = args or {}
local word = (args[1] or ""):lower()
local GONE = "This exercise was deleted"

if started == "widget" then return fillWidget() end

if word == "" or word == "list" and not args[2] then
  fillWidget()
  if word == "list" and page.show(listPage()) then return end
  if #all == 0 then return log("No exercises yet", "Such as gym bench press 60x8", { copy = "gym bench press 60x8" }) end
  local rows = {}
  for i = 1, math.min(50, #all) do rows[i] = { all[i].name, #all[i].sets > 0 and cut(short(all[i].sets), 40) or "", all[i].day == today and "Today" or #all[i].sets > 0 and fmt.ago(all[i].at) or "" } end
  return log(setsToday() or "Gym", fmt.table(rows, { align = "llr" }))
end

if tapped then
  local e = byId(args[2])
  if word == "one" then return page.show(e and onePage(e) or listPage()) end
  if word == "set" then
    if not e then return values and form.error(GONE) or after(GONE) end
    local weight, reps = weightOf(args[3] or 0), whole(args[4])
    if values then weight, reps = weightOf(values.weight or 0), whole(values.reps) end
    if not weight then return form.error("Not a weight", "weight") end
    if not reps or reps < 1 or reps > MOST then return values and form.error("Required", "reps") or after("Not a set") end
    note(e, weight, reps)
    return after(e.name .. ": " .. setWords(weight, reps), nil, nil, e)
  end
  if word == "unset" then
    local ids = {}
    for i = 2, #args - 1 do ids[#ids + 1] = whole(args[i]) end
    for _, id in ipairs(ids) do db.exec("DELETE FROM done WHERE id = ?", { id }) end
    e = byId(args[#args])
    return after(e and "Took it back" or GONE, nil, nil, e)
  end
  if word == "rm" then
    db.transaction(function()
      db.exec("DELETE FROM exercise WHERE gone > 0 AND gone < ?", { now - KEEP })
      db.exec("DELETE FROM done WHERE exercise NOT IN (SELECT id FROM exercise)")
      if e then db.exec("UPDATE exercise SET gone = ? WHERE id = ?", { now, e.id }) end
    end)
    return after(e and "Deleted " .. e.name or GONE, nil, e and "bring " .. e.id or nil)
  end
  if word == "bring" then
    db.exec("UPDATE exercise SET gone = 0 WHERE id = ?", { whole(args[2]) or 0 })
    return after("Brought it back")
  end
  if (word == "name" or word == "add") and values then
    if word == "name" and not e then return form.error(GONE) end
    local name = cut(oneLine(values.name), NAME_MAX)
    if name == "" then return form.error("Required", "name") end
    if called(name, e) then return form.error("Already in the list", "name") end
    if e then
      db.exec("UPDATE exercise SET name = ? WHERE id = ?", { name, e.id })
      return after("Renamed to " .. name)
    end
    if #all >= MAX then return form.error("There are " .. MAX .. " exercises already") end
    db.exec("INSERT INTO exercise (name, added) VALUES (?, ?)", { name, now })
    return after("Added " .. name)
  end
end

-- "bench press 60x8 60x7": the sets are the words at the end. "60kgx8" and "60 x 8" are the same.
local text = oneLine(argline):gsub("(%d) ?[kK][gG]", "%1"):gsub("(%d) ?[lL][bB]s?", "%1"):gsub("×", "x"):gsub("(%d) ?[xX] (%d)", "%1x%2")
if word == "add" then text = oneLine(text:sub(4)) end
local sets = {}
while true do
  local rest, weight, reps = text:match("^(.-) ?([%d.,]*)[xX](%d+)$")
  if not rest or rest ~= "" and text:sub(#rest + 1, #rest + 1) ~= " " then break end
  weight, reps = weight == "" and 0 or weightOf(weight), whole(reps)
  if not weight or not reps or reps < 1 or reps > MOST then return log("Not a set: " .. text:sub(#rest + 1), "Such as 60x8, or x10 without a weight") end
  table.insert(sets, 1, { weight = weight, reps = reps })
  text = oneLine(rest)
end
if text == "" then return log("Usage: gym <exercise> [<weight>x<reps> …]", "Such as gym bench press 60x8 60x7") end
if #sets > 20 then return log("At most 20 sets at once") end

local e = called(text)
if not e and word ~= "add" then
  local found = {}
  for _, x in ipairs(all) do if key(x.name):find(key(text), 1, true) == 1 then found[#found + 1] = x end end
  if #found > 1 then
    local list = {}
    for i, x in ipairs(found) do if i <= 10 then list[i] = x.name end end
    return log("Which one?", table.concat(list, "\n"))
  end
  e = found[1]
  if not e and #sets == 0 then return log("No exercise called " .. text, "To add it: gym add " .. text, { copy = "gym add " .. text }) end
end
if word == "add" and #sets == 0 and e then return log(e.name .. " is in the list already") end
if not e then
  if #all >= MAX then return log("There are " .. MAX .. " exercises already") end
  local name = cut(text, NAME_MAX)
  e = { id = db.exec("INSERT INTO exercise (name, added) VALUES (?, ?)", { name, now }).id, name = name }
  if #sets == 0 then return after("Added " .. name, "To note a set: gym " .. name:lower() .. " 60x8", "rm " .. e.id) end
end
if #sets > 0 then
  local ids = {}
  for i, s in ipairs(sets) do ids[i] = note(e, s.weight, s.reps) end
  return after(e.name .. ": " .. short(sets), nil, "unset " .. table.concat(ids, " ") .. " " .. e.id)
end
local lines = {}
for i, w in ipairs(workouts(e, 10)) do lines[i] = { fmt.day(w.at), cut(short(w.sets), 60) } end
return log(e.name, #lines > 0 and fmt.table(lines) or "No sets yet")
