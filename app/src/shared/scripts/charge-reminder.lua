-- charge-reminder.lua — reacts to the charger instead of a timer. No network.
-- @on charger, unplug
-- @desc Charging session summary; warns when unplugged below 30% (its low option)
-- @title Charge reminder
-- @icon battery_charging_full
-- @author Kolahal
-- @version 1.3
-- @requires 1.18.0
-- @notify
-- @option low 30 [number 0..100 %] Warn when unplugged below this battery level
--
-- `event` is the trigger payload: event.name ("charger" / "unplug"), event.level (battery %),
-- event.plug ("ac", "usb", "wireless"). Run by hand (event is nil) it shows the last session.

local LOW = tonumber(options.low) or 30

local function pct(n) return n and (math.floor(n) .. "%") or "?%" end

local function minutes(since)
  local m = math.floor(os.difftime(os.time(), since) / 60 + 0.5)
  if m < 60 then return m .. "m" end
  return string.format("%dh %02dm", m // 60, m % 60)
end

if event == nil then
  local last = store.get("last")
  if last then log("Last charge", last) else log(fmt.color("muted", "No charging session yet: plug in the charger")) end
  return
end

local level = event.level or device.battery().level

if event.name == "charger" then
  store.set("since", tostring(os.time()))
  store.set("from", level and tostring(level) or nil)
  status("Charging since " .. os.date("%H:%M") .. " (" .. pct(level) .. ")")
  return
end

if event.name == "unplug" then
  status(nil)
  local since = tonumber(store.get("since"))
  -- Without its time, a level kept (up to 1.1) is an earlier charge's.
  local from = since and tonumber(store.get("from")) or nil
  -- Both go: a start kept from an earlier charge would be counted into the next one.
  store.set("since", nil)
  store.set("from", nil)
  local line = "Unplugged at " .. pct(level)
  local detail = nil
  if since and level and from then
    detail = string.format("%+d%% in %s", math.floor(level - from), minutes(since))
  elseif since then
    detail = "After " .. minutes(since)
  end
  store.set("last", os.date("%H:%M") .. " · " .. line .. (detail and (" (" .. detail .. ")") or ""))
  -- Below the low mark in the warning colour, otherwise the good one; how much it added under it,
  -- and a bar in the same colour: on the whole 0–100% scale, from where this charge started to
  -- where it is now (from 0 when the start isn't known).
  local colour = level and level < LOW and "warn" or "good"
  local body = detail and (detail:sub(1, 1):upper() .. detail:sub(2))
  if level then
    -- Big numbers: the battery large, in the same colour, then what the charge added and how long it took.
    local numbers = { { fmt.color(colour, pct(level)), "battery" } }
    if from then numbers[#numbers + 1] = { string.format("%+d%%", math.floor(level - from)), "added" } end
    if since then numbers[#numbers + 1] = { minutes(since), "charging" } end
    local bar = from and fmt.ranges({ { "", from, level } }, { min = 0, max = 100, unit = "%", color = colour })
      or fmt.bar(level, { max = 100, color = colour })
    body = fmt.stats(numbers) .. "\n" .. bar
  end
  log(fmt.color(colour, line), body)
  if level and level < LOW then
    notify("Battery at " .. pct(level), "Unplugged before it was charged. Plug in again soon")
  end
end
