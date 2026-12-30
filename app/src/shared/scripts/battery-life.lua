-- battery-life.lua: how long the battery still lasts, and what it loses in use and not in use. No network.
-- @command
-- @desc How long the battery still lasts at the pace of the last hours, what it loses an hour in use and not in use, and your charges: a widget, and a page with the last day and two weeks
-- @usage []
-- @title Battery life
-- @icon battery
-- @author Kolahal
-- @version 1.1
-- @widget stat 2x1
-- @page page
-- @on charger, unplug, battery, unlock, screen-off
-- @every 1h
-- @modules samples, cards
-- @tags battery, charging, drain, standby, screen on, power
-- @requires 1.17.0
--
-- Usage:
--   battery-life         the level, how long it lasts, and what it used since the charger came out
--   gui battery-life     the page
--
-- The widget has the level now, how long that lasts at the pace of your last hours away from the charger, and a line of
-- the last 24 hours. While it charges, it says when it is full. A tap opens the page: the last day as a line, what the
-- battery loses an hour in use and while the phone lies there, what each of the last 14 days used, and the charges.
--
-- It notes the level when you unlock the phone, when the screen goes off, at the charger, and once an hour. In use is
-- from an unlock to the screen going off; the rest, the glances at the lock screen too, is not in use. It can't know
-- what was before you switched it on, so the first words about how long it lasts come after two hours without the
-- charger. "About" means that: an evening of video takes more than a morning in a pocket.
--
-- 15 days are kept, in the plugin's own database. It asks for no access. A run takes a few thousandths of a second.
--
-- For authors: this is an example of a plugin on several events with its code in three files. This one decides what a
-- run does, modules/samples.lua keeps the levels and works out what they say, and modules/cards.lua is what is shown.

local samples = require("samples")
local cards = require("cards")

local started = event and event.name
local now = os.time()
samples.add(event, now)

local paged = started == "page" or (args or {})[1] == "page"
-- An unlock happens a hundred times a day: with no card to fill and nothing to say, the run is over here.
local card = widget and allowed("widget")
if started and not paged and not card then return end

local facts = samples.facts(now)
if card then widget.show(cards.card(facts)) end

if paged then
  local p = cards.page(facts, samples.days(now, 14), samples.charges(now, 20))
  if not page.show(p) then page.log(p) end
elseif not started then
  log(cards.headline(facts), cards.body(facts))
end
