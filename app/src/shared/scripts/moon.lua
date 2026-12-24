-- @title Moon phase
-- @icon moon
-- @desc Today's moon phase and how much of it is lit, also as a status line to pin
-- @author Kolahal
-- @version 1.5
-- @command
-- @usage
-- @at 06:00
-- @tags moon, sky
-- @requires 0.4.1
--
-- Worked out on the phone: no network, nothing it needs to be allowed. Type `moon`, or let it run
-- each morning: it logs the phase and sets it as its status line. Pin that (`plugin pin moon`) to
-- see it at the top of home.

local SYNODIC = 29.530588853 -- days from one new moon to the next
local now = os.time()

-- How far the moon is ahead of the sun at the time t (seconds since 1970), in degrees: 0 at the new moon,
-- 180 at the full one. The average, and the six largest swings around it: without them a full moon
-- comes out up to 17 hours off, and so often on the wrong day; with them, within about 40 minutes.
local function ahead(t)
  local c = (t - 946728000) / 86400 / 36525 -- centuries since 1 January 2000, 12:00 UTC
  local d = 297.8501921 + 445267.1114034 * c -- the average itself
  local sun = 357.5291092 + 35999.0502909 * c
  local moon = 134.9633964 + 477198.8675055 * c
  local function s(degrees) return math.sin(math.rad(degrees)) end
  return (d + 6.289 * s(moon) - 2.100 * s(sun) + 1.274 * s(2 * d - moon) + 0.658 * s(2 * d)
    + 0.214 * s(2 * moon) + 0.110 * s(d)) % 360
end

-- The time the moon is [degrees] ahead, close to the time t: a first step, then smaller ones.
local function near(t, degrees)
  for _ = 1, 5 do t = t + ((degrees - ahead(t) + 180) % 360 - 180) / 360 * SYNODIC * 86400 end
  return t
end

local angle = ahead(now)
local lit = math.floor((1 - math.cos(math.rad(angle))) / 2 * 100 + 0.5)
-- The phase's place in the cycle, in days of an even one: what the table below goes by.
local age = angle / 360 * SYNODIC

-- Where each phase ends, in days since the new moon: an eighth of the cycle each.
local PHASES = {
  { 1.85, "🌑", "New moon" },
  { 5.54, "🌒", "Waxing crescent" },
  { 9.23, "🌓", "First quarter" },
  { 12.92, "🌔", "Waxing gibbous" },
  { 16.61, "🌕", "Full moon" },
  { 20.30, "🌖", "Waning gibbous" },
  { 23.99, "🌗", "Last quarter" },
  { 27.68, "🌘", "Waning crescent" },
  { SYNODIC + 1, "🌑", "New moon" },
}

local icon, name
for _, p in ipairs(PHASES) do
  if age < p[1] then
    icon, name = p[2], p[3]
    break
  end
end

local line = string.format("%s %s, %d%% lit", icon, name, lit)
status(line)

-- From Kolahal 0.5.0, big numbers: how much is lit, large, then the moon's age and the next full
-- moon ("Today" on its day, also after its hour). An older Kolahal gets one line.
if fmt.stats then
  local old = (now - near(now - age * 86400, 0)) / 86400
  -- The first full moon from the start of today on.
  local t = os.date("*t", now)
  local start = os.time({ year = t.year, month = t.month, day = t.day, hour = 0 })
  local fullOn = math.floor(near(start + (180 - ahead(start)) % 360 / 360 * SYNODIC * 86400, 180))
  local full = os.date("%Y-%m-%d", fullOn) == os.date("%Y-%m-%d", now) and "Today"
    or (tonumber(os.date("%d", fullOn)) .. " " .. os.date("%b", fullOn))
  log(icon .. " " .. name, fmt.stats({ { lit .. "%", "lit" }, { string.format("%.1f", math.max(0, old)), "days old" }, { full, "full moon" } }))
else
  log(icon .. " " .. name, fmt.bold(lit .. "%") .. " lit")
end
