-- night-dnd.lua — Do Not Disturb for the night: on at 11 PM, off at 7 AM. No network.
-- @desc Do Not Disturb on at its night time (11 PM) and off at its morning time (7 AM); if you turned it on yourself, it does nothing
-- @title Night Do Not Disturb
-- @icon dnd
-- @author Kolahal
-- @version 1.4
-- @requires 1.7.0
-- @at 23:00, 07:00
-- @uses dnd
-- @option mode priority|alarms|none Priority only, alarms only, or total silence
--
-- It has two daily times. Counting from noon, the first (23:00, its night time) turns Do Not
-- Disturb on, unless it's on already: then it's yours, and it leaves it be, at the second too. The
-- second (07:00, its morning time) turns off only what it turned on. (Since Android 15 that's
-- Kolahal's own Do Not Disturb mode: one you turned on yourself stays on.)
-- To change the times, change its daily times only, in its sheet or with
-- `plugin at night-dnd 23:30, 06:30`. Any night works, 00:30 and 06:30 too.
-- Kolahal needs Do Not Disturb access (type `allow dnd`). Run by hand, it says what it will do.

local MODE = options.mode or "priority"

-- Minutes from noon, so that 23:30 comes before 00:30, and both before 07:00.
local function fromNoon(t)
  local h, m = t:match("^(%d+):(%d+)$")
  return (tonumber(h) * 60 + tonumber(m) + 720) % 1440
end

-- At a daily time: ON is the first of its daily times counting from noon, OFF the second.
-- (event.times comes with Kolahal 1.7.0. Without it, on an older Kolahal, 23:00 and 07:00.)
local ON, OFF
if event and event.name == "at" then
  local times = {}
  for _, t in ipairs(event.times or { "23:00", "07:00" }) do times[#times + 1] = t end
  table.sort(times, function(a, b) return fromNoon(a) < fromNoon(b) end)
  ON, OFF = times[1], times[2]
end

-- The mode it set tonight, if it set one.
local mine = store.get("on")

if ON and event.time == ON then
  if mine then return end
  if device.dnd() ~= "off" then return end
  if device.setDnd(MODE) then
    store.set("on", MODE)
    log("Do Not Disturb on" .. (OFF and (" until " .. OFF) or ""))
  else
    log(fmt.color("bad", "Couldn't turn Do Not Disturb on"), "Kolahal needs Do Not Disturb access: type allow dnd")
  end
elseif ON then
  if not mine then return end
  store.set("on", nil)
  if device.dnd() == "off" then return end
  device.setDnd("off")
  if device.dnd() == "off" then log("Do Not Disturb off") end
else
  local now = device.dnd()
  if mine then
    log("Do Not Disturb " .. tostring(now), "This plugin turned it on; it turns it off at its morning time")
  else
    log("Do Not Disturb " .. tostring(now), "On at its night time unless it's on already, off at its morning time if this plugin turned it on")
  end
end
