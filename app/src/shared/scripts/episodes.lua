-- episodes.lua: which episode comes next in each series you watch: a tap says you watched it. No network.
-- @command
-- @desc Which episode comes next in each series you watch: a tap on the card says you watched it. A page with what you watched when. episodes [<name>|add <name> [s2e5]|seen <name>]
-- @usage [<name>|add <name> [s2e5]|seen <name>|list]
-- @title Episodes
-- @icon live_tv
-- @author Kolahal
-- @version 1.0
-- @widget list 4x2
-- @page list
-- @tags series, tv, shows, seasons, watching, anime, podcast
-- @requires 1.16.0
--
-- Usage:
--   episodes                      the series you watch, each with its next episode
--   episodes dark matter          where you are in Dark Matter; the start of a name is enough
--   episodes seen dark            you watched its next episode
--   episodes add Dark s2e5        add one, whose next episode is the fifth of season 2
--   gui episodes                  the page
--
-- The widget has the series you watch, the one you watched last on top, each with the episode that comes
-- next. A tap on a row ticks that episode off, and the row goes on to the one after it. The + adds a series, and a
-- tap elsewhere opens the page.
--
-- A series can have how many episodes its season has: the last one is then followed by the first of the next
-- season. Without it, a long-press offers Next season. A series without seasons has none: "E143".
--
-- On the page, a long-press on a row opens it, with the days you watched each episode, or ends it. Undo takes the
-- last change back. Finished has the ones you ended, and New season there takes one up again.
--
-- Nothing is fetched: it doesn't know when an episode comes out. The series are kept in the plugin's own database.

local MAX, NAME_MAX, ROWS, CARD_ROWS = 200, 60, 60, 12
local PAGE_BYTES = 58000
local WATCHING, FINISHED = 1, 2
-- A deleted series can be brought back for a day, then it is gone.
local KEEP = 86400

local started = event and event.name
local values = event and event.values
local tapped = started == "page" or started == "action"

local function oneLine(s) return ((tostring(s or ""):gsub("%s+", " ")):gsub("^ ", ""):gsub(" $", "")) end
local function key(s) return oneLine(s):lower() end
local function cut(s, n)
  if (utf8.len(s) or #s) <= n then return s end
  return s:sub(1, (utf8.len(s) and utf8.offset(s, n) or n) - 1) .. "…"
end
local function whole(v) return math.tointeger(tonumber(v)) end
local function plural(n, one, many) return n .. " " .. (n == 1 and one or many) end

-- ---- its database -----------------------------------------------------------------------------------------

-- season and episode are those of the next one; season is 0 for a series without seasons. count is how many
-- episodes the season has, or 0. at is when it was last watched or added. gone is when it was deleted, or 0.
-- seen has each episode watched, with the season's count then, so that Undo can bring all of it back.
if db.query("PRAGMA user_version")[1].user_version == 0 then
  db.transaction(function()
    db.exec("CREATE TABLE IF NOT EXISTS show (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, place TEXT NOT NULL DEFAULT '', "
      .. "season INTEGER NOT NULL, episode INTEGER NOT NULL, count INTEGER NOT NULL DEFAULT 0, state INTEGER NOT NULL DEFAULT 1, "
      .. "at INTEGER NOT NULL, gone INTEGER NOT NULL DEFAULT 0)")
    db.exec("CREATE TABLE IF NOT EXISTS seen (id INTEGER PRIMARY KEY AUTOINCREMENT, show INTEGER NOT NULL, season INTEGER NOT NULL, "
      .. "episode INTEGER NOT NULL, count INTEGER NOT NULL, at INTEGER NOT NULL)")
    db.exec("CREATE INDEX IF NOT EXISTS seen_show ON seen (show, id)")
    db.exec("PRAGMA user_version = 1")
  end)
end

local all = db.query("SELECT id, name, place, season, episode, count, state, at FROM show WHERE gone = 0 ORDER BY at DESC, id DESC")
local function byId(id)
  id = whole(id)
  for _, s in ipairs(all) do if s.id == id then return s end end
end
local function load()
  all = db.query("SELECT id, name, place, season, episode, count, state, at FROM show WHERE gone = 0 ORDER BY at DESC, id DESC")
end
local function of(state)
  local out = {}
  for _, s in ipairs(all) do if s.state == state then out[#out + 1] = s end end
  return out
end
-- The series a typed name means: the one of that name, else those that start with it, else those that have it.
local function named(name)
  local want, starts, has = key(name), {}, {}
  if want == "" then return {} end
  for _, s in ipairs(all) do
    local at = key(s.name):find(want, 1, true)
    if key(s.name) == want then return { s } end
    if at == 1 then starts[#starts + 1] = s elseif at then has[#has + 1] = s end
  end
  return #starts > 0 and starts or has
end

local function code(season, episode) return (season > 0 and "S" .. season .. " " or "") .. "E" .. episode end
local function nextOf(s) return code(s.season, s.episode) end

-- Notes that the next episode of [s] was watched, and goes on to the one after it. Changes [s] too.
local function watch(s)
  local now = os.time()
  db.transaction(function()
    db.exec("INSERT INTO seen (show, season, episode, count, at) VALUES (?, ?, ?, ?, ?)", { s.id, s.season, s.episode, s.count, now })
    if s.count > 0 and s.episode >= s.count and s.season > 0 then
      -- The next season has a number of episodes of its own.
      s.season, s.episode, s.count = s.season + 1, 1, 0
    else
      s.episode = s.episode + 1
    end
    s.at = now
    db.exec("UPDATE show SET season = ?, episode = ?, count = ?, at = ? WHERE id = ?", { s.season, s.episode, s.count, now, s.id })
  end)
end

-- Takes the last watched episode of [s] back. Returns whether there was one.
local function unwatch(s)
  local last = db.query("SELECT id, season, episode, count FROM seen WHERE show = ? ORDER BY id DESC LIMIT 2", { s.id })
  if #last == 0 then return false end
  db.transaction(function()
    db.exec("DELETE FROM seen WHERE id = ?", { last[1].id })
    db.exec("UPDATE show SET season = ?, episode = ?, count = ? WHERE id = ?", { last[1].season, last[1].episode, last[1].count, s.id })
  end)
  return true
end

-- ---- the card and the pages -------------------------------------------------------------------------------

local function showForm(s)
  return { title = s and "Edit " .. cut(s.name, 30) or "Add a series", button = s and "Save" or "Add", fields = {
    { name = "name", kind = "text", label = "Name", max = NAME_MAX, value = s and s.name or nil },
    { name = "season", kind = "number", label = "Season", min = 1, max = 999, optional = true, value = not s and 1 or s.season > 0 and s.season or nil },
    { name = "episode", kind = "number", label = "Next episode", min = 1, max = 99999, value = s and s.episode or 1 },
    { name = "count", kind = "number", label = "Episodes in the season", min = 1, max = 99999, optional = true, value = s and s.count > 0 and s.count or nil },
    { name = "place", kind = "text", label = "Where you watch it", max = 30, optional = true, value = s and s.place ~= "" and s.place or nil },
  } }
end

-- What a row says under the name: where it is watched, and how many are left when that is known.
local function detail(s)
  local parts = {}
  if s.place ~= "" then parts[1] = s.place end
  if s.count > 0 then
    local left = s.count - s.episode
    parts[#parts + 1] = left == 0 and "last of the season" or left > 0 and left .. " more after it" or nil
  end
  local text = table.concat(parts, ", ")
  return text ~= "" and text:gsub("^%l", string.upper) or nil
end

local function row(s)
  return { title = s.name, detail = detail(s), trailing = nextOf(s), done = false, tap = { args = "seen " .. s.id, label = "Watched " .. nextOf(s) } }
end

-- [ticked]: the series whose row shows the episode just watched, ticked, for a moment. [list]: the rows in the
-- order they had, so that nothing moves under the finger.
local function fillWidget(ticked, list)
  if not widget then return end
  list = list or of(WATCHING)
  local rows = {}
  for i = 1, math.min(CARD_ROWS, #list) do
    rows[i] = row(list[i])
    if ticked == list[i] then rows[i].done, rows[i].tap = true, nil end
  end
  widget.show{
    title = "Watch next", icon = "live_tv", items = rows, empty = "No series yet. Tap + to add one",
    tap = { args = "list", page = "plugin", label = "Open the list" },
    button = { icon = "add", tap = { args = "add", label = "Add a series", form = showForm() } },
    menu = list[1] and { { label = "Undo the last one", args = "undo" } } or nil,
    -- A change on another card, or typed, fills only that card or the first one.
    staleAfter = 900,
  }
end

local function listPage(state, undo, plain)
  local list, rows = of(state), {}
  for i = 1, math.min(ROWS, #list) do
    local s = list[i]
    local r = row(s)
    r.menu = { { label = "Open", args = "one " .. s.id, page = "plugin" } }
    if not plain then r.menu[2] = { label = "Edit", args = "edit " .. s.id .. " list", form = showForm(s) } end
    if state == WATCHING then
      if s.season > 0 then r.menu[#r.menu + 1] = { label = "Next season", args = "season " .. s.id } end
      r.menu[#r.menu + 1] = { label = "Finished", args = "end " .. s.id }
    else
      r.done, r.trailing, r.detail = nil, nil, "Last watched " .. fmt.day(s.at)
      r.tap = { args = "one " .. s.id, page = "plugin", label = "Open" }
      table.insert(r.menu, 2, { label = s.season > 0 and "New season" or "Watch again", args = "season " .. s.id })
    end
    r.menu[#r.menu + 1] = { label = "Delete", args = "rm " .. s.id, danger = true }
    rows[i] = r
  end
  local week = db.query("SELECT count(*) AS n FROM seen WHERE at > ?", { os.time() - 7 * 86400 })[1].n
  local buttons = {}
  if state == WATCHING then buttons[1] = { label = "Add", icon = "add", args = "add", form = showForm() } end
  if undo then buttons[#buttons + 1] = { label = "Undo", icon = "undo", args = undo } end
  local desc = {
    title = "Episodes", subtitle = week > 0 and plural(week, "episode", "episodes") .. " in the last 7 days" or nil,
    views = { { label = "Watching", args = "list", on = state == WATCHING }, { label = "Finished", args = "ended", on = state == FINISHED } },
    cards = { { kind = "list", items = rows, footer = #list > ROWS and "And " .. (#list - ROWS) .. " more" or nil,
      empty = state == WATCHING and "No series yet. Tap Add to add one" or "Nothing finished yet" } },
    buttons = #buttons > 0 and buttons or nil, refresh = { args = state == WATCHING and "list" or "ended" }, staleAfter = 86400,
  }
  if not plain and #json.encode(json.encode(desc)) > PAGE_BYTES then return listPage(state, undo, true) end
  return desc
end

local function onePage(s)
  local rows = {}
  for i, e in ipairs(db.query("SELECT season, episode, at FROM seen WHERE show = ? ORDER BY id DESC LIMIT " .. ROWS, { s.id })) do
    rows[i] = { title = code(e.season, e.episode), trailing = fmt.day(e.at) }
  end
  local n = db.query("SELECT count(*) AS n FROM seen WHERE show = ?", { s.id })[1].n
  local ended = s.state == FINISHED
  local buttons = { { label = "Edit", icon = "edit", args = "edit " .. s.id .. " one", form = showForm(s) } }
  if not ended then table.insert(buttons, 1, { label = "Watched", icon = "check", args = "seen " .. s.id .. " one" }) end
  if n > 0 and not ended then buttons[3] = { label = "Undo", icon = "undo", args = "unseen " .. s.id .. " one" } end
  return {
    title = s.name, subtitle = s.place ~= "" and s.place or nil,
    cards = {
      { kind = "stat", size = "4x1", icon = "live_tv", value = ended and "Finished" or nextOf(s),
        label = ended and "Last watched " .. fmt.day(s.at) or s.count > 0 and "Next, of " .. s.count .. " in the season" or "Next" },
      { kind = "list", title = "Watched", badge = n > 0 and tostring(n) or nil, items = rows, empty = "Nothing watched since you added it",
        footer = n > ROWS and "And " .. (n - ROWS) .. " earlier" or nil },
    },
    buttons = buttons, refresh = { args = "one " .. s.id }, staleAfter = 86400,
  }
end

-- After a change: the card, and the page it came from; else a line, with Undo.
local function after(undo, title, body, state)
  load()
  fillWidget()
  if started == "page" and page.show(listPage(state or WATCHING, undo)) then return end
  if event and event.widget then return end
  return log(title, body, undo and { actions = { { label = "Undo", args = undo } } } or nil)
end

-- ---- what to do -------------------------------------------------------------------------------------------

local args = args or {}
local word = (args[1] or ""):lower()
local GONE = "This series was deleted"

if started == "widget" then return fillWidget() end

if word == "" or word == "list" and not args[2] then
  fillWidget()
  if word == "list" and page.show(listPage(WATCHING)) then return end
  local list, rows = of(WATCHING), {}
  if #list == 0 then return log("No series yet", "To add one: episodes add Dark s2e5", { copy = "episodes add Dark s2e5" }) end
  for i = 1, math.min(50, #list) do rows[i] = { list[i].name, nextOf(list[i]) } end
  return log("Watch next", fmt.table(rows, { align = "lr" }))
end

local s = tapped and byId(args[2]) or nil

local function watchedLine(done, one) return "Watched " .. done .. " of " .. one.name, "Next: " .. nextOf(one), "unseen " .. one.id end

if tapped then
  if word == "seen" then
    if not s then return after(nil, GONE) end
    local done, list = nextOf(s), of(WATCHING)
    if event.widget then
      -- The tick shows for a moment on the episode watched, then the row goes on to the next one.
      fillWidget(s, list)
      watch(s)
      sleep(900)
      return fillWidget(nil, list)
    end
    watch(s)
    if args[3] == "one" then
      load()
      fillWidget()
      if page.show(onePage(s)) then return end
    end
    local title, body, undo = watchedLine(done, s)
    return after(undo, title, body)
  end
  if word == "undo" then
    local last = db.query("SELECT show FROM seen WHERE show IN (SELECT id FROM show WHERE gone = 0) ORDER BY id DESC LIMIT 1")[1]
    s = last and byId(last.show)
    return after(nil, s and unwatch(s) and "Took back the last episode of " .. s.name or "Nothing to undo")
  end
  if word == "unseen" then
    if not s then return after(nil, GONE) end
    local done = unwatch(s)
    load()
    s = byId(s.id)
    if args[3] == "one" then
      fillWidget()
      return page.show(onePage(s))
    end
    return after(nil, done and nextOf(s) .. " of " .. s.name .. " is next again" or "Nothing to undo")
  end
  if word == "one" then return s and page.show(onePage(s)) or after(nil, GONE) end
  if word == "ended" then return page.show(listPage(FINISHED)) end
  if word == "season" then
    if not s then return after(nil, GONE) end
    local undo = "put " .. table.concat({ s.id, s.season, s.episode, s.count, s.state }, " ")
    db.exec("UPDATE show SET season = ?, episode = 1, count = 0, state = 1, at = ? WHERE id = ?", { s.season > 0 and s.season + 1 or 0, os.time(), s.id })
    return after(undo, s.season > 0 and s.name .. " goes on with season " .. s.season + 1 or s.name .. " starts again")
  end
  if word == "end" then
    if s then db.exec("UPDATE show SET state = 2 WHERE id = ?", { s.id }) end
    return after(s and "put " .. table.concat({ s.id, s.season, s.episode, s.count, s.state }, " ") or nil, s and "Finished " .. s.name or GONE)
  end
  -- Undo of the two above.
  if word == "put" then
    local n = { whole(args[3]), whole(args[4]), whole(args[5]), whole(args[6]) }
    if s and #n == 4 then
      db.exec("UPDATE show SET season = ?, episode = ?, count = ?, state = ? WHERE id = ?", { n[1], n[2], n[3], n[4], s.id })
    end
    return after(nil, s and s.name .. " is as it was" or GONE, nil, n[4])
  end
  if word == "rm" then
    db.transaction(function()
      db.exec("DELETE FROM show WHERE gone > 0 AND gone < ?", { os.time() - KEEP })
      db.exec("DELETE FROM seen WHERE show NOT IN (SELECT id FROM show)")
      if s then db.exec("UPDATE show SET gone = ? WHERE id = ?", { os.time(), s.id }) end
    end)
    return after(s and "bring " .. s.id or nil, s and "Deleted " .. s.name or GONE, nil, s and s.state)
  end
  if word == "bring" then
    local old = db.query("SELECT id, name, state FROM show WHERE id = ? AND gone > 0", { whole(args[2]) })[1]
    if old and #all >= MAX then return after(nil, "There are " .. MAX .. " series already") end
    if old then db.exec("UPDATE show SET gone = 0 WHERE id = ?", { old.id }) end
    return after(nil, old and "Brought back " .. old.name or "Nothing to bring back", nil, old and old.state)
  end
end

if (word == "add" or word == "edit") and values then
  if word == "edit" and not s then return form.error(GONE) end
  local name = cut(oneLine(values.name), NAME_MAX)
  if name == "" then return form.error("Required", "name") end
  for _, other in ipairs(all) do
    if other ~= s and key(other.name) == key(name) then return form.error("Already in the list", "name") end
  end
  local season, episode, count = whole(values.season) or 0, whole(values.episode) or 1, whole(values.count) or 0
  if count > 0 and episode > count then return form.error("The season has " .. plural(count, "episode", "episodes"), "episode") end
  local place = oneLine(values.place)
  if s then
    db.exec("UPDATE show SET name = ?, place = ?, season = ?, episode = ?, count = ? WHERE id = ?", { name, place, season, episode, count, s.id })
    load()
    if args[3] == "one" then
      fillWidget()
      if page.show(onePage(byId(s.id))) then return end
    end
    return after(nil, "Changed " .. name, nil, s.state)
  end
  if #all >= MAX then return form.error("There are " .. MAX .. " series already") end
  db.exec("INSERT INTO show (name, place, season, episode, count, at) VALUES (?, ?, ?, ?, ?, ?)", { name, place, season, episode, count, os.time() })
  return after(nil, "Added " .. name)
end

if word == "add" then
  local text = oneLine(argline):sub(5)
  local name, season, episode = text:match("^(.-) ?[sS](%d+) ?[eE](%d+)$")
  if not name then name, episode = text:match("^(.+) [eE](%d+)$") end
  name = cut(oneLine(name or text), NAME_MAX)
  if name == "" then return log("Usage: episodes add <name> [s2e5]", "Such as episodes add Dark s2e5, or episodes add One Piece e143") end
  season, episode = whole(season) or (episode and 0 or 1), whole(episode) or 1
  if season > 999 or episode < 1 or episode > 99999 then return log("Not an episode: " .. code(season, episode)) end
  for _, other in ipairs(all) do
    if key(other.name) == key(name) then return log(other.name .. " is in the list already", other.state == FINISHED and "It is under Finished on the page" or "Next: " .. nextOf(other)) end
  end
  if #all >= MAX then return log("There are " .. MAX .. " series already") end
  local id = db.exec("INSERT INTO show (name, season, episode, at) VALUES (?, ?, ?, ?)", { name, season, episode, os.time() }).id
  return after("rm " .. id, "Added " .. name, "Next: " .. code(season, episode))
end

local seen = word == "seen"
local wanted = seen and table.concat(args, " ", 2) or table.concat(args, " ")
if wanted == "" then return log("Usage: episodes seen <name>") end
local found = named(wanted)
if #found == 0 then return log("No series called " .. wanted, "'episodes' lists them", { copy = "episodes" }) end
if #found > 1 then
  local list = {}
  for i, one in ipairs(found) do if i <= 10 then list[i] = one.name end end
  return log("Which one?", table.concat(list, "\n"))
end
s = found[1]
if seen then
  if s.state == FINISHED then return log(s.name .. " is finished", "New season on the page takes it up again") end
  local done = nextOf(s)
  watch(s)
  local title, body, undo = watchedLine(done, s)
  return after(undo, title, body)
end
local last = db.query("SELECT season, episode, at FROM seen WHERE show = ? ORDER BY id DESC LIMIT 1", { s.id })[1]
return log(s.name .. (s.state == FINISHED and " is finished" or ": " .. nextOf(s) .. " is next"),
  last and "Watched " .. code(last.season, last.episode) .. ", " .. fmt.day(last.at) or detail(s),
  s.state == WATCHING and { actions = { { label = "Watched", args = "seen " .. s.id } } } or nil)
