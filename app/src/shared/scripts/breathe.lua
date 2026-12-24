-- breathe.lua: a circle to breathe with, for a few rounds. No network.
-- @command
-- @desc A breathing exercise: a circle that grows as you breathe in and shrinks as you breathe out, in one of three patterns, for the rounds you choose
-- @usage [478|box|slow]
-- @title Breathe
-- @icon air
-- @author Kolahal
-- @version 1.0
-- @widget buttons 4x1
-- @page
-- @web breathe.html
-- @tags breathing, calm, rest, 4-7-8, box breathing
-- @requires 1.16.0
--
-- Usage:
--   gui breathe          the exercise, in the pattern you used last
--   gui breathe box      in one pattern: 478, box or slow
--   breathe              the patterns in the log
--
-- The page has the three patterns at the top, and the circle with its rounds. Start begins, and it stops by
-- itself after the last round. It has no sound. The phone's screen goes off at its usual time: a tap
-- anywhere on the page keeps it on. Where animations are switched off on the phone, the circle stays as it
-- is and the seconds count.
--
-- The widget has a button for each pattern, which opens the page in it. The pattern and the rounds of each are
-- kept in its own store. The circle is a web card, web/breathe.html, and needs Android 11.

-- The steps of a round: what to do, and for how many seconds. most: the most rounds it takes.
local PATTERNS = {
  { id = "478", label = "4-7-8", icon = "air", rounds = 4, most = 8,
    steps = { { "in", 4 }, { "hold", 7 }, { "out", 8 } }, words = "In for 4 seconds, hold for 7, out for 8" },
  { id = "box", label = "Box", icon = "crop_square", rounds = 6, most = 30,
    steps = { { "in", 4 }, { "hold", 4 }, { "out", 4 }, { "hold", 4 } }, words = "In, hold, out and hold, 4 seconds each" },
  { id = "slow", label = "Slow", icon = "waves", rounds = 12, most = 60,
    steps = { { "in", 5 }, { "out", 5 } }, words = "In for 5 seconds, out for 5" },
}

local function find(id)
  for _, p in ipairs(PATTERNS) do if p.id == id then return p end end
end
local function roundsOf(p)
  local n = math.floor(tonumber(store.get("rounds-" .. p.id)) or p.rounds)
  return math.max(1, math.min(p.most, n))
end
local function seconds(p)
  local sum = 0
  for _, s in ipairs(p.steps) do sum = sum + s[2] end
  return sum
end

local started = event and event.name
local word, second = (args or {})[1], (args or {})[2]

local buttons = {}
for i, p in ipairs(PATTERNS) do
  -- The card has no title, so each button says what it is for.
  buttons[i] = { label = p.label, icon = p.icon, tap = { args = p.id, page = "plugin" } }
end
widget.show{ kind = "buttons", title = "Breathe", items = buttons, staleAfter = 604800 }
if started == "widget" then return end

-- The page's − and +: "rounds box 7". The page has changed already, so it only has to be kept.
if word == "rounds" and started == "page" then
  local p, n = find(second), tonumber((args or {})[3])
  if p and n then store.set("rounds-" .. p.id, tostring(math.floor(n))) end
  return
end

if word and not find(word) then
  return log(fmt.color("muted", "Usage: breathe [478|box|slow]"), "'gui breathe' opens the exercise")
end
local pattern = find(word) or find(store.get("pattern")) or PATTERNS[1]
if word then store.set("pattern", pattern.id) end

local views = {}
for i, p in ipairs(PATTERNS) do views[i] = { label = p.label, args = p.id, on = p == pattern } end
local shown = page.show{
  title = "Breathe",
  subtitle = pattern.words,
  views = views,
  cards = { {
    kind = "web", file = "breathe.html",
    data = { id = pattern.id, steps = pattern.steps, rounds = roundsOf(pattern), most = pattern.most },
    alt = "A circle that grows and shrinks with your breath. " .. pattern.words .. ". " .. roundsOf(pattern) .. " rounds.",
  } },
  staleAfter = 604800,
}
if shown then return end

local rows = { { "Pattern", "A round", "Rounds" } }
for _, p in ipairs(PATTERNS) do
  rows[#rows + 1] = { p.label, p.words, roundsOf(p) .. " of " .. seconds(p) .. " s" }
end
log("Breathe", fmt.table(rows, { header = true }) .. "\n'gui breathe' opens the exercise")
