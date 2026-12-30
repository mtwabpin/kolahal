-- @title Moon phase
-- @icon moon
-- @desc Today's moon phase and how much of it is lit, also as a status line to pin. Its page has the next phases and a year of full moons
-- @author Kolahal
-- @version 1.6
-- @command
-- @usage
-- @page
-- @at 06:00
-- @tags moon, sky
-- @requires 0.5.38
--
-- Worked out on the phone: no network, nothing it needs to be allowed. Type `moon`, or let it run
-- each morning: it logs the phase and sets it as its status line. Pin that (`plugin pin moon`) to
-- see it at the top of home.
--
-- `gui moon` opens its page: the phase today, the day of each phase to come, and the full moons of the
-- next 12 months, in your phone's time zone.

local SYNODIC = 29.530588853 -- days from one new moon to the next
local now = os.time()

-- How far the moon is ahead of the sun at the time t (seconds since 1970), in degrees: 0 at the new moon,
-- 180 at the full one. The average, and the largest swings around it (Meeus, Astronomical Algorithms):
-- without them a full moon comes out up to 17 hours off; with them, within about 10 minutes until 2050.
-- Also gives [node], which says how far the moon is above or below the sun's path.
local function ahead(t)
  -- Centuries since 1 January 2000, 12:00, by the even clock of astronomy: about 69 seconds ahead of UTC.
  local c = (t + 69 - 946728000) / 86400 / 36525
  local d = 297.8501921 + 445267.1114034 * c -- the average itself
  local sun = 357.5291092 + 35999.0502909 * c
  local moon = 134.9633964 + 477198.8675055 * c
  local node = 93.2720950 + 483202.0175233 * c -- from where the moon's path crosses the sun's
  local function s(degrees) return math.sin(math.rad(degrees)) end
  return (d + 6.289 * s(moon) - 2.100 * s(sun) + 1.274 * s(2 * d - moon) + 0.658 * s(2 * d)
    + 0.214 * s(2 * moon) - 0.114 * s(2 * node) + 0.059 * s(2 * d - 2 * moon) + 0.057 * s(2 * d - sun - moon)
    + 0.053 * s(2 * d + moon) + 0.046 * s(2 * d - sun) - 0.041 * s(sun - moon) - 0.035 * s(d)
    - 0.030 * s(sun + moon) - 0.020 * s(2 * sun)) % 360, node
end

-- The time the moon is [degrees] ahead, close to the time t: a first step, then smaller ones.
local function near(t, degrees)
  for _ = 1, 5 do t = t + ((degrees - ahead(t) + 180) % 360 - 180) / 360 * SYNODIC * 86400 end
  return t
end

local angle, node = ahead(now)
-- How much is lit, from the angle, with two small corrections: the sun is not endlessly far away (0.147
-- degrees), and the moon is up to 5.13 degrees above or below the sun's path.
local seen = math.cos(math.rad(angle + 0.147 * math.sin(math.rad(angle)))) * math.cos(math.rad(5.13 * math.sin(math.rad(node))))
local lit = math.floor((1 - seen) / 2 * 100 + 0.5)
-- The moon's age, in days since the new moon.
local old = string.format("%.1f", math.max(0, (now - near(now - angle / 360 * SYNODIC * 86400, 0)) / 86400))

-- The first time from the start of today on that the moon is [degrees] ahead: a phase is today's on
-- its whole day, also after its hour.
local t = os.date("*t", now)
local start = os.time({ year = t.year, month = t.month, day = t.day, hour = 0 })
local function coming(degrees)
  return math.floor(near(start + (degrees - ahead(start)) % 360 / 360 * SYNODIC * 86400, degrees))
end
local function today(at) return os.date("%Y-%m-%d", at) == os.date("%Y-%m-%d", now) end
local fullOn = coming(180)

-- The four main phases, a quarter of the cycle apart, and the four between them.
local MAIN = { { "🌑", "New moon" }, { "🌓", "First quarter" }, { "🌕", "Full moon" }, { "🌗", "Last quarter" } }
local BETWEEN = { { "🌒", "Waxing crescent" }, { "🌔", "Waxing gibbous" }, { "🌖", "Waning gibbous" }, { "🌘", "Waning crescent" } }

-- Today's name: a main phase only on its own day, on every other day the one between two of them.
local phase = BETWEEN[math.floor(angle / 90) + 1]
for i, p in ipairs(MAIN) do
  if today(coming((i - 1) * 90)) then phase = p end
end
local icon, name = phase[1], phase[2]

local line = string.format("%s %s, %d%% lit", icon, name, lit)
status(line)

-- The page, when you started this run or tapped Refresh on the page. The timer opens none.
if event == nil or event.name == "page" then
  -- How far off a day is, "in 12 days", counted from noon to noon, which a clock change doesn't move.
  -- Nothing for today and tomorrow: fmt.day says those in words.
  local function noon(at)
    local d = os.date("*t", at)
    return os.time({ year = d.year, month = d.month, day = d.day, hour = 12 })
  end
  local function away(at)
    local days = math.floor((noon(at) - noon(now)) / 86400 + 0.5)
    return days > 1 and "in " .. days .. " days" or nil
  end

  -- The next of each main phase, the soonest first.
  local phases = {}
  for i, p in ipairs(MAIN) do
    local on = coming((i - 1) * 90)
    phases[i] = { on = on, row = { p[1] .. " " .. p[2], fmt.day(on), away(on) } }
  end
  table.sort(phases, function(a, b) return a.on < b.on end)
  for i, p in ipairs(phases) do phases[i] = p.row end

  -- The full moons from today to the same day next year.
  local fulls, on = {}, fullOn
  local last = os.time({ year = t.year + 1, month = t.month, day = t.day, hour = 0 })
  while on < last do
    fulls[#fulls + 1] = { fmt.day(on), away(on) }
    on = math.floor(near(on + SYNODIC * 86400, 180))
  end

  if page.show{
    title = "Moon phase",
    refresh = { args = "" },
    staleAfter = 3600,
    cards = {
      { kind = "stat", size = "4x2", value = icon .. " " .. name, label = "Today",
        more = { { value = lit .. "%", label = "lit" }, { value = old, label = "days old" } } },
      { kind = "table", title = "Next phases", rows = phases, align = "llr" },
      { kind = "table", title = "Full moons, the next 12 months", rows = fulls, align = "lr" },
      { kind = "text", text = "The days are in your time zone. A phase within 10 minutes of midnight can be a day off." },
    },
  } then return end
end

-- In the log, big numbers: how much is lit, large, then the moon's age and the next full moon.
local full = today(fullOn) and "Today"
  or (tonumber(os.date("%d", fullOn)) .. " " .. os.date("%b", fullOn))
log(icon .. " " .. name, fmt.stats({ { lit .. "%", "lit" }, { old, "days old" }, { full, "full moon" } }))
