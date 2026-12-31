-- left-on.lua: says when the phone has been on silent, in Do Not Disturb or in airplane mode for hours. No network.
-- @command
-- @desc Reminds you of what you left on: the phone on silent, Do Not Disturb, airplane mode or power saving, after the hours you choose. A card shows what is on and since when
-- @usage []
-- @title Left on
-- @icon notifications_off
-- @author Kolahal
-- @version 1.1
-- @widget list 2x2
-- @page page
-- @on ringer, do-not-disturb, airplane, power-saver
-- @every 6h
-- @uses schedule
-- @modules things, cards
-- @notify
-- @option silent 3 [number 0.00..72.00 hours] Remind after this long on silent; 0 for never
-- @option vibrate 0 [number 0.00..72.00 hours] The same for vibrate
-- @option dnd 3 [number 0.00..72.00 hours] The same for Do Not Disturb
-- @option airplane 3 [number 0.00..72.00 hours] The same for airplane mode
-- @option saver 0 [number 0.00..72.00 hours] The same for power saving
-- @option from 08:00 [time] No reminder before this time of day
-- @option to 22:00 [time] No reminder from this time on; the same time as from: day and night
-- @tags silent, mute, ringer, do not disturb, airplane, power saving, reminder
-- @requires 1.18.0
--
-- Usage:
--   left-on          what is on now, and since when
--   gui left-on      the page: what is on, when it reminds you, and how long things were on before
--
-- You mute the phone for a meeting, and in the evening you find six missed calls. This plugin notes when you put the
-- phone on silent, and three hours later a notification says that it still is. It does the same for Do Not Disturb and
-- airplane mode, and with its options for vibrate and power saving. Later reminds you an hour later, and Leave it says
-- nothing more until you switch the thing off and on again. Without either it says so again after the same time.
--
-- Switch the plugin's notifications on for that; without them it is a line in the log. At night it says nothing: what
-- comes due after 22:00 is said at 8:00, when it is still on.
--
-- It changes nothing on the phone. It hears of a change from Android while Kolahal runs, which your home app nearly
-- always does. Something that was on before you switched the plugin on isn't known to it, and a change that it missed
-- is put right by a long-press on the row: It is off.
--
-- For authors: this is an example of a plugin on several events with its code in three files. This one has what happens
-- on an event, modules/things.lua what each event means, and modules/cards.lua what is shown.

local things = require("things")
local cards = require("cards")

local started = event and event.name
local now = os.time()
local HOUR = 3600

-- A spell is one time that a thing was on, from start to stop; stop is NULL while it lasts. told is when you were
-- last reminded, later is a time you asked for, and hush is 1 once you said to leave it.
if db.query("PRAGMA user_version")[1].user_version == 0 then
  db.transaction(function()
    db.exec("CREATE TABLE IF NOT EXISTS spell (id INTEGER PRIMARY KEY AUTOINCREMENT, thing TEXT NOT NULL, start INTEGER NOT NULL, stop INTEGER, "
      .. "told INTEGER, later INTEGER, hush INTEGER NOT NULL DEFAULT 0)")
    db.exec("PRAGMA user_version = 1")
  end)
end

local function open() return db.query("SELECT id, thing, start, told, later, hush FROM spell WHERE stop IS NULL ORDER BY start, id") end

-- Notes what an event says: a thing went on, or it, or another setting of the same switch, is over.
local function follow(change)
  db.transaction(function()
    for _, s in ipairs(open()) do
      if things.of(s.thing).event == change.event and s.thing ~= change.on then
        db.exec("UPDATE spell SET stop = ? WHERE id = ?", { now, s.id })
      end
    end
    if change.on and #db.query("SELECT id FROM spell WHERE stop IS NULL AND thing = ?", { change.on }) == 0 then
      db.exec("INSERT INTO spell (thing, start) VALUES (?, ?)", { change.on, now })
    end
    db.exec("DELETE FROM spell WHERE stop IS NOT NULL AND id NOT IN (SELECT id FROM spell ORDER BY id DESC LIMIT 200)")
  end)
end

-- When to say that the spell [s] still lasts, or nil for never. A time at night waits for the morning.
local function dueOf(s)
  local hours = things.hours(s.thing)
  if s.hush == 1 or (hours == 0 and not s.later) then return nil end
  return things.byDay(s.later or (s.told or s.start) + math.floor(hours * HOUR))
end

-- Kolahal keeps 5 minutes between the runs a plugin plans, so one run is planned at a time, for what is due first.
local function plan()
  if not allowed("schedule") then return end
  local first
  for _, s in ipairs(open()) do
    local at = dueOf(s)
    if at and (not first or at < first) then first = at end
  end
  if not first then return schedule.cancel("look") end
  schedule.at(things.byDay(math.max(first, now + 60, (tonumber(store.get("looked")) or 0) + 301)), { id = "look" })
end

local function remind()
  store.set("looked", tostring(now))
  local list, ids = {}, {}
  for _, s in ipairs(open()) do
    local at = dueOf(s)
    -- What comes due within the next minutes is said along with it.
    if at and at <= now + 600 then
      list[#list + 1], ids[#ids + 1] = s, s.id
      db.exec("UPDATE spell SET told = ?, later = NULL WHERE id = ?", { now, s.id })
    end
  end
  if #list == 0 then return end
  local title, body = cards.reminder(list, now)
  local words = table.concat(ids, " ")
  local buttons = { { label = "Later", args = "later " .. words }, { label = "Leave it", args = "leave " .. words } }
  if not notify(title, body, { actions = buttons }) then log(title, body, { actions = buttons }) end
end

-- ---- what started this run --------------------------------------------------------------------------------

local change = things.read(event)
if change then follow(change) end
if started == "schedule" then remind() end

local word = (args or {})[1]
local said
if event and (word == "later" or word == "leave" or word == "off") then
  local n = 0
  for i = 2, #args do
    local id = math.tointeger(tonumber(args[i])) or 0
    if word == "later" then
      n = n + db.exec("UPDATE spell SET later = ? WHERE id = ? AND stop IS NULL", { now + HOUR, id }).changes
    elseif word == "leave" then
      n = n + db.exec("UPDATE spell SET hush = 1 WHERE id = ? AND stop IS NULL", { id }).changes
    else
      -- Missed, as Kolahal wasn't running: how long it was on can't be known, so it isn't kept.
      n = n + db.exec("DELETE FROM spell WHERE id = ? AND stop IS NULL", { id }).changes
    end
  end
  said = n == 0 and "It isn't on any more" or word == "later" and "Reminding you again at " .. fmt.clock(now + HOUR)
    or word == "leave" and "No more reminders until it goes on again" or "Noted: it is off"
end

-- Every run plans anew, the timer's too: a restored backup, or this plugin switched off and on, has no planned run.
plan()

-- ---- what it shows ----------------------------------------------------------------------------------------

local list = open()
for _, s in ipairs(list) do s.due = allowed("schedule") and dueOf(s) or nil end

status(#list > 0 and cards.line(list) or nil)
if widget then widget.show(cards.card(list, now)) end

if started == "page" or word == "page" then
  local past = db.query("SELECT thing, start, stop FROM spell WHERE stop IS NOT NULL ORDER BY stop DESC, id DESC LIMIT 30")
  local p = cards.page(list, past, now)
  if not page.show(p) then page.log(p) end
elseif started == nil then
  log(#list == 0 and "Nothing is left on" or cards.line(list), cards.when())
elseif started == "action" and not event.widget then
  log(said)
end
