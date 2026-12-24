-- subscriptions.lua — your subscriptions in renewal order, with their prices and the monthly total. No network.
-- @command
-- @desc Your subscriptions in renewal order, with the monthly total: a widget, and a page of them all. subscriptions [list|add|rm]
-- @usage [list|add <price> <day> [monthly|yearly] <name>|rm <n>]
-- @title Subscriptions
-- @icon calendar
-- @author Kolahal
-- @version 1.8
-- @widget list 4x2
-- @page list
-- @option currency $ The sign before each price, such as $, € or £
-- @tags subscriptions, renewals, money, list
-- @requires 0.5.38
--
-- Usage:
--   subscriptions                                  the list in the log, soonest renewal first,
--                                                  and the totals
--   subscriptions list                             the same
--   gui subscriptions                              a page of them
--   subscriptions add 10.99 15 Music               renews on the 15th of every month
--   subscriptions add 36 03-03 Password manager    renews every year on 3 March
--   subscriptions add 120 2027-01-10 yearly Domain
--                                                  every year, from that day
--   subscriptions add 9.99 2026-12-20 monthly Video
--                                                  every month, on the 20th, from that day
--   subscriptions rm 2                             delete #2 of the list
--
-- The renewal day is a day of the month (15) for a monthly one, or a date (03-03, or 2027-03-03)
-- for a yearly one. A month without that day (the 31st in April) renews on its last day. Monthly
-- or yearly can be said after the day; without it, a day of the month is monthly and a date yearly.
--
-- Its widget, once you placed it on the widgets page, shows what they cost a month in all, large,
-- over a row for each subscription, the next renewal first: its price, and the days until it
-- renews, or its date from a week on. A yearly price counts a twelfth toward the monthly total.
-- A renewal within 3 days is in the warning color. A tap on it opens the page.
--
-- The page shows what they cost a month and a year in all, and every subscription with its price
-- and when it renews, the next renewal first and named in the line under the title. A long-press
-- on a row removes it (it asks first), and Add adds one: its name, price, monthly or yearly, and
-- its next renewal, from which it renews on that day of each month (monthly) or on that date each
-- year (yearly). With its page switched off on its sheet, a tap writes the list in the log. A
-- typed command writes to the log; gui subscriptions opens the page.
--
-- Its currency option is the sign written before each price ($). Nothing is fetched and nothing is
-- paid: it is a list of dates, kept in its own store. It needs no access.

-- At most this many subscriptions.
local MAX = 40
-- A renewal this many days away or nearer is in the warning color.
local SOON = 3
local DAY = 86400

-- What started this run: the page's rows and buttons ("page"), a tap on the card ("action"), the
-- widgets page ("widget"), or you (nil). A change on the page shows on the page.
local started = event and event.name
local values = event and event.values

local now = os.date("*t")
-- Today at local noon. Noon keeps clear of the hour that a clock change adds or removes.
local today = os.time({ year = now.year, month = now.month, day = now.day, hour = 12 })

local function trim(s) return ((s or ""):gsub("^%s+", ""):gsub("%s+$", "")) end
local sign = trim(options.currency)

-- [s] cut to [n] characters, never in the middle of a letter. Text that isn't valid UTF-8 is
-- measured in bytes, so it is cut in bytes too: Lua can't find its letters.
local function cut(s, n)
  if (utf8.len(s) or #s) <= n then return s end
  local at = utf8.offset(s, n + 1)
  if not utf8.len(s) or not at then at = n + 1 end
  return s:sub(1, at - 1)
end

-- A price as people write it: "$10.99", "$1,250.00".
local function money(amount)
  local whole, cents = string.format("%.2f", amount):match("^(%d+)%.(%d+)$")
  whole = whole:reverse():gsub("(%d%d%d)", "%1,"):reverse():gsub("^,", "")
  return sign .. whole .. "." .. cents
end

-- Whether [w] is digits in groups of three after the first, split by [sep]: "1.250", "12.345.678".
-- The first group doesn't start with 0: "0.500" is half of one.
local function grouped(w, sep)
  local rest = w:match("^[1-9]%d?%d?(.*)$")
  return rest ~= nil and rest ~= "" and rest:gsub("%" .. sep .. "%d%d%d", "") == ""
end

-- "10.99", "$10.99", "1,250" or "1,250.00" as a number, and the way much of Europe writes them:
-- "10,99", "1.250" or "1.250,00". A comma before one or two last digits is a decimal comma, and
-- then points split the thousands. The currency's sign, or another sign, may come first; a point, a
-- comma or a minus sign stays: ".99" is 99 cents, and "-10" isn't a price. Nil when it isn't one.
local function parsePrice(s)
  s = s or ""
  if sign ~= "" and s:sub(1, #sign) == sign then s = s:sub(#sign + 1) end
  s = s:gsub("^[^%w%.,%-]+", "")
  local whole, cents = s:match("^([%d.]*),(%d%d?)$")
  if whole and (not whole:find(".", 1, true) or grouped(whole, ".")) then
    s = whole:gsub("%.", "") .. "." .. cents
  elseif grouped(s, ".") then
    s = s:gsub("%.", "")
  else
    s = s:gsub(",", "")
  end
  local n = tonumber(s)
  if not n or n < 0 or n > 1000000 or s:match("[^%d%.]") then return nil end
  return math.floor(n * 100 + 0.5) / 100
end

local function daysIn(y, m) return os.date("*t", os.time({ year = y, month = m + 1, day = 0, hour = 12 })).day end

-- The day [d] of a month, held to the month's last day: the 31st renews on 30 April.
local function onDay(y, m, d)
  return os.time({ year = y, month = m, day = math.min(d, daysIn(y, m)), hour = 12 })
end

-- The renewal as typed: "15" (a day of the month), "03-03", or "2027-03-03".
-- → { month (nil for a day of the month), day, year (nil without one) }, or nil.
local function parseDay(s)
  local d = (s or ""):match("^(%d%d?)$")
  if d then
    d = tonumber(d)
    if d >= 1 and d <= 31 then return { day = d } end
    return nil
  end
  local y, m
  y, m, d = (s or ""):match("^(%d%d%d%d)-(%d%d?)-(%d%d?)$")
  if not y then m, d = (s or ""):match("^(%d%d?)-(%d%d?)$") end
  if not m then return nil end
  y, m, d = tonumber(y), tonumber(m), tonumber(d)
  -- 2000 is a leap year, so 02-29 passes; 02-31 doesn't.
  local back = os.date("*t", os.time({ year = y or 2000, month = m, day = d, hour = 12 }))
  if back.month ~= m or back.day ~= d then return nil end
  return { year = y, month = m, day = d }
end

-- The next renewal of [sub], today or later. One with a first date doesn't renew before it: a yearly
-- one with a year, or a monthly one with a year and a month (a trial that ends in March).
local function nextRenewal(sub)
  if sub.yearly then
    local y = now.year
    if sub.year and sub.year > y then y = sub.year end
    local t = onDay(y, sub.month, sub.day)
    if t < today then t = onDay(y + 1, sub.month, sub.day) end
    return t
  end
  if sub.year and sub.month then
    local first = onDay(sub.year, sub.month, sub.day)
    if first > today then return first end
  end
  local t = onDay(now.year, now.month, sub.day)
  if t < today then t = onDay(now.year, now.month + 1, sub.day) end
  return t
end

local function daysUntil(t) return math.floor(os.difftime(t, today) / DAY + 0.5) end

-- When it renews: "Today", "Tomorrow", "In 6 days", then its day as Kolahal writes days, "Fri 18
-- Dec", with the year when it isn't this one.
local function when(t)
  local days = daysUntil(t)
  if days == 0 then return "Today" end
  if days == 1 then return "Tomorrow" end
  if days < 7 then return "In " .. days .. " days" end
  return fmt.day(t)
end

-- Its price and how often, on a row of the card and of the page alike: "$15.49 a month".
local function priced(sub) return money(sub.price) .. (sub.yearly and " a year" or " a month") end

-- How it renews, in words: "on the 15th of each month", "each year on 3 Mar".
local function ordinal(n)
  local suffix = "th"
  if n % 100 < 11 or n % 100 > 13 then suffix = ({ "st", "nd", "rd" })[n % 10] or "th" end
  return n .. suffix
end
local function renews(sub)
  if sub.yearly then
    return "each year on " .. sub.day .. " " .. os.date("%b", os.time({ year = 2000, month = sub.month, day = sub.day, hour = 12 }))
  end
  return "on the " .. ordinal(sub.day) .. " of each month"
end

local function save(list) store.set("items", #list > 0 and json.encode(list) or nil) end

-- An id that no subscription had before.
local function newId()
  local id = tonumber(store.get("next")) or 1
  store.set("next", tostring(id + 1))
  return id
end

-- The list, kept as JSON: { id, name, price, day, month, year, yearly }. A yearly one has a month, and
-- a year when it was given one: from when. A monthly one has both when it was given a whole date.
-- The id stays with a subscription, so Remove on a page opened before another change still finds
-- the right one. One saved up to 1.6 has none, and gets one here.
local function load()
  local raw = store.get("items")
  if not raw then return {} end
  local ok, list = pcall(json.decode, raw)
  if not ok or type(list) ~= "table" then return {} end
  local given = false
  for _, sub in ipairs(list) do
    if not sub.id then sub.id, given = newId(), true end
  end
  if given then save(list) end
  return list
end

-- The place in [list] that a word names: from 1, as a person types it, or "@" and an id, as the
-- page's rows send it. Nil when there is none.
local function placeOf(list, word)
  local id = word:match("^@(%d+)$")
  if not id then
    local n = tonumber(word)
    return n and list[n] and n
  end
  for i, sub in ipairs(list) do if sub.id == tonumber(id) then return i end end
  return nil
end

-- The list in renewal order, the soonest first; the same day by name. rm takes this order's number.
local function sorted(list)
  local at = {}
  for _, sub in ipairs(list) do at[sub] = nextRenewal(sub) end
  table.sort(list, function(a, b)
    if at[a] ~= at[b] then return at[a] < at[b] end
    return a.name < b.name
  end)
  return list, at
end

-- What they cost a month: a yearly price counts a twelfth.
local function monthly(list)
  local total = 0
  for _, sub in ipairs(list) do total = total + (sub.yearly and sub.price / 12 or sub.price) end
  return total
end

local function plural(n, one) return n .. " " .. one .. (n == 1 and "" or "s") end

-- Its widget: the monthly total large, over a row for each subscription, the next renewal first.
-- A renewal within 3 days is in the warning color. A tap anywhere opens the page. The content is
-- old at midnight, when every count of days goes down.
local function fillWidget(list, at)
  if not widget then return end
  local rows = {}
  for i, sub in ipairs(list) do
    rows[i] = {
      title = sub.name,
      detail = priced(sub),
      trailing = when(at[sub]),
      color = daysUntil(at[sub]) <= SOON and "warn" or nil,
    }
  end
  local midnight = os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 })
  widget.show{
    title = "Subscriptions", icon = "calendar", color = "info",
    lead = #list > 0 and { value = money(monthly(list)), label = "a month, " .. plural(#list, "service") } or nil,
    items = rows,
    empty = "To add one: subscriptions add 10.99 15 Music",
    tap = { args = "list", page = "plugin", label = "Open the list" },
    -- A change on another card, or typed, fills only that card or the first one. So the content
    -- is old after 15 minutes, and at midnight at the latest: this card shows the change then.
    staleAfter = math.max(60, math.min(900, midnight - os.time())),
  }
end

-- What they cost a year: a monthly price counts twelve times.
local function yearly(list)
  local total = 0
  for _, sub in ipairs(list) do total = total + (sub.yearly and sub.price or sub.price * 12) end
  return total
end

-- The page: what they cost a month and a year, and every subscription in renewal order, with the
-- next renewal in the line under the title. A long-press on a row removes it; Add adds one. The
-- page is old at midnight, when every count of days goes down. Returns false where no page can
-- open.
local function showPage(list, at)
  local rows = {}
  for _, sub in ipairs(list) do
    rows[#rows + 1] = {
      title = sub.name, detail = priced(sub),
      trailing = when(at[sub]), color = daysUntil(at[sub]) <= SOON and "warn" or nil,
      menu = { {
        label = "Remove", args = "rm @" .. sub.id, danger = true,
        form = { title = "Remove " .. cut(sub.name, 30) .. "?", button = "Remove" },
      } },
    }
  end
  local cards
  local subtitle
  if #list == 0 then
    cards = { { kind = "list", items = rows, empty = "No subscriptions yet. Tap Add to add one" } }
  else
    cards = {
      {
        kind = "stat", size = "4x1", icon = "calendar", value = money(monthly(list)), label = "A month in all",
        more = { { value = money(yearly(list)), label = "a year" } },
      },
      { kind = "list", title = "All", badge = tostring(#list), items = rows },
    }
    -- "Next: Music, in 3 days"; "today", "tomorrow", or its day from a week on.
    local first = list[1]
    local days = daysUntil(at[first])
    local words = (days == 0 and "today") or (days == 1 and "tomorrow") or (days < 7 and ("in " .. days .. " days"))
      or ("on " .. fmt.day(at[first]))
    subtitle = "Next: " .. cut(first.name, 40) .. ", " .. words
  end
  return page.show{
    title = "Subscriptions",
    subtitle = subtitle,
    cards = cards,
    refresh = { args = "list" },
    staleAfter = math.max(60, os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 }) - os.time()),
    buttons = { {
      label = "Add", icon = "add", args = "add",
      form = { title = "Add a subscription", button = "Add", fields = {
        { name = "name", kind = "text", label = "Name", hint = "Music", max = 80 },
        { name = "price", kind = "number", label = "Price", min = 0, max = 1000000, decimals = 2, unit = sign ~= "" and cut(sign, 8) or nil },
        { name = "period", kind = "choice", label = "Renews", choices = { "monthly", "yearly" }, value = "monthly" },
        { name = "next", kind = "date", label = "Next renewal", value = "today" },
      } },
    } },
  }
end


local function usage()
  log("Usage: subscriptions [<word> …]",
    "add <price> <day> [monthly|yearly] <name>\nSuch as subscriptions add 10.99 15 Music\nrm <n>")
end

local cmd, rest = (argline or ""):match("^%s*(%S*)%s*(.-)%s*$")

-- The page's Add: its form's name, price, monthly or yearly, and next renewal.
if cmd == "add" and values then
  local name = cut(trim(values.name), 80)
  local price = tonumber(values.price)
  local y, m, d = tostring(values.next or ""):match("^(%d%d%d%d)-(%d%d)-(%d%d)$")
  if name == "" then return form.error("A name, such as Music", "name") end
  if not price or price < 0 then return form.error("Not a price", "price") end
  if not y then return form.error("Not a date", "next") end
  local list = load()
  if #list >= MAX then return form.error("The list has " .. MAX .. " subscriptions already") end
  local sub = { id = newId(), name = name, price = math.floor(price * 100 + 0.5) / 100, day = tonumber(d) }
  sub.month, sub.year = tonumber(m), tonumber(y)
  if values.period == "yearly" then sub.yearly = true end
  list[#list + 1] = sub
  save(list)
  local at
  list, at = sorted(list)
  fillWidget(list, at)
  if started == "page" then return showPage(list, at) end
  return log("Added " .. name .. ": " .. money(sub.price) .. (sub.yearly and " a year" or " a month"), "Renews " .. renews(sub))
end

if cmd == "add" then
  local priceText, dayText, after = rest:match("^(%S+)%s+(%S+)%s*(.*)$")
  local price, day = parsePrice(priceText), parseDay(dayText)
  if not price then return log("Not a price: " .. (priceText or "?"), "Such as subscriptions add 10.99 15 Music") end
  if not day then return log("Not a renewal day: " .. (dayText or "?"), "A day of the month (15), or a date (03-03)") end
  local period, name = after:match("^(%S+)%s*(.*)$")
  if period == "monthly" or period == "yearly" then after = name else period = nil end
  name = cut(trim(after), 80)
  if name == "" then return usage() end
  local yearly = period == "yearly" or (period == nil and day.month ~= nil)
  if yearly and not day.month then
    return log("A yearly renewal needs its date", "Such as subscriptions add 36 03-03 yearly " .. name)
  end
  local list = load()
  if #list >= MAX then return log("The list has " .. MAX .. " subscriptions already", "'subscriptions rm <n>' deletes one") end
  local sub = { id = newId(), name = name, price = price, day = day.day, yearly = yearly or nil }
  if yearly or day.year then sub.month, sub.year = day.month, day.year end
  list[#list + 1] = sub
  save(list)
  local at
  list, at = sorted(list)
  fillWidget(list, at)
  local next = when(at[sub])
  -- In the middle of a line: "next tomorrow", "next in 6 days"; a date keeps its capital.
  if daysUntil(at[sub]) < 7 then next = next:lower() end
  return log("Added " .. name .. ": " .. money(price) .. (yearly and " a year" or " a month"),
    "Renews " .. renews(sub) .. ", next " .. next .. "\nMonthly total " .. money(monthly(list)))
end

if cmd == "rm" then
  local list, at = sorted(load())
  local n = placeOf(list, rest)
  if not n then
    -- Removed since the page was opened: the page shows the list as it is.
    if started == "page" then return showPage(list, at) end
    if rest:match("^@") then return log("No longer in the list") end
    return log("No subscription #" .. (rest ~= "" and rest or "?"), "'subscriptions' lists them", { copy = "subscriptions" })
  end
  local sub = table.remove(list, n)
  save(list)
  list, at = sorted(list)
  fillWidget(list, at)
  if started == "page" then return showPage(list, at) end
  -- What puts it back, as it would be typed: a date for a yearly one, else the day of the month.
  local day = tostring(sub.day)
  if sub.yearly or sub.year then
    day = (sub.year and (sub.year .. "-") or "") .. string.format("%02d-%02d", sub.month, sub.day)
  end
  local again = "subscriptions add " .. string.format("%.2f", sub.price) .. " " .. day ..
    (sub.yearly and " yearly " or " monthly ") .. sub.name
  return log("Removed " .. sub.name, "To add it back: " .. again, { copy = again })
end

if cmd ~= "" and cmd ~= "list" then return usage() end

-- list (gui subscriptions, the card's tap): the page where one opens. Else, and with no words, the
-- list in the log; and the card. A run the widgets page asked for logs nothing.
local list, at = sorted(load())
fillWidget(list, at)
if event and event.name == "widget" then return end
local asked = started == "page" or ((started == nil or started == "action") and cmd == "list")
if asked and showPage(list, at) then return end
if #list == 0 then
  return log("No subscriptions yet", "To add one: subscriptions add 10.99 15 Music", { copy = "subscriptions add 10.99 15 Music" })
end
local rows = { { "#", "Name", "Price", "Renews" } }
for i, sub in ipairs(list) do
  local renewal = when(at[sub])
  if daysUntil(at[sub]) <= SOON then renewal = fmt.color("warn", renewal) end
  rows[#rows + 1] = { tostring(i), sub.name, money(sub.price) .. (sub.yearly and " a year" or " a month"), renewal }
end
log("Subscriptions", fmt.stats({ { money(monthly(list)), "a month" }, { money(yearly(list)), "a year" } }) .. "\n" ..
  fmt.table(rows, { header = true, align = "llrr" }))
