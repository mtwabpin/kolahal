-- What this plugin shows, from the facts of samples.lua: the widget's card, the page and the line in the log.
local cards = {}

-- "about 14h", "about 3h 30m": as exact as a guess can be.
local function about(s)
  if s >= 48 * 3600 then return "about " .. math.floor(s / 86400 + 0.5) .. " days" end
  local step = s >= 10 * 3600 and 3600 or s >= 3600 and 1800 or 300
  return "about " .. fmt.duration(math.max(step, math.floor(s / step + 0.5) * step))
end
local function rate(p) return (p < 9.95 and string.format("%.1f", p) or string.format("%.0f", p)) .. "%" end
local function upper(s) return (s:gsub("^%l", string.upper)) end

-- What is to come: "about 14h left", "full in about 40m", or nil while that isn't known.
local function outlook(f)
  if f.charging then return f.level and f.level >= 100 and "full" or f.held and "plugged in" or f.full and "full in " .. about(f.full) or "charging" end
  return f.left and about(f.left) .. " left" or nil
end

local function role(f)
  if f.charging then return "good" end
  return f.level <= 15 and "bad" or f.level <= 30 and "warn" or "accent"
end

function cards.card(f)
  if not f.level then
    return { value = "?", unit = "%", label = "The level isn't known", icon = "battery", tap = { args = "page", page = "plugin", label = "Open the page" } }
  end
  local words = outlook(f)
  local more = {}
  if f.used and f.used > 0 then more[1] = { value = f.used .. "%", label = "used" } end
  if f.pace then more[#more + 1] = { value = rate(f.pace), label = "an hour" } end
  return {
    title = "Battery", icon = f.charging and "bolt" or "battery", value = tostring(f.level), unit = "%", color = role(f),
    label = words and upper(words) or "Battery", more = #more > 0 and more or nil, progress = f.level / 100,
    points = #f.points >= 6 and f.points or nil,
    tap = { args = "page", page = "plugin", label = "Open the page" }, staleAfter = 900,
  }
end

function cards.headline(f)
  if not f.level then return "The battery's level isn't known" end
  local words = outlook(f)
  return "Battery " .. f.level .. "%" .. (words and ", " .. words or "")
end
function cards.body(f)
  if not f.level then return nil end
  local lines = {}
  if f.since and f.charging then
    lines[1] = "From " .. f.from .. "% since " .. fmt.clock(f.since)
  elseif f.since then
    lines[1] = f.used .. "% used in " .. fmt.duration(f.now - f.since) .. ", " .. f.usedInUse .. "% of it in use"
  end
  if f.inUse then lines[#lines + 1] = rate(f.inUse) .. " an hour in use" end
  if f.rest then lines[#lines + 1] = rate(f.rest) .. " an hour not in use" end
  if #lines == 0 then return "It noted the first level just now. How long it lasts comes after two hours without the charger" end
  return table.concat(lines, "\n")
end

function cards.page(f, days, charges)
  if not f.level then
    return { title = "Battery life", cards = { { kind = "text", text = "Android doesn't say how full the battery is." } }, refresh = { args = "page" } }
  end
  local out = {}
  local words = outlook(f)
  local more = {}
  if f.used and f.now - f.since >= 60 then more[1] = { value = f.used .. "%", label = "used in " .. fmt.duration(f.now - f.since) } end
  if f.pace then more[#more + 1] = { value = rate(f.pace), label = "an hour" } end
  out[1] = { kind = "stat", size = "4x1", icon = f.charging and "bolt" or "battery", value = f.level, unit = "%", color = role(f),
    label = words and upper(words) or "How long it lasts comes after two hours without the charger", more = #more > 0 and more or nil, progress = f.level / 100 }

  if #f.points >= 6 then
    local names, texts = {}, {}
    for i, t in ipairs(f.times) do names[i], texts[i] = i == #f.times and "Now" or fmt.clock(t), f.points[i] .. "%" end
    out[2] = { kind = "chart", size = "4x4", title = "Last " .. (#f.points == 49 and "24 hours" or "hours"), points = f.points, labels = names, texts = texts, min = 0, max = 100,
      summary = "The battery's level over the last hours, from " .. f.points[1] .. " to " .. f.level .. " percent" }
  end

  if f.inUse or f.rest then
    local rows = {}
    if f.inUse then rows[1] = { title = "In use", icon = "phone", trailing = rate(f.inUse) .. " an hour", detail = fmt.duration(f.inUseTime) .. " in the last two days" } end
    if f.rest then rows[#rows + 1] = { title = "Not in use", icon = "bedtime", trailing = rate(f.rest) .. " an hour", detail = fmt.duration(f.restTime) .. " in the last two days" } end
    out[#out + 1] = { kind = "list", title = "What it loses", items = rows }
  end

  if #days >= 2 then
    local points, names, texts, sum = {}, {}, {}, 0
    for i, d in ipairs(days) do
      points[i] = math.floor(d.used + 0.5)
      names[i], texts[i] = i == #days and "Today" or (os.date("%d %b", d.at):gsub("^0", "")), points[i] .. "%"
      if i < #days then sum = sum + points[i] end
    end
    local average = math.floor(sum / (#days - 1) + 0.5)
    out[#out + 1] = { kind = "chart", size = "4x2", title = "Used each day", style = "bars", points = points, labels = names, texts = texts, min = 0,
      value = average .. "%", label = "a day before today", summary = "Percent of the battery used on each of the last " .. #days .. " days" }
  end

  local rows = {}
  for i, c in ipairs(charges) do
    rows[i] = {
      title = c.from .. "% to " .. c.to .. "%", trailing = c.stop and fmt.duration(c.stop - c.start) or fmt.tag("good", "Now"),
      detail = fmt.day(c.start) .. ", " .. fmt.clock(c.start),
      range = c.to > c.from and { low = c.from, high = c.to } or nil,
    }
  end
  out[#out + 1] = { kind = "list", title = "Charges", items = rows, empty = "No charge noted yet" }
  local from = f.first and f.first > f.now - 2 * 86400 + 3600
  return {
    title = "Battery life", subtitle = from and "Noted since " .. fmt.day(f.first):gsub("^%a+day$", string.lower):gsub("^Tomorrow$", "today") .. ", " .. fmt.clock(f.first) or nil,
    cards = out, refresh = { args = "page" }, staleAfter = 900,
  }
end

return cards
