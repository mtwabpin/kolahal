-- sleep.lua: how long you slept, going by when you put the phone down and took it up again. No network.
-- @command
-- @desc How long you slept, going by when you put the phone down at night and took it up again: the last seven nights against your goal, and when to go to bed for your next alarm. A page has every night, to correct
-- @usage []
-- @title Sleep
-- @icon bedtime
-- @author Kolahal
-- @version 1.0
-- @widget chart 4x2
-- @page page
-- @on screen-off, unlock, alarm
-- @modules nights, cards
-- @option goal 8 [number 3.00..14.00 hours] How long you want to sleep
-- @option falling 15 [number 0..90 minutes] From putting the phone down to being asleep, taken off each night
-- @tags sleep, night, bedtime, alarm, rest, health
-- @requires 1.18.0
--
-- Usage:
--   sleep          last night, the average of the week, and when to go to bed for the next alarm
--   gui sleep      the page
--
-- The widget has a bar for each of the last seven nights, with your goal as a line, and last night's hours large. In the
-- evening, once you have set an alarm, it says until when to be in bed for your goal. A tap opens the page: more nights,
-- the average, and each night with its times. A tap on a night corrects them, and Add notes one that is missing.
--
-- It measures the phone, not you: a night is the time from the last use in the evening to the first unlock from 3:00
-- on, when that is three hours or more. A look at the phone of up to 15 minutes before 6:00 doesn't end the night; its
-- minutes are taken off. Whoever reads a book in bed, or wakes up and leaves the phone alone, sees too much sleep.
-- It doesn't know nights by day, as after a night shift; those can be added by hand.
--
-- Android tells the plugin when the screen goes off, when you unlock the phone and when the next alarm changes, so it
-- begins with the first night after you switch it on. It asks for no access. The nights are kept in its own database.
--
-- For authors: this is an example of a plugin on several events with its code in three files. This one decides what a
-- run does, modules/nights.lua turns screen and unlocks into nights, and modules/cards.lua is what is shown.

local nights = require("nights")
local cards = require("cards")

local started = event and event.name
local values = event and event.values
local now = os.time()

if started == "alarm" then store.set("alarm", event.at) end
if started == "screen-off" then
  -- Many times a day, and nothing to show for it: done.
  return nights.down(now)
end
if started == "unlock" and not nights.up(now) then return end

local word, day = (args or {})[1], (args or {})[2]
local undo

if values and (word == "set" or word == "add") then
  local d = word == "set" and day or values.day
  local wrong, field = nights.write(d, values.from, values.to, now)
  if wrong then return form.error(wrong, field) end
elseif event and word == "rm" and day then
  undo = nights.remove(day)
elseif event and word == "put" and day then
  nights.put(day, args[3], args[4], args[5], args[6])
end

local alarm = tonumber(store.get("alarm"))
local facts = nights.facts(now, alarm and math.floor(alarm))
if widget then widget.show(cards.card(facts)) end

if started == "page" or started == "action" and not event.widget or word == "page" then
  local p = cards.page(facts, undo)
  if not page.show(p) then page.log(p) end
elseif not started then
  log(cards.headline(facts), cards.body(facts))
end
