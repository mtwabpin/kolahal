-- weather.lua — the current weather from wttr.in (no API key): temperature, sky, humidity, wind, UV,
-- and a page of today by the hour and the next days.
-- @command
-- @desc Current weather: weather [city] (default: its city option, or your location). weather today adds the next days; gui weather opens a page of them
-- @connects wttr.in
-- @usage [<city>|today [<city>]]
-- @title Weather
-- @icon cloud
-- @author Kolahal
-- @version 1.6
-- @requires 0.5.38
-- @widget stat 2x1
-- @page today
-- @gives rain, snow
-- @every 1h
-- @option city "" Default city; empty: your IP address's location
--
-- Usage:
--   weather                 weather for its city option (or your IP location)
--   weather Paris           weather for Paris
--   weather today           the weather now and the next days
--   weather today Paris     the same for Paris
--   gui weather             a page of today and the next days
--   gui weather today Paris the page for Paris
--
-- On a timer (no arguments) it sets the result as its status line; pin it
-- (script pin weather) to see it at the top of home. It also fills its widget, once you
-- placed it on the widgets page: the temperature, the sky, humidity and wind. And it gives
-- shaders how hard it rains and snows: a shader's parameter can follow them. A second or later
-- widget can have a city of its own: its runs fill that widget only, and leave the status line and
-- the values for shaders to the script's own city. A tap on the widget opens the page of its city.
--
-- The page shows the weather now with humidity, wind and the UV index, today's temperature every
-- three hours, and today and the next two days with their sky, highest and lowest temperature and
-- chance of rain, then sunrise and sunset. Its buttons pick another city and fetch it again. It
-- asks wttr.in once for its full answer (format j1), only when the page opens or you tap Refresh;
-- the timer and the widget keep the short answer. Temperatures are in °F for a place in the United
-- States, in °C elsewhere. Pages are in Lab (Plugin pages on Settings' Lab page); without them, a
-- tap writes the weather now and the next days in the log. A typed command writes to the log; gui
-- weather opens the page.

local function urlencode(s)
  return (s:gsub("[^%w%-_%.~]", function(c)
    return string.format("%%%02X", string.byte(c))
  end))
end

local function trim(s)
  return (s:gsub("^%s+", ""):gsub("%s+$", ""))
end

-- The widgets page asked for this run: it fills the widget and logs nothing.
local quiet = event and event.name == "widget"

-- A failure: what didn't work, in the theme's bad colour, and why under it. In a run for the
-- widget it is an error instead, so the run counts as failed.
local function fail(what, why)
  if quiet then error(what .. ": " .. why, 0) end
  log(fmt.color("bad", what), why)
end

local line = trim(argline or "")

-- The default city was saved with --default before it was an option.
local saved = line:match("^%-%-default%s+(.+)$")
if saved then
  return log(fmt.color("muted", "The default city is an option now: plugin set weather city " .. trim(saved)))
end

-- The page: weather today [<city>] ---------------------------------------------------------------

-- wttr.in's words for the sky ("Light rain shower", "Partly cloudy") as an icon name, or nil.
local function wordsIcon(words)
  words = (words or ""):lower()
  local function has(s) return words:find(s, 1, true) ~= nil end
  if has("thunder") then return "storm" end
  if has("snow") or has("sleet") or has("blizzard") or has("ice") then return "snow" end
  if has("rain") or has("drizzle") or has("shower") then return "rain" end
  if has("fog") or has("mist") then return "fog" end
  if has("cloud") or has("overcast") then return "cloud" end
  if has("sun") or has("clear") then return "sun" end
  return nil
end
-- The same as a symbol, for the log.
local SYMBOL = { storm = "⛈️", snow = "🌨️", rain = "🌧️", fog = "🌫️", cloud = "☁️", sun = "☀️" }
-- The page's first card stands on a scene that matches the sky: rain, snow, or the pond.
local SCENE = { storm = "rain", rain = "rain", snow = "snowfall" }

-- The first value of one of j1's lists ({ { value = "London" } }), or nil.
local function first(t) return type(t) == "table" and t[1] and t[1].value or nil end
-- "07:56 AM" as "07:56", "03:51 PM" as "15:51": the times the other plugins write.
local function clock(t)
  local h, m, half = tostring(t or ""):match("^(%d+):(%d+)%s*([AP]M)$")
  if not h then return t end
  h = tonumber(h) % 12 + (half == "PM" and 12 or 0)
  return string.format("%02d:%s", h, m)
end

-- Fetches wttr.in's full answer for `where` and opens the page, or writes the weather now and the
-- next days in the log where no page can open.
local function today(where)
  -- In the City form's run a failure is said under the field, so the sheet stays.
  local values = event and event.values
  local function refuse(why)
    if values then return form.error(why, "city") end
    return fail("No weather", why)
  end
  local ok, r = pcall(http.get, "https://wttr.in/" .. urlencode(where) .. "?format=j1", { ["Accept-Language"] = "en" })
  if not ok then return refuse("Network error: " .. tostring(r)) end
  local body = r.body or ""
  if body:lower():find("not found", 1, true) or body:find("Unknown location", 1, true) then
    return refuse("wttr.in doesn't know '" .. where .. "'")
  end
  if not r.ok then return refuse("wttr.in answered HTTP " .. tostring(r.status)) end
  local good, d = pcall(json.decode, body)
  local now = good and type(d) == "table" and type(d.current_condition) == "table" and d.current_condition[1]
  local days = good and type(d) == "table" and type(d.weather) == "table" and d.weather or {}
  if not now or #days == 0 then return refuse("wttr.in sent something unexpected") end

  local area = type(d.nearest_area) == "table" and d.nearest_area[1] or {}
  local country = first(area.country)
  -- wttr.in gives both; a place in the United States reads in °F and mph.
  local us = country == "United States of America"
  local T = us and "F" or "C"
  local function deg(n) return tostring(n or "–") .. "°" end
  local place = where ~= "" and where or (first(area.areaName) or "Here")
  local sky = trim(first(now.weatherDesc) or "")
  local icon = wordsIcon(sky)
  local wind = (now.winddir16Point and (now.winddir16Point .. " ") or "")
    .. (us and (tostring(now.windspeedMiles) .. " mph") or (tostring(now.windspeedKmph) .. " km/h"))
  local temp = deg(now["temp_" .. T]) .. T

  -- A day: its name, the sky at noon, the highest and lowest temperature, and its highest chance
  -- of rain or of snow, whichever is higher.
  local rows, lines = {}, {}
  for i = 1, math.min(3, #days) do
    local day = days[i]
    local hours = type(day.hourly) == "table" and day.hourly or {}
    local noon = hours[5] or hours[1] or {}
    for _, h in ipairs(hours) do if tostring(h.time) == "1200" then noon = h end end
    local rain, snow = 0, 0
    for _, h in ipairs(hours) do
      rain = math.max(rain, tonumber(h.chanceofrain) or 0)
      snow = math.max(snow, tonumber(h.chanceofsnow) or 0)
    end
    local chance = snow > rain and (snow .. "% chance of snow") or (rain .. "% chance of rain")
    local y, m, dd = tostring(day.date or ""):match("^(%d+)-(%d+)-(%d+)$")
    local name = (i == 1 and "Today") or (i == 2 and "Tomorrow")
      or (y and os.date("%A", os.time({ year = tonumber(y), month = tonumber(m), day = tonumber(dd), hour = 12 })))
      or tostring(day.date)
    local words = trim(first(noon.weatherDesc) or "")
    local range = deg(day["maxtemp" .. T]) .. " / " .. deg(day["mintemp" .. T])
    rows[#rows + 1] = { title = name, detail = words .. ", " .. chance, trailing = range, icon = wordsIcon(words) }
    lines[#lines + 1] = { name, (SYMBOL[wordsIcon(words)] or "") .. " " .. words, range, chance }
  end
  local sun = type(days[1].astronomy) == "table" and days[1].astronomy[1]
  if sun and sun.sunrise and sun.sunset then
    rows[#rows + 1] = { title = "Sunrise " .. clock(sun.sunrise) .. ", sunset " .. clock(sun.sunset), icon = "sun", color = "warn" }
  end

  -- Today's temperature every three hours, from midnight.
  local points, said = {}, {}
  for _, h in ipairs(type(days[1].hourly) == "table" and days[1].hourly or {}) do
    local n = tonumber(h["temp" .. T])
    if n then points[#points + 1] = n; said[#said + 1] = deg(n) end
  end

  local cards = {
    {
      kind = "stat", size = "4x2", title = place, icon = icon, scene = SCENE[icon] or "pond",
      value = temp, label = sky .. (now["FeelsLike" .. T] and (", feels like " .. deg(now["FeelsLike" .. T])) or ""),
      more = {
        { value = tostring(now.humidity or "–") .. "%", label = "humidity" },
        { value = wind, label = "wind" },
        { value = tostring(now.uvIndex or "–"), label = "UV" },
      },
    },
  }
  if #points >= 2 then
    cards[#cards + 1] = {
      kind = "chart", size = "4x2", style = "line", points = points,
      value = deg(days[1]["maxtemp" .. T]) .. " / " .. deg(days[1]["mintemp" .. T]), label = "Today, every 3 hours",
      labels = { "00:00", string.format("%02d:00", 3 * (#points - 1)) },
      summary = "Today's temperature every 3 hours from midnight: " .. table.concat(said, ", ") .. ".",
    }
  end
  cards[#cards + 1] = { kind = "list", size = "4x2", items = rows }

  local shown = page.show{
    title = "Weather",
    subtitle = place .. ((country and where == "") and (", " .. country) or ""),
    cards = cards,
    buttons = {
      {
        label = "City", icon = "location_on", args = "today",
        form = {
          title = "City",
          fields = { { name = "city", kind = "text", label = "City", value = where ~= "" and where or nil, hint = "Paris", max = 80, optional = true } },
        },
      },
      { label = "Refresh", icon = "refresh", args = ("today " .. where):gsub("%s+$", "") },
    },
  }
  if shown then return end
  -- No page: the weather now, as weather alone writes it, and the next days.
  log(place, fmt.stats({
    { temp, (SYMBOL[icon] and (SYMBOL[icon] .. " ") or "") .. sky },
    { tostring(now.humidity or "–") .. "%", "humidity" },
    { wind, "wind" },
    { tostring(now.uvIndex or "–"), "UV" },
  }))
  return log("Next days", fmt.table(lines, { align = "llrl" }))
end

do
  local word, rest = line:match("^(%S+)%s*(.-)$")
  if word and word:lower() == "today" then
    local where = trim((event and event.values and event.values.city) or rest or "")
    if where == "" then where = trim(options.city or "") end
    if where == "" then where = store.get("city") or "" end
    return today(where)
  end
end

local city = line
if city == "" then city = trim(options.city or "") end
-- A city saved with --default still counts until the option is set.
if city == "" then city = store.get("city") or "" end
-- An empty path makes wttr.in guess the location from your IP address.
-- One line of fields: the place, the sky's symbol and words, the temperature, humidity, wind and UV
-- index ("Tokyo|☀️ |Sunny|+25°C|36%|←9km/h|3").
local url = "https://wttr.in/" .. urlencode(city) .. "?format=%l|%c|%C|%t|%h|%w|%u"

local ok, r = pcall(http.get, url, { ["Accept-Language"] = "en" })
if not ok then return fail("No weather", "Network error: " .. tostring(r)) end
if not r.ok then return fail("No weather", "wttr.in answered HTTP " .. tostring(r.status)) end

local text = trim(r.body or "")
if text == "" or text:find("Unknown location", 1, true) then
  return fail("No weather", "wttr.in doesn't know '" .. city .. "'")
end
local f = {}
for field in (text .. "|"):gmatch("(.-)|") do f[#f + 1] = trim(field) end
if #f < 7 then return fail("No weather", "wttr.in sent something unexpected") end
local place, icon, sky, temp, humidity, wind, uv = f[1], f[2], f[3], f[4], f[5], f[6], f[7]
-- "+25°C" reads as "25°C"; below zero keeps its minus. "←9km/h" reads as "← 9 km/h".
temp = temp:gsub("^%+", "")
wind = wind:gsub("^(%D*)(%d+)%s*(.*)$", function(dir, n, unit)
  return (dir ~= "" and (dir .. " ") or "") .. n .. (unit ~= "" and (" " .. unit) or "")
end)

-- The widget's icon for wttr.in's sky symbol: a name the card draws in its colour. Nil for a
-- symbol it doesn't know: the card then has the title's first letter.
local function skyIcon(symbol)
  local function has(s) return symbol:find(s, 1, true) ~= nil end
  if has("⛈") or has("🌩") then return "storm" end
  if has("🌨") or has("❄") then return "snow" end
  if has("🌧") or has("🌦") then return "rain" end
  if has("🌫") then return "fog" end
  if has("☁") or has("⛅") then return "cloud" end
  if has("☀") then return "sun" end
  return nil
end

-- How hard it rains or snows by wttr.in's words ("Light rain shower", "Heavy snow"), 0 to 1.
local function force(words, kinds)
  words = words:lower()
  local falls = false
  for _, kind in ipairs(kinds) do falls = falls or words:find(kind, 1, true) ~= nil end
  if not falls then return 0 end
  if words:find("heavy", 1, true) or words:find("torrential", 1, true) or words:find("blizzard", 1, true) then return 1 end
  if words:find("moderate", 1, true) or words:find("thunder", 1, true) then return 0.6 end
  if words:find("light", 1, true) or words:find("drizzle", 1, true) or words:find("patchy", 1, true) then return 0.25 end
  return 0.5
end

-- A run for a second or later widget (event.instance is "2", "3"…) is for that widget's own city.
local further = event and event.instance

if line == "" and not further then
  shader.give("rain", force(sky, { "rain", "drizzle", "shower", "thunder" }))
  shader.give("snow", force(sky, { "snow", "sleet", "blizzard", "ice pellets" }))
end

-- Only background runs (no arguments) of the script's own city update the status line: "Tokyo: ☀️ 25°C".
if line == "" and not further then status(place .. ": " .. icon .. " " .. temp) end
-- Its widget, in the same runs: the temperature big, the sky under it, humidity and wind smaller.
-- A tap opens the page of the card's city.
if widget and line == "" then
  widget.show{
    title = place, icon = skyIcon(icon), value = temp, label = sky,
    more = { { value = humidity, label = "humidity" }, { value = wind, label = "wind" } },
    tap = { args = ("today " .. city):gsub("%s+$", ""), page = "plugin", label = "Open today's weather" },
    -- It runs every hour: content counts as old only after two, so the card shows no age between runs.
    staleAfter = 2 * 3600,
  }
end
if quiet then return end
-- The place is the title; under it, the temperature big, with the sky under it, then humidity,
-- wind and the UV index, smaller.
log(place, fmt.stats({
  { temp, icon .. " " .. sky },
  { humidity, "humidity" },
  { wind, "wind" },
  { uv, "UV" },
}))
