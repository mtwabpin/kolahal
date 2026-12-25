-- What this plugin watches: which event tells of each thing, its words, and after how many hours it reminds you.
local things = {}

-- event: the @on event that says so. option: the name of its hours in the plugin's options.
local LIST = {
  { id = "silent", event = "ringer", name = "Silent", says = "The phone is on silent", icon = "notifications_off" },
  { id = "vibrate", event = "ringer", name = "Vibrate", says = "The phone is on vibrate", icon = "vibration" },
  { id = "dnd", event = "do-not-disturb", name = "Do Not Disturb", says = "Do Not Disturb is on", icon = "do_not_disturb_on" },
  { id = "airplane", event = "airplane", name = "Airplane mode", says = "Airplane mode is on", icon = "travel" },
  { id = "saver", event = "power-saver", name = "Power saving", says = "Power saving is on", icon = "battery_saver" },
}
local BY_ID = {}
for _, t in ipairs(LIST) do BY_ID[t.id] = t end

things.list = LIST
function things.of(id) return BY_ID[id] end

-- What an event says, as { event, on }: on is the thing that is on now, nil when none of that event's is. Nil for a
-- run that no such event started.
function things.read(event)
  if not event then return nil end
  if event.name == "ringer" then
    return { event = "ringer", on = (event.mode == "silent" or event.mode == "vibrate") and event.mode or nil }
  end
  for _, t in ipairs(LIST) do
    if t.event == event.name then return { event = t.event, on = event.on and t.id or nil } end
  end
end

-- After how many hours it reminds you, 0 for never. "1.5" and "1,5" are one hour and a half.
function things.hours(id)
  local n = tonumber((tostring(options[id] or ""):gsub(",", ".")))
  if not n or n ~= n or n <= 0 then return 0 end
  return math.max(0.25, math.min(72, n))
end

local function minutes(text, default)
  local h, m = tostring(text or ""):match("^%s*(%d%d?):(%d%d)%s*$")
  h, m = tonumber(h), tonumber(m)
  return h and h < 24 and m < 60 and h * 60 + m or default
end
things.from, things.to = minutes(options.from, 8 * 60), minutes(options.to, 22 * 60)

-- [t] when that is a time of day for reminders, else the next time they begin.
function things.byDay(t)
  local from, to = things.from, things.to
  if from == to then return t end
  local d = os.date("*t", t)
  local m = d.hour * 60 + d.min
  local day
  if from < to then
    if m >= from and m < to then return t end
    day = m >= to and 1 or 0
  else
    -- Over midnight, such as from 14:00 to 2:00.
    if m >= from or m < to then return t end
    day = 0
  end
  return os.time({ year = d.year, month = d.month, day = d.day + day, hour = from // 60, min = from % 60 })
end

return things
