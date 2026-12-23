-- coin-dice.lua — flip a coin or roll a die, from two buttons or typed. No network.
-- @command
-- @desc Flip a coin or roll a die: a widget with two buttons. coin-dice [coin|die]
-- @usage [coin|die]
-- @title Coin and dice
-- @icon casino
-- @author Kolahal
-- @version 1.0
-- @widget buttons 2x1
-- @option sides 6|4|8|10|12|20 How many sides the die has
-- @tags coin, dice, random, decide
-- @requires 0.5.32
--
-- Usage:
--   coin-dice                   the last results
--   coin-dice coin              flip a coin: heads or tails
--   coin-dice die               roll the die: 1 to 6, or to its number of sides
--
-- Its widget, once you placed it on the widgets page, has two buttons, Coin and Die. A tap on Coin
-- flips a coin; a tap on Die rolls the die. From then on each button shows its last result as its
-- name, "Heads" or "5", beside its icon, so it shows at every size. When a result is the same as
-- the one before, it reads "Heads ×2", then "Heads ×3", so a tap always shows that it worked. Its
-- sides option sets the die: 6 sides, or 4, 8, 10, 12 or 20, and then its button reads "D20"
-- until the first roll. Each widget keeps its own results. It needs no access.

-- What started this run: a tap ("action"), the widgets page ("widget"), or you (nil).
local started = event and event.name

local word = (args or {})[1]
if word ~= nil and word ~= "coin" and word ~= "die" then
  return log(fmt.color("muted", "Usage: coin-dice [coin|die]"))
end

-- The die's sides from its option, one of its choices; 6 for anything that isn't a number of sides.
local sides = math.floor(tonumber(options.sides or "") or 6)
if sides < 2 or sides > 100 then sides = 6 end
local dieName = sides == 6 and "Die" or ("D" .. sides)

-- Each widget of this script keeps its own results: event.instance is "2", "3"… in a run for a
-- second or later widget, and nil for the first one and for a run you start.
local slot = (event and event.instance) or ""

-- Lua seeds math.random by itself as a run starts, from the clock's second and an address in
-- memory, and two runs can get the same seed. So the run's first random number is mixed with one
-- the last run left in the store, and a new one is left for the next run: each run goes on from
-- where the one before stopped. math.random(n) then picks each of 1 to n equally often.
local function seed()
  local kept = math.tointeger(tonumber(store.get("seed") or "")) or 0
  math.randomseed(math.random(0), kept ~ os.time())
  store.set("seed", tostring(math.random(0)))
end

-- The results are kept as text: "Heads" or "Tails" for the coin, and "5" for the die. Beside each,
-- how many times in a row it came: 1, or 2 when it is the same as the one before it.
local coin = store.get("coin" .. slot)
local die = store.get("die" .. slot)
local coinRun = math.tointeger(tonumber(store.get("coinRun" .. slot) or "")) or 1
local dieRun = math.tointeger(tonumber(store.get("dieRun" .. slot) or "")) or 1

-- A die of other sides keeps no result: a 17 from a d20 isn't a roll of a d6.
if die and (store.get("sides" .. slot) or "6") ~= tostring(sides) then die, dieRun = nil, 1 end

if word == "coin" then
  seed()
  local result = math.random(2) == 1 and "Heads" or "Tails"
  coinRun = result == coin and coinRun + 1 or 1
  coin = result
  store.set("coin" .. slot, coin)
  store.set("coinRun" .. slot, coinRun > 1 and tostring(coinRun) or nil)
elseif word == "die" then
  seed()
  local result = tostring(math.random(sides))
  dieRun = result == die and dieRun + 1 or 1
  die = result
  store.set("die" .. slot, die)
  store.set("dieRun" .. slot, dieRun > 1 and tostring(dieRun) or nil)
  store.set("sides" .. slot, tostring(sides))
end

-- A result as its button shows it: "Heads", or "Heads ×2" for the second time in a row.
local function shown(result, run) return run > 1 and (result .. " ×" .. run) or result end

-- Its widget: two buttons, each with its last result as its name, or Coin and Die before the first.
-- A button shows its value only where it has room for it beside its icon, and a 2x1 card on a phone
-- has none: so the result is the name, which every size shows. A tap runs this script again with
-- "coin" or "die". Its content changes only by a tap, so it counts as old only after a week.
if widget then
  widget.show{
    title = "Coin and dice", icon = "casino",
    staleAfter = 7 * 86400,
    items = {
      { label = coin and shown(coin, coinRun) or "Coin", icon = "toll", color = "accent",
        tap = { args = "coin", label = "Flip a coin" } },
      { label = die and shown(die, dieRun) or dieName, icon = "casino", color = "info",
        tap = { args = "die", label = "Roll the die" } },
    },
  }
end

-- A run by hand: the result, or the last results with what to type. A run for the widgets page or
-- for a tap logs nothing.
if started == nil then
  if word == "coin" then
    log("Coin: " .. coin)
  elseif word == "die" then
    log(dieName .. ": " .. die)
  elseif coin or die then
    local last = {}
    if coin then last[#last + 1] = "Coin: " .. coin end
    if die then last[#last + 1] = dieName .. ": " .. die end
    log(table.concat(last, ", "), "'coin-dice coin' flips a coin\n'coin-dice die' rolls the die")
  else
    log("No coin flipped or die rolled yet", "'coin-dice coin' flips a coin\n'coin-dice die' rolls the die")
  end
end
