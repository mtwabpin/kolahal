-- night-work.lua — the work profile off for the night: paused at 11 PM, back at 7 AM. No network.
-- @desc Pauses the work profile at its night time (11 PM) and resumes it at its morning time (7 AM); if you paused it yourself, it does nothing
-- @title Night work profile
-- @icon work
-- @author Kolahal
-- @version 1.6
-- @requires 1.7.0
-- @at 23:00, 07:00
-- @on boot
-- @uses work
--
-- It has two daily times. Counting from noon, the first (23:00, its night time) pauses the work
-- profile, unless it's paused already: then you paused it, and it leaves it be, at the second too.
-- The second (07:00, its morning time) resumes only what it paused. Android lets only the default
-- launcher do this, and only in front: Kolahal runs it in the foreground at its times when it may
-- set exact alarms (Settings → Apps → Kolahal → Alarms & reminders).
-- With the phone off at its morning time, it resumes it once the phone has started again.
-- To change the times, change its daily times only, in its sheet or with
-- `plugin at night-work 22:30, 06:30`. Any night works, 00:30 and 06:30 too.
-- Run by hand, it says what it will do.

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

-- Set when it paused the work profile tonight, and when its morning time comes.
local mine = store.get("paused")
local ends = tonumber(store.get("until"))

-- The phone started again. A morning time that passed while it was off starts no run, so this one
-- does the morning's work.
local missed = event and event.name == "boot"
if missed and not (mine and ends and os.time() >= ends) then return end

if ON and event.time == ON then
  -- Paused by this plugin and still paused. One you resumed since is paused again.
  if mine and device.work() ~= "on" then
    if OFF then store.set("until", nextAt(OFF)) end
    return
  end
  -- No work profile, or paused already.
  if device.work() ~= "on" then return end
  if device.setWork(false) then
    store.set("paused", "1")
    store.set("until", OFF and nextAt(OFF) or nil)
    log("Work profile paused" .. (OFF and (" until " .. OFF) or ""))
  else
    log(fmt.color("bad", "Couldn't pause the work profile"),
      "Kolahal must be the default launcher (type home), with Alarms & reminders allowed")
  end
elseif ON or missed then
  if not mine then return end
  store.set("paused", nil)
  store.set("until", nil)
  -- Resumed since: nothing to do.
  if device.work() ~= "paused" then return end
  if device.setWork(true) then
    log("Work profile on")
  else
    -- After a start, Kolahal may not be in front yet: the next start or morning time tries again.
    if missed then
      store.set("paused", mine)
      store.set("until", tostring(ends))
    end
    log(fmt.color("bad", "Couldn't resume the work profile"), "Type work on, or open a work app")
  end
else
  local now = device.work()
  if not allowed("work") then
    log("The work profile is off for this plugin", "To allow it: plugin allow night-work work")
  elseif now == nil then
    log("No work profile on this phone")
  elseif mine then
    log("Work profile " .. now, "This plugin paused it; it resumes it at its morning time")
  else
    log("Work profile " .. now, "Paused at its night time unless it's paused already, back at its morning time if this plugin paused it")
  end
end
