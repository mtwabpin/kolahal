-- world-clocks.lua: the time in the places you list, on a widget and a page. No network.
-- @title World clocks
-- @icon clock
-- @desc The time in up to 8 places you list: a widget for the first 4, and a page with a strip of the day for each
-- @author Kolahal
-- @version 1.5
-- @widget clock 2x2
-- @page
-- @tags clock, time, zones
-- @requires 0.5.38
-- @option zones "Asia/Tokyo Europe/London America/New_York" Up to 8 time zones, by name; Zone=Label names one yourself
--
-- Its widget, once you placed it on the widgets page, shows the time in the first four places. Kolahal
-- moves the clocks itself. So this plugin runs only when you place the widget, when you open its page,
-- and once in a week. At 4x2 a tap on the day strips picks an hour, and a tap beside them opens the page.
--
-- Its page has all the places, each with a strip of your day: tap a strip, or swipe along it, to see
-- the time in that card's places at another hour. A tap on the widget opens it, or `gui world-clocks`.
-- After you change its zones option, tap the widget: it then shows the new places too.
--
-- A zone is a name such as Asia/Tokyo, Europe/London or UTC. The place's name on the widget is
-- the last part of the zone's name ("New York" for America/New_York). To pick the name yourself,
-- write it after the zone: Asia/Tokyo=Tokyo_office. Write a space in a name as "_": Asia/Dubai=Head_office.
--
-- It needs no access.

-- What started this run: the widgets page ("widget"), a tap on the widget ("action"), Try again on
-- the page ("page"), or you (nil).
local started = event and event.name

-- The zones option, read into places, eight at most: each has a zone and a label. With nothing in the
-- option, the plugin shows the zones it starts with.
local MAX = 8
local function places(text)
  local list = {}
  for word in (text or ""):gmatch("[^%s,]+") do
    if #list == MAX then break end
    local zone, label = word:match("^([^=]+)=(.+)$")
    zone = zone or word
    -- Without a label of its own: the zone's last part, with spaces ("America/New_York" reads "New York").
    label = label or zone:match("([^/]+)$")
    list[#list + 1] = { zone = zone, label = (label:gsub("_", " ")) }
  end
  return list
end

local zones = places(options.zones)
if #zones == 0 then zones = places("Asia/Tokyo Europe/London America/New_York") end

-- The places from one to another, for a card: a clock card takes four at most.
local function some(from, to) return table.move(zones, from, math.min(to, #zones), 1, {}) end

-- Its widget: a clock for each of the first four places. A zone that Kolahal doesn't know is an error
-- that names it. The clocks never get old, so the content counts as current for a week: the longest there is.
local WEEK = 7 * 86400
if widget then
  widget.show{ icon = "globe", zones = some(1, 4), staleAfter = WEEK, tap = { args = "", page = "plugin", label = "Open its page" } }
end
if started == "widget" then return end

-- The page: a clock card, and a second one from five places on. A card with one place has no day
-- strip, so five places are three and two.
local first = #zones == 5 and 3 or 4
local cards = { { kind = "clock", size = "4x2", zones = some(1, first) } }
if #zones > first then cards[2] = { kind = "clock", size = "4x2", zones = some(first + 1, #zones) } end
if page.show{ title = "World clocks", cards = cards, staleAfter = WEEK } then return end

-- Where no page opens: the places, and how to see their time.
local names = {}
for i, place in ipairs(zones) do names[i] = place.label .. " (" .. place.zone .. ")" end
local where = #zones > 4 and "page: run gui world-clocks" or "widget: run widget add"
log("World clocks", table.concat(names, "\n") .. "\nTheir time is on its " .. where)
