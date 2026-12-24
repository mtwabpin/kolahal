-- habits.lua — a checklist of today's habits, each with its streak in days, and a page of the last 30 days. No network.
-- @command
-- @desc Today's habits as a checklist, each with its streak: a widget. gui habits opens a page of the last 30 days. habits [add <name>|rm <n>|done <n>|undo <n>|days]
-- @usage [add <name>|rm <n>|done <n>|undo <n>|days]
-- @title Today's habits
-- @icon checklist
-- @author Kolahal
-- @version 1.7
-- @widget list 4x2
-- @page days
-- @tags habit, streak, checklist
-- @requires 0.5.38
--
-- Usage:
--   habits                      the habits, ticked or not today, with their streaks
--   habits add Floss            add a habit at the end of the list
--   habits rm 2                 remove habit #2, with its streak
--   habits done 2               tick habit #2 for today
--   habits undo 2               take today's tick from habit #2 away
--   habits days                 the page in the log; gui habits opens it
--
-- Its widget, once you placed it on the widgets page, shows a row for each habit: a checkbox, its
-- name and its streak, the days in a row that you did it. A tap on a row ticks it for today, and a
-- second tap takes the tick away, as habits done and habits undo do. At midnight the ticks clear.
-- A streak carries on while today is still open, and ends when a whole day goes by without a tick.
-- Once every habit is ticked, the widget is in the theme's good color. Its content is old at
-- midnight, so the widgets page runs it again when it next shows the card: the new day starts
-- with no ticks. A tap on the card outside its rows opens its page, which shows every habit where
-- the card shows its first 12.
--
-- The page shows today's checklist, each habit with its streak, its longest and how many of the
-- last 30 days it was ticked (a tap ticks a row or takes its tick away; a long-press on a row offers
-- Undo and Remove, which asks first), then a bar for each of the last 30 days with how many habits
-- were ticked, in the good color when all were. Add saves a habit. The page opens with gui habits.
-- A typed command writes to the log, as habits does where no page opens: habits days writes the
-- page there.
--
-- The habits are kept in its own store, with the days each was ticked in the last 60 days and its
-- longest streak, and every widget of it shows the same list. It needs no access. For one habit
-- with a dot for each day, the habit plugin does that.

-- What started this run: the widgets page ("widget"), a tap or a menu ("action"), a page's button,
-- row or form ("page"), or you (nil).
local started = event and event.name
local fromPage = started == "page"

-- A page's list keeps 60 rows: more habits than that would not show there.
local MAX = 60
-- The days kept for each habit, and the days the page shows.
local KEEP, SHOWN = 60, 30

-- The day that was `back` days before today, as "2026-11-14". Noon keeps clear of the hour that a
-- clock change adds or removes.
local now = os.date("*t")
local function noon(back)
  return os.time({ year = now.year, month = now.month, day = now.day - back, hour = 12 })
end
local function day(back) return os.date("%Y-%m-%d", noon(back)) end
local today, yesterday, tomorrow = day(0), day(1), day(-1)
-- The day `n` days after `date` ("2026-11-14").
local function after(date, n)
  local y, m, d = date:match("^(%d+)-(%d+)-(%d+)$")
  return os.date("%Y-%m-%d", os.time({ year = tonumber(y), month = tonumber(m), day = tonumber(d) + n, hour = 12 }))
end

-- An id that no habit had before.
local function newId()
  local id = tonumber(store.get("next")) or 1
  store.set("next", tostring(id + 1))
  return id
end
local function save(list) store.set("habits", #list > 0 and json.encode(list) or nil) end

-- The habits, in the order they were added: { id, name, last, run, days, best }. The id stays with a
-- habit, so a tap on a card or a page drawn before another change still finds the right one; a habit
-- saved up to 1.5 has none, and gets one here. `last` is the last day
-- ticked, and `run` the days in a row up to it: that is all a streak needs. `days` are the days it
-- was ticked in the last 60, for the page, and `best` the longest streak that has ended. A habit
-- from 1.0 has no days: they are its run's.
local function load()
  local ok, list = pcall(json.decode, store.get("habits") or "[]")
  if not ok or type(list) ~= "table" then return {} end
  local kept, given = {}, false
  for _, h in ipairs(list) do
    if type(h) == "table" and type(h.name) == "string" then
      if not h.id then h.id, given = newId(), true end
      local habit = { id = h.id, name = h.name, last = h.last, run = tonumber(h.run) or 0, best = tonumber(h.best) or 0, days = {} }
      if type(h.days) == "table" then
        for _, d in ipairs(h.days) do
          if type(d) == "string" and d >= day(KEEP - 1) then habit.days[#habit.days + 1] = d end
        end
      elseif type(h.last) == "string" then
        for back = math.min(habit.run, KEEP) - 1, 0, -1 do
          local d = after(h.last, -back)
          if d >= day(KEEP - 1) then habit.days[#habit.days + 1] = d end
        end
      end
      kept[#kept + 1] = habit
    end
  end
  if given then save(kept) end
  return kept
end

-- A last tick on tomorrow's day (after a flight west over midnight) counts as today's: the streak that
-- it ends has today in it. One further ahead, from a phone whose date was wrong, doesn't.
local function isDone(h) return h.last == today or h.last == tomorrow end

-- The streak, as the habit plugin counts it: the days in a row, up to today. While today is still
-- open, it counts up to yesterday. A day missed before that ends it.
local function streak(h)
  if isDone(h) or h.last == yesterday then return h.run end
  return 0
end

-- Ticks today. A tick the day after the last one carries the streak on; after a gap it starts at 1,
-- and the streak that ended counts toward the longest.
local function tick(h)
  if isDone(h) then return false end
  if h.last == yesterday then
    h.run = h.run + 1
  else
    if h.run > h.best then h.best = h.run end
    h.run = 1
  end
  h.last = today
  h.days[#h.days + 1] = today
  return true
end

-- Takes today's tick away: the streak is again what it was before the tick. A streak of 1 came
-- from a tick after a gap, so nothing before today is part of it.
local function untick(h)
  if not isDone(h) then return false end
  -- One day, or two when the last tick is on tomorrow's.
  local taken = 0
  for i = #h.days, 1, -1 do
    if h.days[i] == today or h.days[i] == tomorrow then
      table.remove(h.days, i)
      taken = taken + 1
    end
  end
  taken = math.max(1, taken)
  if h.run > taken then h.run, h.last = h.run - taken, yesterday else h.run, h.last = 0, nil end
  return true
end

-- The longest streak: one that ended, the longest in the days kept, or the one going on.
local function longest(h)
  local set, best, run = {}, math.max(h.best, streak(h)), 0
  for _, d in ipairs(h.days) do set[d] = true end
  for back = KEEP - 1, 0, -1 do
    run = set[day(back)] and run + 1 or 0
    if run > best then best = run end
  end
  return best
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

-- Its widget: a row for each habit, with its checkbox, and its streak at the end. A tap on a row
-- runs this plugin again with "done @2" (its id), or "undo @2" once it is ticked, so a tap by mistake
-- is taken back by a second one. A tap elsewhere on the card opens the page. Each widget's content is old
-- at midnight, so the widgets page runs it for the new day as soon as it is seen.
local function fillWidget()
  if not widget then return end
  local rows, ticked = {}, 0
  for i, h in ipairs(list) do
    local done = isDone(h)
    if done then ticked = ticked + 1 end
    rows[i] = {
      title = h.name, trailing = days(streak(h)), done = done,
      tap = done and { args = "undo @" .. h.id, label = "Undo" } or { args = "done @" .. h.id, label = "Done today" },
    }
  end
  local midnight = os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 })
  widget.show{
    title = #list > 0 and ("Today · " .. ticked .. " of " .. #list) or "Today",
    icon = "check",
    color = (#list > 0 and ticked == #list) and "good" or nil,
    items = rows,
    empty = "Type habits add Floss to add a habit",
    tap = { args = "days", page = "plugin", label = "Open the habits" },
    -- A change on another card, or typed, fills only that card or the first one. So the content
    -- is old after 15 minutes, and at midnight at the latest: this card shows the change then.
    staleAfter = math.max(60, math.min(900, midnight - os.time())),
  }
end

-- How many of the last 30 days a habit was ticked.
local function shownDays(h)
  local n = 0
  for _, d in ipairs(h.days) do if d >= day(SHOWN - 1) then n = n + 1 end end
  return n
end

-- The page: each habit, ticked or not today, with how many of the last 30 days it was ticked, its
-- longest streak and its streak (a tap ticks or unticks a row; a long-press offers Undo and Remove,
-- which asks first); then a bar for each of the last 30 days with how many habits were ticked. Add
-- saves a habit. The page is old at midnight, when the ticks clear.
local function pageOf()
  local rows, ticked = {}, 0
  local perDay = {}
  for back = SHOWN - 1, 0, -1 do perDay[day(back)] = 0 end
  for i, h in ipairs(list) do
    local done = isDone(h)
    if done then ticked = ticked + 1 end
    local menu = {}
    if done then menu[#menu + 1] = { label = "Undo", args = "undo @" .. h.id } end
    menu[#menu + 1] = { label = "Remove", args = "rm @" .. h.id, danger = true,
      form = { title = "Remove " .. cut(h.name, 30) .. "?", button = "Remove" } }
    rows[i] = {
      title = h.name, done = done, menu = menu,
      detail = shownDays(h) .. " of the last " .. SHOWN .. " days, longest " .. days(longest(h)),
      trailing = days(streak(h)),
      tap = done and { args = "undo @" .. h.id, label = "Undo" } or { args = "done @" .. h.id, label = "Done today" },
    }
    for _, d in ipairs(h.days) do if perDay[d] then perDay[d] = perDay[d] + 1 end end
  end
  local cards = { { kind = "list", title = #list > 0 and "Today" or nil, items = rows, empty = "No habits yet. Tap Add to add one" } }
  if #list > 0 then
    local points, labels, texts, all = {}, {}, {}, 0
    for back = SHOWN - 1, 0, -1 do
      local n = perDay[day(back)]
      points[#points + 1] = n
      labels[#labels + 1] = back == 0 and "Today" or (os.date("%d %b", noon(back)):gsub("^0", ""))
      texts[#texts + 1] = n .. " of " .. #list
      if n == #list then all = all + 1 end
    end
    cards[2] = {
      kind = "chart", title = "The last " .. SHOWN .. " days", size = "4x2", style = "bars",
      points = points, labels = labels, texts = texts, min = 0, max = #list,
      label = "Habits ticked a day",
      goal = { value = #list, label = "All" },
      zones = { { from = #list, color = "good" } },
      summary = "All " .. #list .. " ticked on " .. all .. " of the last " .. SHOWN .. " days",
    }
  end
  local names = {}
  for i, h in ipairs(list) do names[i] = h.name end
  return {
    title = "Habits",
    subtitle = #list > 0 and (ticked .. " of " .. #list .. " done today") or nil,
    cards = cards,
    refresh = { args = "days" },
    staleAfter = math.max(60, os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 }) - os.time()),
    buttons = { {
      label = "Add", icon = "add", args = "add",
      form = { title = "Add a habit", fields = { { name = "name", kind = "text", label = "Habit", hint = "Floss", max = 80, notIn = names } } },
    } },
  }
end

-- The page. Returns false where no page can open.
local function showPage() return page.show(pageOf()) end

-- The list in the log: a row for each habit, its number the one rm, done and undo take.
local function logList()
  if #list == 0 then
    return log("No habits yet", "'habits add Floss' adds one", { copy = "habits add Floss" })
  end
  local rows, ticked = { { "#", "Habit", "Today", "Streak" } }, 0
  for i, h in ipairs(list) do
    if isDone(h) then ticked = ticked + 1 end
    rows[#rows + 1] = {
      tostring(i), h.name, isDone(h) and fmt.color("good", "✓") or fmt.color("muted", "·"), days(streak(h)),
    }
  end
  log("Habits: " .. ticked .. " of " .. #list .. " done today", fmt.table(rows, { header = true, align = "rllr" }))
end

-- After a change from the page: the page again.
local function again()
  if fromPage then showPage() end
end

local function usage()
  log(fmt.color("muted", "Usage: habits [add|rm|done|undo|days]"), "habits add <name>\nhabits rm|done|undo <n>")
end

-- The habit that `rest` names, and its place in the list: that place, as a person types it, or "@"
-- and its id, as a tap sends it. Nil after logging that there is none (a tap logs nothing).
local function numbered(rest)
  local id = tonumber(rest:match("^@(%d+)$"))
  for i, h in ipairs(list) do if h.id == id then return h, i end end
  local n = tonumber(rest)
  if n and list[n] then return list[n], n end
  if started == nil and id then
    log("No longer in the list")
  elseif started == nil then
    log("No habit #" .. (rest ~= "" and rest or "?"), "'habits' lists them", { copy = "habits" })
  end
  return nil
end

local cmd, rest = (argline or ""):match("^%s*(%S*)%s*(.-)%s*$")

if cmd == "days" then
  fillWidget()
  local p = pageOf()
  if not page.show(p) then page.log(p) end
  return
end

if cmd == "add" then
  local values = (event and event.values) or {}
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
  list[#list + 1] = { id = newId(), name = name, run = 0, best = 0, days = {} }
  save(list)
  fillWidget()
  if fromPage then return again() end
  local n = #list
  return log("Added " .. name .. " as #" .. n, "'habits done " .. n .. "' ticks it today", { copy = "habits done " .. n })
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
  local h = numbered(rest)
  if h then
    local changed = (cmd == "done") and tick(h) or (cmd == "undo" and untick(h))
    if changed then save(list) end
    fillWidget()
    -- A tap logs nothing: the card, or the page, shows the change.
    if started ~= nil then return again() end
    if cmd == "done" then
      if not changed then return log(h.name .. " is already done today") end
      return log(h.name .. " done today", days(streak(h)) .. " in a row")
    end
    if not changed then return log(h.name .. " isn't done today") end
    return log("Took today's tick from " .. h.name)
  end
  -- A tap on a row that is gone (the list changed since the card was drawn) shows the list as it is.
  fillWidget()
  return again()
end

if cmd ~= "" then return usage() end

-- No words: the list. A run for the widgets page fills the widget and logs nothing.
fillWidget()
if started == nil then logList() end
