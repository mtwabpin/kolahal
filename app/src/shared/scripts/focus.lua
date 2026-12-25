-- focus.lua — work for 25 minutes, then a break: what is left, today's rounds and the week's, and a notification when the time is up. No network.
-- @command
-- @desc Work for 25 minutes, then a break: a widget with the time left, today's rounds and the week's, and a notification when the time is up. focus [start|stop|skip]
-- @usage [start [<minutes>]|stop|skip]
-- @title Focus
-- @icon timer
-- @author Kolahal
-- @version 1.1
-- @widget countdown 2x2
-- @page page
-- @uses schedule
-- @notify
-- @option work 25 [number 5..180 minutes] Work in a round
-- @option break 5 [number 5..60 minutes] A break
-- @option long 15 [number 5..120 minutes] The long break
-- @option every 4 [number 0..20 rounds] A long break after this many rounds; 0 for none
-- @tags focus, timer, work, break, rounds
-- @requires 1.18.0
--
-- Usage:
--   focus               what is on, and the rounds
--   focus start         start a round
--   focus start 45      start one of 45 minutes
--   focus stop          stop the round (it doesn't count), or the break
--   focus skip          end the break
--   gui focus           the page
--
-- A tap on the widget starts a round. While one is on, it shows the time left, and a tap opens the page,
-- which has Stop. When the round is over, the break starts by itself, and a notification says so. When the
-- break is over, another says that, and its Start button begins the next round: none begins by itself.
-- The times are the plugin's options, such as plugin set focus work 50. A break has at least 5 minutes,
-- as Kolahal keeps two runs that a plugin sets for itself 5 minutes apart.
--
-- For the notification, switch on the plugin's notifications (plugin notify focus on); without them the
-- end is a line in the log. It comes on the minute with allow alarms. Without that, Android may hold it
-- back, for up to an hour on a phone that lies still: the notification then says how long ago it was, and the
-- break starts when you are told. The time on the widget is right in either case.
--
-- A round counts on the day it ends. The rounds are kept in the plugin's own database; a week starts
-- on Monday. It doesn't turn on Do not disturb and blocks no app.

local started = event and event.name
local now = os.time()
local date = os.date("*t", now)

local function minutesOf(text, default, low, high)
  local n = tonumber(text)
  if not n or n ~= n then return default end
  return math.floor(math.max(low, math.min(high, n)))
end
local WORK = minutesOf(options.work, 25, 5, 180)
local BREAK = minutesOf(options["break"], 5, 5, 60)
local LONG = minutesOf(options.long, 15, 5, 120)
local EVERY = minutesOf(options.every, 4, 0, 20)

local function day(back) return os.date("%Y-%m-%d", os.time({ year = date.year, month = date.month, day = date.day - back, hour = 12 })) end
local function span(minutes) return fmt.duration(minutes * 60) end
local function count(n) return n == 1 and "1 round" or n .. " rounds" end

db.exec("CREATE TABLE IF NOT EXISTS rounds (ends INTEGER PRIMARY KEY, day TEXT NOT NULL, minutes INTEGER NOT NULL)")
-- What is on: one row, or none. A change names the row it saw, so that of two runs at once one alone acts.
db.exec("CREATE TABLE IF NOT EXISTS running (one INTEGER PRIMARY KEY, phase TEXT, starts INTEGER, ends INTEGER)")

local function running()
  local r = db.query("SELECT phase, starts, ends FROM running")[1]
  return r and { phase = r.phase, starts = math.floor(r.starts), ends = math.floor(r.ends) } or nil
end
local function rounds(from)
  local r = db.query("SELECT count(*) AS n, sum(minutes) AS m FROM rounds WHERE day >= ?", { from })[1]
  return math.floor(r.n), math.floor(r.m or 0)
end

-- The run that says the time is up. Without its switch the clock still runs, and nothing tells you.
local function wake(at)
  if allowed("schedule") then schedule.at(at, { id = "end", args = "end" }) end
end
local function begin(phase, from, minutes)
  db.exec("INSERT OR REPLACE INTO running VALUES (1, ?, ?, ?)", { phase, from, from + minutes * 60 })
  wake(from + minutes * 60)
end

-- Says it in a notification, or in the log while those are off.
local function tell(title, body, label, words)
  local shown = notify(title, body, { actions = { { label = label, args = words } } })
  store.set("quiet", not shown and "1" or nil)
  if not shown then log(title, body, { actions = { { label, words } } }) end
end

-- Ends what is over. It is the planned run that does it, or any other that comes first.
local function settle()
  local r = running()
  -- The clock was set back: how much of it is done can't be known, so it begins again.
  if r and now < r.starts - 60 then return begin(r.phase, now, math.floor((r.ends - r.starts) / 60 + 0.5)) end
  -- An alarm may come a moment early.
  if not r or now < r.ends - 2 then return end
  local late = now - r.ends
  local mine = false
  db.transaction(function()
    mine = db.exec("DELETE FROM running WHERE phase = ? AND ends = ?", { r.phase, r.ends }).changes == 1
    if mine and r.phase == "work" then
      db.exec("INSERT OR REPLACE INTO rounds VALUES (?, ?, ?)",
        { r.ends, os.date("%Y-%m-%d", r.ends), math.floor((r.ends - r.starts) / 60 + 0.5) })
    end
  end)
  if not mine then return end
  store.set("late", late >= 60 and tostring(late) or nil)
  local note = late >= 60 and ("It ended " .. fmt.duration(late) .. " ago. ") or ""
  if r.phase == "break" then
    return tell("The break is over", note .. "Start the next round when you are ready", "Start", "start")
  end
  -- The rounds of the day it ended on, which may be yesterday.
  local ended = os.date("%Y-%m-%d", r.ends)
  local n = math.floor(db.query("SELECT count(*) AS n FROM rounds WHERE day = ?", { ended })[1].n)
  local so = ended == day(0) and count(n) .. " today" or ""
  local minutes = (EVERY > 0 and n > 0 and n % EVERY == 0) and LONG or BREAK
  -- Told late, the break starts now. Told later than a whole break, there is none left to take.
  if late >= minutes * 60 then
    return tell("The round is over", note .. so, "Start", "start")
  end
  begin("break", late >= 60 and now or r.ends, minutes)
  tell("Time for a break", note .. minutes .. " minutes. " .. so, "Skip the break", "skip")
end
settle()

-- ---- What was asked for --------------------------------------------------------------------------

local word, number = (args or {})[1], (args or {})[2]
local values = event and event.values
local said -- the line for a typed command
local on = running()

if word == "start" then
  local minutes = WORK
  local given = values and values.minutes or number
  if given then
    minutes = tonumber(given)
    if not minutes or minutes < 5 or minutes > 180 or minutes ~= math.floor(minutes) then
      if values then return form.error("From 5 to 180 minutes", "minutes") end
      return log(fmt.color("muted", "Usage: focus start [<minutes>], from 5 to 180"))
    end
    minutes = math.floor(minutes)
  end
  if on and on.phase == "work" then
    -- A second tap changes nothing.
    said = "A round is on until " .. fmt.clock(on.ends)
  else
    begin("work", now, minutes)
    said = "Focus until " .. fmt.clock(now + minutes * 60)
  end
elseif word == "stop" or word == "skip" then
  if on and (word == "stop" or on.phase == "break") then
    db.exec("DELETE FROM running")
    if allowed("schedule") then schedule.cancel("end") end
    said = on.phase == "work" and "Stopped. This round doesn't count" or "The break is over"
  else
    said = on and "No break is on" or "Nothing is on"
  end
elseif word and word ~= "page" and word ~= "end" then
  return log(fmt.color("muted", "Usage: focus [start [<minutes>]|stop|skip]"))
end
on = running()

-- ---- What it shows -------------------------------------------------------------------------------

local today, todayMinutes = rounds(day(0))
local week, weekMinutes = rounds(day((date.wday + 5) % 7))
local midnight = os.time({ year = date.year, month = date.month, day = date.day + 1, hour = 0 })

-- With no run planned for the end, the status line looks by itself.
status(on and ((on.phase == "work" and "Focus until " or "Break until ") .. fmt.clock(on.ends)) or nil,
  on and not allowed("schedule") and { refresh = 60 } or nil)

local otherForm = { title = "Start a round", button = "Start", fields = {
  { name = "minutes", kind = "number", label = "Minutes", value = WORK, min = 5, max = 180, unit = "min" },
} }

local function clock()
  local working = on.phase == "work"
  return {
    kind = "countdown", to = on.ends, from = on.starts, style = "clock", icon = working and "timer" or "coffee",
    color = working and "accent" or "good",
    label = working and ("Round " .. (today + 1) .. " today, " .. (week + 1) .. " this week") or (today > 0 and "Break after " .. count(today) or "Break"),
    reached = working and "Time for a break" or "The break is over",
  }
end

if widget then
  local open = { args = "page", page = "plugin", label = "Open Focus" }
  local card
  if on then
    card = clock()
    card.tap = open
    card.menu = {
      on.phase == "work" and { label = "Stop", args = "stop" } or { label = "Skip the break", args = "skip" },
      { label = "Rounds", args = "page", page = "plugin" },
    }
    -- Another card of it, or one whose planned run is late, looks again when the time is up.
    card.staleAfter = math.max(60, math.min(300, on.ends - now))
  else
    card = {
      kind = "stat", icon = "timer", value = tostring(today), label = (today == 1 and "Round" or "Rounds") .. " today. Tap to start",
      more = { { value = tostring(week), label = "this week" } },
      tap = { args = "start", label = "Start " .. WORK .. " minutes" },
      menu = {
        { label = "Other length", args = "start", form = otherForm },
        { label = "Rounds", args = "page", page = "plugin" },
      },
      staleAfter = math.max(60, math.min(900, midnight - now)),
    }
  end
  card.title = "Focus"
  widget.show(card)
end

local function thePage()
  local cards = {}
  if on then
    cards[1] = clock()
    cards[1].size = "4x2"
  else
    cards[1] = { kind = "stat", size = "4x1", icon = "timer", value = span(WORK), label = "of work, then a " .. span(BREAK) .. " break" }
  end
  cards[2] = { kind = "tiles", size = "4x2", items = {
    { label = "Rounds today", value = tostring(today) }, { label = "Rounds this week", value = tostring(week) },
    { label = "Focus today", value = span(todayMinutes) }, { label = "Focus this week", value = span(weekMinutes) },
  } }
  local by, points, names, texts, any = {}, {}, {}, {}, false
  for _, r in ipairs(db.query("SELECT day, sum(minutes) AS m FROM rounds WHERE day >= ? GROUP BY day", { day(13) })) do by[r.day] = math.floor(r.m) end
  for i = 1, 14 do
    local d = day(14 - i)
    points[i] = by[d] or 0
    names[i], texts[i] = i == 14 and "Today" or tonumber(d:sub(9)) .. " " .. os.date("%b", os.time({ year = date.year, month = date.month, day = date.day - 14 + i, hour = 12 })), span(points[i])
    any = any or points[i] > 0
  end
  if any then
    cards[3] = { kind = "chart", size = "4x4", title = "Last 14 days", style = "bars", points = points, labels = names, texts = texts, min = 0,
      summary = "Minutes of focus on each of the last 14 days" }
  end
  -- What keeps the end from being told, or told on time.
  local hint
  if not allowed("schedule") then
    hint = "Nothing tells you when the time is up: allow this plugin to choose when it runs, on its sheet."
  elseif store.get("late") then
    hint = "The last notification came " .. fmt.duration(tonumber(store.get("late"))) .. " late. With " .. fmt.bold("allow alarms") .. " it comes on the minute."
  elseif store.get("quiet") then
    hint = "Its notifications are off, so the last end was a line in the log. " .. fmt.bold("plugin notify focus on") .. " switches them on."
  end
  if hint then cards[#cards + 1] = { kind = "text", size = "4x2", text = hint } end
  local buttons
  if not on then
    buttons = { { label = "Set time", icon = "tune", args = "start", form = otherForm }, { label = "Start", icon = "play_arrow", args = "start" } }
  elseif on.phase == "work" then
    buttons = { { label = "Stop", icon = "stop", args = "stop" } }
  else
    buttons = { { label = "Skip", icon = "skip_next", args = "skip" }, { label = "Start", icon = "play_arrow", args = "start" } }
  end
  return {
    title = "Focus",
    subtitle = on and ((on.phase == "work" and "Until " or "Break until ") .. fmt.clock(on.ends)) or "Nothing is on",
    cards = cards, buttons = buttons, refresh = { args = "page" },
    staleAfter = on and math.max(60, on.ends - now) or 3600,
  }
end

if started == "page" or word == "page" then
  local p = thePage()
  if not page.show(p) then page.log(p) end
-- A button of a notification or of a line in the log has no card or page to show what it did.
elseif started == nil or started == "notification-action" or (started == "action" and not event.widget) then
  if not said then
    said = on and ((on.phase == "work" and "Focus until " or "Break until ") .. fmt.clock(on.ends)) or "Nothing is on"
  end
  local body = count(today) .. " today, " .. week .. " this week"
  if not on and not word then body = body .. "\nfocus start begins a round of " .. WORK .. " minutes" end
  if word == "start" and not allowed("schedule") then
    body = "Nothing tells you when the time is up\nAllow the plugin to choose when it runs, on its sheet"
  end
  log(said, body)
end
