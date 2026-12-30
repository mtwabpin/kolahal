-- notifiers.lua — the apps that sent the most notifications today, with at least how many, and a page of every app and 30 days. No network.
-- @title Busiest notifiers
-- @icon notifications_active
-- @desc The apps that sent the most notifications today, as rings with at least how many: a widget. Its page lists every app today and the totals of 30 days
-- @author Kolahal
-- @version 1.10
-- @widget progress 4x2
-- @page today
-- @every 30m
-- @uses notifications
-- @tags notifications, apps, rings
-- @requires 1.25.0
--
-- Usage:
--   plugin run notifiers     today's count, at least, for each app that sent notifications
--   gui notifiers            its page: every app today, and each day's total
--
-- Its widget, once you placed it on the widgets page, shows the four apps that sent the most
-- notifications today as rings, each with its count, and the day's total under them. The counts
-- are lower bounds (see below), so the card says "12+" and "At least 84 notifications today". A
-- tap on it opens its page: every app's count, each app with its icon and a bar on one scale, under
-- the day's total, and a bar for each of the last 30 days' total, each day named. A drag down at
-- the top counts again. With its page switched off on its sheet, a tap logs every app's count and
-- turns home to the log, as a run by hand does.
--
-- Every 30 minutes, and each time the card runs, it reads the 50 newest notifications Kolahal
-- keeps and counts those newer than the last it counted, by app, for today. So a burst of more
-- than 50 between two runs is counted short, and so are a chat's messages that replace one
-- notification still showing: those count once a run. Notifications that Kolahal keeps from
-- plugins (silent ones, ongoing ones such as music, those an app marks secret) aren't counted.
-- Counting begins at the first run that reads a notification, with today's among the 50: on
-- that day the card says since when it counts. Today's counts by app are kept, and each day's
-- total for 30 days, from the first day of 1.3 on.
-- It needs notification access for Kolahal (allow read-notifications) and its own "Your
-- notifications" switch. Without them the card says so, and a tap opens the page, which says
-- what to do.

-- What started this run: its timer ("every"), the widgets page ("widget"), a tap ("action"), a tap
-- on its page ("page"), or you (nil).
local started = event and event.name
local word = (args or {})[1]

local nowSeconds = os.time()
local now = os.date("*t", nowSeconds)
local today = os.date("%Y-%m-%d", nowSeconds)
local midnight = os.time({ year = now.year, month = now.month, day = now.day, hour = 0 })

-- The newest notifications: empty without notification access or the switch.
local recent = notifications.recent(50) or {}
local access = allowed("notifications")

-- When counting began, in seconds: set by the first run that reads any notification. That run
-- counts today's among them, so it began at the oldest of them, or at midnight when the list
-- reaches back into yesterday. Nil until then.
local start = tonumber(store.get("start"))
if not start and #recent > 0 then
  start = nowSeconds
  for _, n in ipairs(recent) do
    local time = tonumber(n.time) or 0
    if time > 0 and time < start then start = time end
  end
  start = math.max(start, midnight)
  store.set("start", string.format("%d", start))
end
-- On the day counting began, the card says since when it counts.
local startedToday = start ~= nil and start > midnight

-- Today's counts, one app a line: "31<tab>com.google.android.apps.messaging<tab>Messages". Counts
-- kept for another day are that day's, and start again.
local counts, names = {}, {}
if store.get("day") == today then
  for n, pkg, app in (store.get("counts") or ""):gmatch("(%d+)\t([^\t\n]+)\t([^\n]*)") do
    counts[pkg], names[pkg] = tonumber(n), app
  end
end
-- The time of the newest notification counted, in seconds. Up to 1.9 it was kept in milliseconds: a
-- number that large is one of those, and is made seconds once.
local last = tonumber(store.get("last")) or 0
if last > 100000000000 then
  last = last // 1000
  store.set("last", string.format("%d", last))
end

local changed, newest = false, last
for _, n in ipairs(recent) do
  local time = tonumber(n.time) or 0
  if time > last and time >= midnight and n.pkg then
    counts[n.pkg] = (counts[n.pkg] or 0) + 1
    -- The app's name as the phone shows it; tabs and line breaks would break the stored lines.
    names[n.pkg] = ((n.app and n.app ~= "") and n.app or n.pkg):gsub("[\t\n]", " ")
    changed = true
  end
  if time > newest then newest = time end
end
if newest ~= last or store.get("day") ~= today then
  local lines = {}
  for pkg, n in pairs(counts) do lines[#lines + 1] = n .. "\t" .. pkg .. "\t" .. names[pkg] end
  table.sort(lines)
  store.set("day", today)
  store.set("counts", table.concat(lines, "\n"))
  store.set("last", string.format("%d", newest))
end

-- Each day's total, kept for 30 days from the first day of 1.3 on: "2026-12-10=84 2026-12-11=12".
local KEEP = 30
local function dayAgo(back) return os.date("%Y-%m-%d", os.time({ year = now.year, month = now.month, day = now.day - back, hour = 12 })) end
local totals = {}
for d, n in (store.get("totals") or ""):gmatch("(%d+%-%d+%-%d+)=(%d+)") do
  if d >= dayAgo(KEEP - 1) and d <= today then totals[d] = tonumber(n) end
end
local dayTotal = 0
for _, n in pairs(counts) do dayTotal = dayTotal + n end
if totals[today] ~= dayTotal then
  totals[today] = dayTotal
  local kept = {}
  for back = KEEP - 1, 0, -1 do
    if totals[dayAgo(back)] then kept[#kept + 1] = dayAgo(back) .. "=" .. totals[dayAgo(back)] end
  end
  store.set("totals", table.concat(kept, " "))
end

-- Its timer: with nothing counted, or no widget placed, there is nothing more to do.
if started == "every" and not (changed and widget and allowed("widget")) then return end

-- The apps, the most first, and the day's total.
local apps, total = {}, 0
for pkg, n in pairs(counts) do
  apps[#apps + 1] = { pkg = pkg, app = names[pkg], n = n }
  total = total + n
end
table.sort(apps, function(a, b)
  if a.n ~= b.n then return a.n > b.n end
  return a.app:lower() < b.app:lower()
end)

-- "At least 84 notifications today", or "since 09:12" on the day counting began: the counts are
-- lower bounds (see the top).
local when = startedToday and (" since " .. fmt.clock(start)) or " today"
local headline = "At least " .. total .. (total == 1 and " notification" or " notifications") .. when

-- A tap on the card runs this plugin with "today" and opens the page.
local tap = { args = "today", page = "plugin", label = "Show today's counts" }
local asked = started == nil or started == "action" or started == "page"
local logging = started == nil or (asked and word == "today")

-- The plugin's "Your notifications" switch is off: the card says so, and a tap opens the page,
-- which says what to do; where no page opens, the log does. The page is old after a minute, so it
-- looks again once you come back with access on.
if not access then
  if widget then
    widget.show{ kind = "stat", title = "Notifications today", icon = "bell", value = "–",
      label = "Needs notification access", tap = { args = "today", page = "plugin", label = "Show what to do" } }
  end
  local shown = asked and word == "today" and page.show{
    title = "Notifications",
    subtitle = "Needs notification access",
    refresh = { args = "today" },
    staleAfter = 60,
    cards = { { kind = "text",
      text = "Run " .. fmt.bold("allow read-notifications") .. ", and turn on \"Your notifications\" on this plugin's sheet",
      caption = "Then pull down here to look again" } },
  }
  if not shown and logging then
    log("Busiest notifiers needs notification access",
      "Run allow read-notifications, and turn on \"Your notifications\" on this plugin's sheet")
  end
  return
end

if widget then
  if total == 0 then
    -- Nothing to draw as rings. With no notification at all to read, Kolahal most likely has no
    -- notification access.
    widget.show{
      kind = "stat", title = "Notifications today", icon = "bell", color = "accent",
      value = #recent == 0 and "–" or "0",
      label = #recent == 0 and "None yet, or no notification access" or ("No notifications counted" .. when),
      tap = tap,
      staleAfter = 15 * 60,
    }
  else
    -- The four busiest apps as rings, each out of the day's total, its count with a "+": at least.
    local colors = { "accent", "info", "warn", "muted" }
    local items = {}
    for i = 1, math.min(4, #apps) do
      local a = apps[i]
      items[i] = { label = a.app, value = a.n, max = total, text = a.n .. "+", color = colors[i] }
    end
    widget.show{
      kind = "progress", title = "Notifications today", icon = "bell", color = "accent",
      style = "rings", items = items,
      label = headline,
      tap = tap,
      -- A card counts again when it shows after 15 minutes.
      staleAfter = 15 * 60,
    }
  end
end

-- The page: every app's count, the most first, each with its icon and a bar on one scale, and a bar
-- for each day's total over the last 30 days kept, each day named. Returns false where no page can
-- open.
local function showPage()
  local rows = {}
  for i, a in ipairs(apps) do
    rows[i] = { title = a.app, app = a.pkg, trailing = a.n .. "+", range = { low = 0, high = a.n } }
  end
  local function noon(back) return os.time({ year = now.year, month = now.month, day = now.day - back, hour = 12 }) end
  local points, names, first = {}, {}, nil
  for back = KEEP - 1, 0, -1 do
    local n = totals[dayAgo(back)]
    if n or first then
      first = first or back
      points[#points + 1] = n or 0
      names[#names + 1] = fmt.day(noon(back))
    end
  end
  local cards = {
    { kind = "list", title = "By app", badge = #rows > 0 and tostring(#rows) or nil, items = rows,
      empty = #recent == 0 and "None yet, or no notification access" or ("No notifications counted" .. when) },
  }
  -- The bars start with a second day counted. Until a month is counted, the label says since when.
  if #points > 1 then
    local since = nil
    if first < KEEP - 1 then
      since = first == 1 and "Since yesterday" or ("Since " .. fmt.day(noon(first)))
    end
    cards[2] = {
      kind = "chart", size = "4x2", style = "bars", color = "accent", points = points, min = 0,
      title = "Each day", label = since, labels = names,
    }
  end
  return page.show{
    title = "Notifications",
    subtitle = total > 0 and ("At least " .. total .. when) or ("None counted" .. when),
    refresh = { args = "today" },
    -- A page counts again when it shows after 15 minutes, as the card does.
    staleAfter = 15 * 60,
    cards = cards,
  }
end

-- A tap on the card or gui notifiers: the page, or every app's count in the log, each with its bar.
-- A run by hand writes to the log: it gets no page.
if asked and word == "today" and showPage() then return end
if logging then
  if total == 0 then
    if #recent == 0 then
      log("No notifications counted" .. when, "Without notification access, run allow read-notifications",
        { copy = "allow read-notifications" })
    else
      log("No notifications counted" .. when)
    end
    return
  end
  local rows = {}
  for i, a in ipairs(apps) do rows[i] = { a.app, a.n } end
  log(headline, fmt.bars(rows))
end
