-- night-dnd.lua — Do Not Disturb for the night: on at 11 PM, off at 7 AM. No network.
-- @desc Do Not Disturb on at its night time (11 PM) and off at its morning time (7 AM); if you turned it on yourself, it does nothing
-- @title Night Do Not Disturb
-- @icon dnd
-- @author Kolahal
-- @version 1.6
-- @requires 1.7.0
-- @at 23:00, 07:00
-- @on boot
-- @uses dnd
-- @option mode priority|alarms|none Priority only, alarms only, or total silence
--
-- It has two daily times. Counting from noon, the first (23:00, its night time) turns Do Not
-- Disturb on, unless it's on already: then it's yours, and it leaves it be, at the second too. The
-- second (07:00, its morning time) turns off only what it turned on. (Since Android 15 that's
-- Kolahal's own Do Not Disturb mode: one you turned on yourself stays on.)
-- With the phone off at its morning time, it turns it off once the phone has started again.
-- To change the times, change its daily times only, in its sheet or with
-- `plugin at night-dnd 23:30, 06:30`. Any night works, 00:30 and 06:30 too.
-- Kolahal needs Do Not Disturb access (type `allow dnd`). Run by hand, it says what it will do.

local MODE = options.mode or "priority"
-- As in @version above: a new version may show its hint again.
local VERSION = "1.6"

-- Minutes from noon, so that 23:30 comes before 00:30, and both before 07:00.
local function fromNoon(t)
  local h, m = t:match("^(%d+):(%d+)$")
  return (tonumber(h) * 60 + tonumber(m) + 720) % 1440
end

-- At a daily time: ON is the first of its daily times counting from noon, OFF the second.
-- (event.times comes with Kolahal 1.7.0. Without it, on an older Kolahal, 23:00 and 07:00.)
local ON, OFF, TIMES
if event and event.name == "at" then
  local times = {}
  for _, t in ipairs(event.times or { "23:00", "07:00" }) do times[#times + 1] = t end
  table.sort(times, function(a, b) return fromNoon(a) < fromNoon(b) end)
  ON, OFF = times[1], times[2]
  TIMES = table.concat(times, ", ")
end

-- The next time the clock shows [t] ("07:00"), in seconds, as text to keep.
local function nextAt(t)
  local h, m = t:match("^(%d+):(%d+)$")
  local now = os.date("*t")
  local function on(day)
    return os.time({ year = now.year, month = now.month, day = day, hour = tonumber(h), min = tonumber(m) })
  end
  local at = on(now.day)
  if at <= os.time() then at = on(now.day + 1) end
  return tostring(at)
end

-- Its switch is off: it can neither see nor change Do Not Disturb. At its times and after a start it
-- says so once, and again only after a run that worked ("refused" is noted until then).
local function refused()
  if event and (event.name == "at" or event.name == "boot") then
    if store.get("refused") then return end
    store.set("refused", "1")
  end
  log(fmt.color("bad", "Night Do Not Disturb can't change Do Not Disturb"), "Turn on Do Not Disturb on this plugin's sheet")
end

-- The mode it set tonight, if it set one, and when its morning time comes.
local mine = store.get("on")
local ends = tonumber(store.get("until"))

-- The phone started again. A morning time that passed while it was off starts no run, so this one
-- does the morning's work.
local missed = event and event.name == "boot"
if missed and not (mine and ends and os.time() >= ends) then return end

if ON and event.time == ON then
  local state = device.dnd()
  -- Still on from last night. When it is off, someone turned it off before its morning time came or
  -- was missed: then tonight starts like any night.
  if mine and state ~= "off" then
    if OFF then store.set("until", nextAt(OFF)) end
    store.set("tonight", nil)
    return
  end
  if not allowed("dnd") then return refused() end
  if state ~= "off" then
    store.set("refused", nil)
    return
  end
  if device.setDnd(MODE) then
    store.set("refused", nil)
    store.set("on", MODE)
    store.set("until", OFF and nextAt(OFF) or nil)
    store.set("tonight", "1")
    -- Without a morning time it says so once for these times and this version.
    local hint = not OFF and VERSION .. " " .. TIMES or nil
    if OFF then
      log("Do Not Disturb on until " .. OFF)
    elseif store.get("hinted") ~= hint then
      log("Do Not Disturb on", "It has no morning time to turn it off: plugin at night-dnd 23:00, 07:00")
    else
      log("Do Not Disturb on")
    end
    store.set("hinted", hint)
  else
    log(fmt.color("bad", "Couldn't turn Do Not Disturb on"), "Kolahal needs Do Not Disturb access: type allow dnd")
  end
elseif ON or missed then
  if not mine then return end
  -- What it turned on stays noted, so that it goes off once the switch is on again.
  if not allowed("dnd") then return refused() end
  local tonight = store.get("tonight")
  store.set("on", nil)
  store.set("until", nil)
  store.set("tonight", nil)
  store.set("refused", nil)
  local before = device.dnd()
  if before == "off" then return end
  device.setDnd("off")
  local after = device.dnd()
  if after == "off" then
    store.set("still", nil)
    log("Do Not Disturb off")
  elseif tonight and before == mine and after == mine and not store.get("still") then
    -- Turning it off changed nothing. In another mode than its own it would be yours, and nothing to
    -- say. One of yours in the same mode looks the same from here, so it says this once, and again only
    -- after a morning that worked.
    store.set("still", "1")
    log("Do Not Disturb is still on", "You or another app may have turned it on too\nIf not, Kolahal needs Do Not Disturb access: type allow dnd")
  end
else
  local now = device.dnd()
  if not now and not allowed("dnd") then return refused() end
  if mine and now ~= "off" then
    log("Do Not Disturb " .. tostring(now), "This plugin turned it on; it turns it off at its morning time")
  else
    log("Do Not Disturb " .. tostring(now), "On at its night time unless it's on already, off at its morning time if this plugin turned it on")
  end
end
