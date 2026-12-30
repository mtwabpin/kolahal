-- unlock-times.lua — how often and when you unlock the phone: today hour by hour, each day's first unlock, the longest stretch without one, the last 7 days, and a page of them all. No network.
-- @title Unlocks
-- @icon lock_clock
-- @desc How often and when you unlock the phone: today hour by hour, each day's first unlock, today's longest stretch without one, or the last 7 days: a widget. Its page shows them all, with 30 days, each named
-- @author Kolahal
-- @version 2.0
-- @widget chart 2x2
-- @page today
-- @on unlock
-- @option view hours|first|longest|days What a card shows: today's unlocks by the hour, the first unlock of each day, today's longest stretch without one, or the unlocks of each of the last 7 days
-- @tags unlocks, screen time, chart
-- @requires 0.5.38
--
-- Usage:
--   plugin run unlock-times        today's unlocks, the first one, and the longest stretch without one
--   plugin run unlock-times days   the unlocks of each of the last 7 days, and the 7 days before
--   gui unlock-times               its page of today
--   gui unlock-times days          its page of the last 30 days
--
-- Its widget, once you placed it on the widgets page, shows one of four views, picked with the
-- view option:
--   hours    today's unlocks large, over a bar for each hour since midnight; the label names the
--            hour with the most
--   first    the time of today's first unlock large, over a bar for each of the last 7 days' first
--            unlock (a later unlock is a taller bar), with the week's average as a dashed line
--   longest  today's longest stretch without an unlock and when it was, and the time between the
--            last two unlocks. Today here starts at the day's first unlock: the night before it is left out,
--            so the night's sleep is never the answer. A stretch runs from one unlock to the next,
--            so the minutes the phone was in use after an unlock are in it too
--   days     today's unlocks large, over a bar for each of the last 7 days, the oldest first. With a
--            daily limit for unlocks (config set usage.unlock-limit 40), the limit is a dashed line
--            across the bars, so the days over it stand above it
-- To see more than one view, place the widget again and set the further card's view on its
-- settings page, under This card. Starting a card at 2x1 suits the longest view.
-- A tap on a card opens its page, which has two views: Days from the days card, Today from the
-- others. Today: today's unlocks by the hour, the busiest hour called out;
-- today's longest stretch without one, with when it was and the time between the last two
-- unlocks; and a bar for each of the last 30 days' first unlock, each named, with their average as a
-- dashed line. Days: today's count with the average of the 7 days before today and that of the 7
-- days before them; how many days were over your limit; and a bar for each of the last 30 days that Kolahal
-- has a count for, each named, with their average, the busiest called out and those over the limit in
-- the warning color.
-- A drag down at the top shows it again. With its page switched off on its sheet, a tap logs the
-- same view and turns home to the log, as a run by hand does. A run by hand writes to the log;
-- gui unlock-times opens the page.
--
-- It runs at each unlock and keeps the times in its own store: today's unlocks, and the first
-- unlock of each of the last 30 days. Android tells of an unlock at most once in 30 seconds, and
-- the times from before the plugin was switched on can't be read, so the log starts then: until
-- it has a day or a week, the cards say since when they count. The counts of today and of each day
-- are the ones the unlocks command shows. It needs no access.

-- What started this run: an unlock, the widgets page ("widget"), a tap ("action"), a tap on its
-- page ("page"), or you (nil).
local started = event and event.name
local word = (args or {})[1]

-- The days the first view shows: today and the 6 before it. The days of first unlocks kept, for
-- the page: 30.
local DAYS, KEEP = 7, 30

local now = os.time()
-- The time `t` as the clock reads it: its year, month, day, hour, minute and weekday, as
-- os.date("*t") has them. Kolahal keeps one reading of the clock for every plugin, so while
-- another plugin reads it (an unlock starts several at once), os.date can hand back part of that
-- one's time instead. A reading that doesn't turn back into `t` is read again; nil when none does.
local function reading(t)
  for _ = 1, 100 do
    local r, check = os.date("*t", t), {}
    for k, v in pairs(r) do check[k] = v end
    if os.time(check) == t then return r end
  end
end
local today = reading(now)
-- No reading of the clock to go by: this run keeps nothing, and the next one tries again.
if not today then return end

-- The noon of the day that was `back` days before today, as os.time's fields. Noon keeps clear of
-- the hour that a clock change adds or removes. os.time puts the fields right ("December 0" is
-- November 30) without reading the clock, so the day is always the one asked for.
local function dayOf(back)
  local d = { year = today.year, month = today.month, day = today.day - back, hour = 12 }
  os.time(d)
  return d
end
local function noon(back) return os.time(dayOf(back)) end
-- That day as "2026-12-04".
local function day(back)
  local d = dayOf(back)
  return string.format("%04d-%02d-%02d", d.year, d.month, d.day)
end
-- That day's short name: "Mon".
local WEEKDAYS = { "Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat" }
local function weekday(back) return WEEKDAYS[dayOf(back).wday] end
local MONTHS = { "Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec" }
local midnight = os.time({ year = today.year, month = today.month, day = today.day, hour = 0 })
-- The next midnight. On the day of a clock change it is 23 or 25 hours after the last one.
local tomorrow = os.time({ year = today.year, month = today.month, day = today.day + 1, hour = 0 })

-- A time of day in Kolahal's words: "07:40", or "7:40 AM" with its 12-hour clock.
local clock = fmt.clock
-- Minutes after midnight on the day `back` days before today (a decimal number of minutes is
-- fine), as a time of day: "07:20".
local function minutesClock(m, back)
  return clock(os.time({ year = today.year, month = today.month, day = today.day - (back or 0), hour = 0, min = math.floor(m + 0.5) }))
end
-- Seconds in Kolahal's words: "1h 54m", "2h" or "18m".
local duration = fmt.duration

-- When the log began: the first run of this plugin. Unlocks from before it are not in the log.
local start = tonumber(store.get("start"))
if not start then
  start = now
  store.set("start", tostring(now))
end
-- The log began today: the cards say since when they count.
local startedToday = start >= midnight

-- Today's unlocks, oldest first, as times in seconds: "1764830400 1764834000". A list kept for
-- another day is yesterday's, and starts again. A time that isn't today's is left out: a run
-- before 1.8 could keep a list under the wrong day.
local times = {}
if store.get("day") == day(0) then
  for t in (store.get("times") or ""):gmatch("%d+") do
    t = tonumber(t)
    if t >= midnight and t < tomorrow then times[#times + 1] = t end
  end
end
-- The last unlock and the one before it, either of which may be yesterday's: the time between them.
local last = tonumber(store.get("last"))
local previous = tonumber(store.get("previous"))

-- Each day's first unlock in minutes after midnight, kept for 30 days: "2026-12-03=408 2026-12-04=395".
-- A day out of those 30, or minutes past the day's end, are left out, and the next unlock keeps
-- the rest.
local firsts = {}
local oldest, newest = day(KEEP - 1), day(0)
for d, m in (store.get("firsts") or ""):gmatch("(%d+%-%d+%-%d+)=(%d+)") do
  m = tonumber(m)
  if d >= oldest and d <= newest and m < 24 * 60 then firsts[d] = m end
end

-- An unlock: add it to the log. It is the day's first only when the log ran through the midnight
-- before it; otherwise an earlier unlock today may be missing. Its minutes are read off the clock,
-- not counted from midnight: on the day of a clock change those differ by an hour.
if started == "unlock" then
  if #times == 0 and start < midnight then firsts[day(0)] = today.hour * 60 + today.min end
  times[#times + 1] = now
  previous, last = last, now
  local kept = {}
  for back = KEEP - 1, 0, -1 do
    local d = day(back)
    if firsts[d] then kept[#kept + 1] = d .. "=" .. math.floor(firsts[d]) end
  end
  store.set("day", day(0))
  store.set("times", table.concat(times, " "))
  store.set("last", tostring(now))
  if previous then store.set("previous", tostring(previous)) end
  store.set("firsts", table.concat(kept, " "))
  -- With no widget placed, the log is all there is to do.
  if not (widget and allowed("widget")) then return end
end

-- Today's count, as the unlocks command has it: it counts every unlock, from midnight. The log
-- can have fewer (one in 30 seconds, and none before it began).
local count = math.max(math.floor(device.unlocks() or 0), #times)

-- The unlocks in each hour from midnight to now, and the busiest hour (the earlier one on a tie).
local hours, busiest = {}, nil
for h = 0, today.hour do hours[h + 1] = 0 end
for _, t in ipairs(times) do
  local h = (reading(t) or {}).hour
  if h and hours[h + 1] then hours[h + 1] = hours[h + 1] + 1 end
end
for h, n in ipairs(hours) do
  if n > 0 and (not busiest or n > hours[busiest]) then busiest = h end
end
-- The start of the `h`th hour of today, the first being midnight's, as a time of day: "14:00".
local function hourName(h) return clock(os.time({ year = today.year, month = today.month, day = today.day, hour = h - 1 })) end

-- Today's longest stretch between two unlocks. The first unlock starts the day's first stretch.
local longest, from, to = nil, nil, nil
for i = 2, #times do
  local gap = times[i] - times[i - 1]
  if not longest or gap > longest then longest, from, to = gap, times[i - 1], times[i] end
end

-- The first unlock of each kept day, as hours after midnight (6.8 is 06:48), the oldest first,
-- and the week's average of them.
local points, pointDays, sum = {}, {}, 0
for back = DAYS - 1, 0, -1 do
  local m = firsts[day(back)]
  if m then
    points[#points + 1] = m / 60
    pointDays[#pointDays + 1] = back
    sum = sum + m
  end
end
local average = #points > 0 and sum / #points or nil

-- The time between the last two unlocks, in words; nil until the log has two.
local apart = (last and previous) and (last - previous < 60 and "Under 1m" or duration(last - previous)) or nil

-- The view a card shows: its own option on a further card, the plugin's on the first one.
local view = options.view
if view ~= "first" and view ~= "longest" and view ~= "days" then view = "hours" end

-- A tap on a card runs this plugin with the page's view that has more of it, and opens the page.
local tap = { args = "today", page = "plugin", label = "Show today's unlocks" }
if view == "days" then tap.args, tap.label = "days", "Show 30 days" end

-- Your daily limit for unlocks, nil without one: a dashed line across the days' bars.
local limit = device.unlockLimit()
if limit then limit = math.floor(limit) end
-- The unlocks of each of the last `n` days that Kolahal has a count for, as the unlocks command
-- counts them, the oldest first: the last one is today's, the same number as on the other views.
local function countsOf(n)
  local counts = device.unlocks(n)
  counts[math.max(1, #counts)] = count
  return counts
end

local function showHours()
  local label = count == 1 and "Unlock today" or "Unlocks today"
  if busiest then label = label .. ", most at " .. hourName(busiest) end
  if startedToday then label = label .. ", bars from " .. clock(start) end
  local said = string.format("%d %s today", count, count == 1 and "unlock" or "unlocks")
  if busiest then
    said = said .. string.format("; the most, %d, between %s and %s", hours[busiest], hourName(busiest),
      hourName(busiest + 1))
  end
  if startedToday then said = said .. ". Kept from " .. clock(start) end
  widget.show{
    kind = "chart", title = "Unlocks by hour", icon = "unlock", color = "link",
    style = "bars", points = hours, min = 0,
    value = tostring(count), label = label,
    labels = #hours > 1 and { hourName(1), hourName(#hours) } or nil,
    summary = said .. ".",
    tap = tap,
    -- A further card gets no unlock runs: it runs again when seen after 5 minutes.
    staleAfter = 300,
  }
end

local function showFirst()
  local first = firsts[day(0)]
  -- The card changes only with a day's first unlock. Once today's is kept, or when the log began
  -- today and has none to keep, the content is old at midnight. Until then it is old after 5
  -- minutes: the unlock's run fills only the first card, so a further card asks again.
  local life = math.max(60, tomorrow - now)
  if not (first or startedToday) then life = math.min(300, life) end
  -- No first unlock kept for any day: the log began today. The card says when it starts.
  if #points == 0 then
    widget.show{
      kind = "stat", title = "First unlock", icon = "sun", color = "accent",
      value = first and minutesClock(first) or "–",
      label = startedToday and "First unlocks show from tomorrow" or "No unlock yet today",
      tap = tap,
      staleAfter = life,
    }
    return
  end
  local low, high = average / 60, average / 60
  for _, p in ipairs(points) do
    low, high = math.min(low, p), math.max(high, p)
  end
  local said = first and ("First unlock today at " .. minutesClock(first)) or "No unlock yet today"
  if #points > 1 then said = said .. "; the week's average is " .. minutesClock(average) end
  widget.show{
    kind = "chart", title = "First unlock", icon = "sun", color = "accent",
    style = "bars", points = points,
    -- A later unlock is a taller bar: the scale starts an hour before the earliest.
    min = math.max(0, math.floor(low) - 1), max = math.min(24, math.floor(high) + 1),
    value = first and minutesClock(first) or "–",
    label = first and "First unlock today" or "No unlock yet today",
    labels = #points > 1 and {
      weekday(pointDays[1]),
      pointDays[#pointDays] == 0 and "Today" or weekday(pointDays[#pointDays]),
    } or nil,
    goal = #points > 1 and { value = average / 60, label = "Average " .. minutesClock(average) } or nil,
    summary = said .. ".",
    -- Until the log has a week, a large card's last line says since when it counts.
    footer = #points < DAYS and start >= noon(DAYS) and ("Unlock times kept since " .. fmt.day(start))
      or nil,
    tap = tap,
    staleAfter = life,
  }
end

local function showLongest()
  -- The time between the last two unlocks. The time since the last one would always be a moment:
  -- the unlock that shows the card has just happened. It needs two unlocks in the log.
  local between
  if apart then
    between = { value = apart, label = "Last two apart" }
  else
    between = { value = "–", label = last and "One unlock kept so far" or "No unlock kept yet" }
  end
  local value, label
  if longest then
    value = duration(longest)
    label = (startedToday and ("Longest since " .. clock(start)) or "Longest today") ..
      ", " .. clock(from) .. " to " .. clock(to)
  else
    -- No stretch yet: it needs two unlocks today.
    local which = #times == 0 and "No unlock" or "One unlock"
    value = "–"
    label = which .. (startedToday and (" since " .. clock(start)) or (#times == 0 and " yet today" or " so far today"))
  end
  widget.show{
    kind = "stat", title = "Longest without unlocking", icon = "leaf", color = "good",
    value = value, label = label, more = { between },
    tap = tap,
    -- A further card gets no unlock runs: it runs again when seen after 5 minutes.
    staleAfter = 300,
  }
end

local function showDays()
  local counts = countsOf(DAYS)
  -- The top of the bars: the busiest day, or the limit, so a week under it has the line above.
  local most, said = math.max(1, limit or 0), {}
  for i, c in ipairs(counts) do
    most = math.max(most, c)
    said[i] = (i == #counts and "Today" or weekday(#counts - i)) .. " " .. math.floor(c)
  end
  widget.show{
    kind = "chart", title = "Unlocks", icon = "unlock",
    style = "bars", points = counts, min = 0, max = most,
    value = tostring(count), label = count == 1 and "Unlock today" or "Unlocks today",
    labels = #counts > 1 and { weekday(#counts - 1), "Today" } or nil,
    -- A screen reader hears the limit first, then each day.
    summary = (limit and "Limit " .. limit .. " a day. " or "") .. table.concat(said, ", ") .. ".",
    goal = limit and { value = limit, label = "Limit" } or nil,
    tap = tap,
    -- A further card gets no unlock runs: it runs again when seen after 5 minutes.
    staleAfter = 300,
  }
end

-- Its widget: the card's view. A run you start, like an unlock's run, fills the first card when one
-- is placed.
if widget then
  if view == "first" then showFirst()
  elseif view == "longest" then showLongest()
  elseif view == "days" then showDays()
  else showHours() end
end

-- The page's two views, the one that shows marked.
local function views(on)
  return {
    { label = "Today", args = "today", on = on == "today" },
    { label = "Days", args = "days", on = on == "days" },
  }
end

-- Today's page: today's unlocks by the hour, each hour named; today's longest stretch without one,
-- with when it was and the time between the last two unlocks; and a bar for each of the last 30
-- days' first unlock (a later unlock is a taller bar), each named, with their average as a dashed
-- line. A card with nothing to show yet is left out:
-- the stretch until there is one, and the bars until there are two days; with only today's first
-- unlock, its time. Returns false where no page can open.
local function showToday()
  local cards = {}
  local hourNames = {}
  for h = 1, #hours do hourNames[h] = hourName(h) end
  cards[#cards + 1] = {
    kind = "chart", size = "4x2", style = "bars", color = "link", points = hours, min = 0,
    title = "By hour",
    value = tostring(count),
    label = (count == 1 and "Unlock today" or "Unlocks today") .. (startedToday and (", bars from " .. clock(start)) or ""),
    labels = hourNames,
  }
  if longest then
    cards[#cards + 1] = {
      kind = "stat", size = "4x1", color = "good", value = duration(longest), label = "Longest without unlocking",
      more = { { value = clock(from) .. " – " .. clock(to), label = "When" }, { value = apart or "–", label = "Last two apart" } },
    }
  end
  -- The first unlock of each kept day, as hours after midnight, the oldest first, each with its
  -- day's name and its time, and their average.
  local month, names, words, sum = {}, {}, {}, 0
  for back = KEEP - 1, 0, -1 do
    local m = firsts[day(back)]
    if m then
      month[#month + 1] = m / 60
      names[#names + 1] = fmt.day(noon(back))
      words[#words + 1] = minutesClock(m, back)
      sum = sum + m
    end
  end
  local first = {
    kind = "chart", size = "4x2", style = "bars", color = "accent", points = month,
    title = "First unlock",
    value = firsts[day(0)] and minutesClock(firsts[day(0)]) or "–",
    label = firsts[day(0)] and "Today" or "None kept today",
    labels = names, texts = words,
  }
  if #month > 1 then
    local mean = sum / #month
    local low, high = mean / 60, mean / 60
    for _, p in ipairs(month) do low, high = math.min(low, p), math.max(high, p) end
    -- A later unlock is a taller bar: the scale starts an hour before the earliest.
    first.min, first.max = math.max(0, math.floor(low) - 1), math.min(24, math.floor(high) + 1)
    first.goal = { value = mean / 60, label = "Average " .. minutesClock(mean) }
    cards[#cards + 1] = first
  elseif firsts[day(0)] then
    cards[#cards + 1] = { kind = "stat", size = "4x1", color = "accent", value = minutesClock(firsts[day(0)]),
      label = "First unlock today" }
  end
  return page.show{
    title = "Unlocks",
    subtitle = startedToday and ("Kept since " .. clock(start)) or ("Today, " .. weekday(0) .. " " .. today.day .. " " .. MONTHS[today.month]),
    views = views("today"),
    refresh = { args = "today" },
    -- Each unlock changes the page: it is old after 5 minutes.
    staleAfter = 300,
    cards = cards,
  }
end

-- The average of the counts from the `first`th to the `last`th, rounded; nil for none.
local function averageOf(counts, first, last)
  local s, k = 0, 0
  for i = math.max(1, first), last do s, k = s + counts[i], k + 1 end
  return k > 0 and math.floor(s / k + 0.5) or nil
end
-- That of the 7 whole days before today, and of the 7 before them: today isn't over yet. Each is nil
-- until there is a day of it.
local function weeks(counts)
  local n = #counts
  return averageOf(counts, n - 7, n - 1), averageOf(counts, n - 14, n - 8)
end

-- The days' page: today's count with the last 7 days' average and that of the 7 days before them; how
-- many days were over your limit; and a bar for each of the last 30 days, each named, with their average
-- and the busiest called out, those over your limit in the warning color. With today alone there is
-- nothing to set it against: the count, and no bars. Returns false where no page can open.
local function showDaysPage()
  local counts = countsOf(KEEP)
  local n = #counts
  local over, names = 0, {}
  for i, c in ipairs(counts) do
    if limit and c >= limit then over = over + 1 end
    names[i] = fmt.day(noon(n - i))
  end
  local week, before = weeks(counts)
  local more = {}
  if week then more[1] = { value = tostring(week), label = n > 7 and "7-day average" or "daily average" } end
  if before then more[#more + 1] = { value = tostring(before), label = "the week before" } end
  local cards = {
    { kind = "stat", size = "4x1", value = tostring(count), label = count == 1 and "Unlock today" or "Unlocks today",
      more = #more > 0 and more or nil },
  }
  if n > 1 then
    cards[2] = {
      kind = "chart", size = "4x4", style = "bars", points = counts, min = 0,
      title = "Each day",
      value = tostring(averageOf(counts, 1, n)),
      label = "A day over the last " .. n .. " days",
      labels = names,
      goal = limit and { value = limit, label = "Limit" } or nil,
      zones = limit and { { from = limit, color = "warn" } } or nil,
    }
  end
  -- The days over the limit are in the line under the title: a phone's stat has room for two values.
  local subtitle = "Today"
  if n > 1 then
    subtitle = "The last " .. n .. " days"
    if limit then subtitle = subtitle .. ", " .. (over == 0 and "none" or over) .. " over your limit" end
  end
  return page.show{
    title = "Unlocks",
    subtitle = subtitle,
    views = views("days"),
    refresh = { args = "days" },
    -- Each unlock changes the count: the page is old after 5 minutes.
    staleAfter = 300,
    cards = cards,
  }
end

-- The last 7 days in the log, each with its bar on one scale, and the average of the 7 days before
-- today beside that of the 7 before them, once there is one.
local function logDays()
  local counts, rows = countsOf(DAYS), {}
  for i, c in ipairs(counts) do
    rows[i] = { i == #counts and "Today" or weekday(#counts - i), math.floor(c) }
  end
  local text = fmt.bars(rows)
  local week, before = weeks(countsOf(15))
  if before then text = text .. "\n7-day average " .. week .. ", the week before " .. before end
  log("Unlocks in the last " .. #counts .. (#counts == 1 and " day" or " days"), text)
end

-- A tap on a card, gui unlock-times or the page's views: the page; a run by hand, or where no page
-- opens: the same view in the log. Other runs log nothing.
local asked = started == nil or started == "action" or started == "page"
if asked and word == "days" then
  if not showDaysPage() then logDays() end
  return
end
if asked and word == "today" and showToday() then return end
if started == nil or (asked and word == "today") then
  local lines = {}
  if busiest then lines[#lines + 1] = "Most at " .. hourName(busiest) .. ", " .. hours[busiest] .. " of them" end
  if firsts[day(0)] then
    local line = "First at " .. minutesClock(firsts[day(0)])
    if #points > 1 then line = line .. ", the week's average " .. minutesClock(average) end
    lines[#lines + 1] = line
  end
  if longest then
    lines[#lines + 1] = "Longest without one: " .. duration(longest) .. ", " .. clock(from) .. " to " .. clock(to)
  end
  if start >= noon(DAYS) then lines[#lines + 1] = "Unlock times kept since " .. fmt.day(start) .. " " .. clock(start) end
  if #lines == 0 then lines[1] = "Unlock times are kept from the next unlock on" end
  log(string.format("Unlocks today: %d", count), table.concat(lines, "\n"))
end
