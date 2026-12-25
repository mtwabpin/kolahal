-- What this plugin shows, from the facts of nights.lua: the widget's card, the page and the line in the log.
local cards = {}

local function times(n) return fmt.clock(n.from) .. " to " .. fmt.clock(n.to) end
local function weekday(at) return os.date("%a", at) end

-- "In bed by 22:45 for 8h", from the afternoon on, while there is an alarm for the night. Late, it says what is left.
local function bedtime(f)
  if not f.bed or tonumber(os.date("%H", f.now)) < 17 and f.now < f.bed then return nil end
  if f.now <= f.bed then return "In bed by " .. fmt.clock(f.bed) .. " for " .. fmt.duration(f.goal) end
  local left = f.alarm - f.now - f.falling
  return left >= 1800 and fmt.duration(left) .. " of sleep until the alarm" or nil
end

-- The bars of the days from [first] to the last: hours, with the goal as a line.
local function bars(f, first)
  local c = { points = {}, labels = {}, texts = {}, style = "bars", min = 0, goal = { value = f.goal / 3600, label = "Goal" } }
  for i = first, #f.days do
    local d = f.days[i]
    c.points[#c.points + 1] = d.night and math.floor(d.night.slept / 360 + 0.5) / 10 or 0
    c.labels[#c.labels + 1] = weekday(d.at)
    c.texts[#c.texts + 1] = d.night and fmt.duration(d.night.slept) or "None"
  end
  return c
end

local function nightForm(f, n)
  local fields = {
    { name = "from", kind = "time", label = "Asleep at", value = n and os.date("%H:%M", n.from) or "23:00" },
    { name = "to", kind = "time", label = "Awake at", value = n and os.date("%H:%M", n.to) or "07:00" },
  }
  if not n then table.insert(fields, 1, { name = "day", kind = "date", label = "The morning of", value = f.today }) end
  return { title = n and "Night to " .. fmt.day(n.at):gsub("^%a+day$", string.lower) or "Add a night", button = n and "Save" or "Add", fields = fields }
end

function cards.card(f)
  local open = { args = "page", page = "plugin", label = "Open the page" }
  local tip = bedtime(f)
  if #f.list == 0 then
    return { title = "Sleep", icon = "bedtime", points = {}, empty = tip or "The first night shows here tomorrow", tap = open, staleAfter = 900 }
  end
  local c = bars(f, 8)
  c.title, c.icon, c.tap = "Sleep", "bedtime", open
  if f.last then
    c.value, c.label = fmt.duration(f.last.slept), tip or "Last night, " .. times(f.last)
  elseif f.average then
    c.value, c.label = fmt.duration(f.average), tip or "7-day average"
  else
    c.label = tip or "No night in the last 7 days"
  end
  c.summary = f.average and "Hours of sleep in the last 7 nights, " .. fmt.duration(f.average) .. " on average" or "No night in the last 7 days"
  c.staleAfter = 900
  return c
end

function cards.headline(f)
  if f.last then return "Slept " .. fmt.duration(f.last.slept) .. ", " .. times(f.last) end
  return #f.list == 0 and "No night noted yet" or "No night noted today"
end
function cards.body(f)
  local lines = {}
  if f.average then lines[1] = fmt.duration(f.average) .. " on average over " .. f.count .. (f.count == 1 and " night" or " nights") .. ", goal " .. fmt.duration(f.goal) end
  lines[#lines + 1] = bedtime(f)
  if #f.list == 0 then lines[#lines + 1] = "It notes when you put the phone down at night and take it up in the morning" end
  return #lines > 0 and table.concat(lines, "\n") or nil
end

function cards.page(f, undo)
  local out = {}
  if f.average then
    local more = { { value = fmt.duration(f.goal), label = "goal" } }
    if f.before then more[2] = { value = fmt.duration(f.before), label = "the week before" } end
    out[1] = { kind = "stat", size = "4x1", icon = "bedtime", value = fmt.duration(f.average), label = "On average in the last 7 days", more = more }
  end
  if f.alarm then
    out[#out + 1] = { kind = "stat", size = "4x1", icon = "alarm", value = fmt.clock(f.alarm), label = f.now <= f.bed and "Next alarm. In bed by " .. fmt.clock(f.bed) or "Next alarm" }
  end
  if #f.list > 0 then
    local c = bars(f, 1)
    c.kind, c.size, c.title = "chart", "4x2", "Last 14 nights"
    c.summary = "Hours of sleep in each of the last 14 nights"
    out[#out + 1] = c
  end
  local rows = {}
  for i, n in ipairs(f.list) do
    if i > 40 then break end
    rows[i] = {
      title = fmt.day(n.at), detail = times(n) .. (n.awake >= 60 and ", awake for " .. fmt.duration(n.awake) or ""), trailing = fmt.duration(n.slept),
      tap = { args = "set " .. n.day, label = "Correct it", form = nightForm(f, n) },
      menu = { { label = "Delete", args = "rm " .. n.day, danger = true } },
    }
  end
  out[#out + 1] = { kind = "list", title = #rows > 0 and "Nights" or nil, items = rows, empty = "The first night shows here tomorrow" }
  local buttons = { { label = "Add", icon = "add", args = "add", form = nightForm(f) } }
  if undo then buttons[2] = { label = "Undo", icon = "undo", args = undo } end
  return { title = "Sleep", subtitle = f.last and "Last night " .. fmt.duration(f.last.slept) or nil, cards = out, buttons = buttons, refresh = { args = "page" }, staleAfter = 3600 }
end

return cards
