-- screen-time.lua — your screen time today, over a bar for each of the last 7 days, and a page of 30 days. No network.
-- @title Screen time
-- @icon hourglass_bottom
-- @desc Today's screen time, over a bar for each of the last 7 days: a widget. Its page shows today's apps, 30 days and Android's weeks
-- @author Kolahal
-- @version 1.12
-- @widget chart 2x2
-- @page today
-- @uses usage
-- @tags screen time, usage, chart
-- @requires 0.5.38
--
-- Usage:
--   gui screen-time             its page: today's apps and the last 30 days
--   gui screen-time weeks       its page of Android's weeks
--
-- Its widget, once you placed it on the widgets page, shows today's screen time large, over a bar
-- for each day, the oldest first. The days are those Android has usage data for, so on a phone
-- that keeps less than a week there are fewer bars. A tap on it opens its page.
-- With a daily limit for screen time (config set usage.screen-time-limit 180, in minutes), the card
-- is in the warning color from the limit and in the error color from one and a half times it, and
-- its label says the time left ("1h 12m left"), or the time over it ("22m over"). The limit shows
-- as a dashed line across the bars, so the days over it stand above it.
-- On a 2x2 card in the Plain or Tonal look, its last line names the app you used most today
-- ("Maps 48m").
--
-- The page has two views. Today: today's total with the average day and the days over the limit,
-- the apps you used most today (up to 30), each with its icon and a bar on one scale, and a bar for
-- each day Android keeps (up to 30), each named, with the highest called out; the
-- average and the bars start once Android has a day before today. Weeks:
-- a bar for each of Android's weeks (its average day), the five apps used most over them, and a
-- table of the weeks with their totals and unlocks. A drag down at the top shows it again. With its
-- page switched off on its sheet, a tap logs the apps you used most today, as a run by hand (plugin
-- run screen-time) does; plugin run screen-time weeks logs the weeks.
-- It needs usage access for Kolahal (allow usage) and its own "Your app usage" switch. Without
-- them the card says so, and a tap opens the page, which says what to do.

-- What started this run: the widgets page ("widget"), a tap ("action"), a tap on its page ("page"),
-- or you (nil).
local started = event and event.name
local word = (args or {})[1]
-- A run that may open the page: one you started, a tap, or a tap on the page.
local asked = started == nil or started == "action" or started == "page"
local wantsToday = asked and (word == nil or word == "today")
local wantsWeeks = asked and word == "weeks"

-- Minutes in Kolahal's words: "4h 12m", "3h" or "38m".
local function duration(minutes) return fmt.duration(math.floor(minutes or 0) * 60) end

-- A run that may show today's page asks Android once for the page's 30 days and 30 apps; the card
-- and the log take the last 7 days and the first 8 apps of them.
local forPage = wantsToday and not (word == nil and started == nil)
local today = usage.today(forPage and 30 or 8)
local month = usage.days(forPage and 30 or 7)
local days = month
if month and #month > 7 then days = { table.unpack(month, #month - 6) } end

-- Without usage access or the switch: the page says what to do; where no page opens, the log. It
-- is old after a minute, so it looks again once you come back with access on.
local function needsAccess(which)
  local shown = page.show{
    title = "Screen time",
    subtitle = "Needs usage access",
    refresh = { args = which },
    staleAfter = 60,
    cards = { { kind = "text", text = "Run " .. fmt.bold("allow usage") .. ", and turn on \"Your app usage\" on this plugin's sheet",
      caption = "Then pull down here to look again" } },
  }
  if not shown then
    log("Screen time needs usage access", "Run allow usage, and turn on \"Your app usage\" on this plugin's sheet")
  end
end

-- Nil without usage access or the switch: the card says so, and a tap opens the page that says
-- what to do.
if today == nil or days == nil then
  if widget then
    widget.show{ kind = "stat", title = "Screen time", icon = "timer", value = "–", label = "Needs usage access",
      tap = { args = "today", page = "plugin", label = "Show what to do" } }
  end
  if wantsToday or wantsWeeks then needsAccess(wantsWeeks and "weeks" or "today") end
  return
end

-- The day that was `ago` days before today, at noon; its weekday ("Mon"); and a day as "14 Nov".
-- Noon keeps clear of the hour that a clock change adds or removes.
local now = os.date("*t")
local function noon(ago) return os.time({ year = now.year, month = now.month, day = now.day - ago, hour = 12 }) end
local function weekday(ago) return os.date("%a", noon(ago)) end
local function dayMonth(t) return (os.date("%d %b", t):gsub("^0", "")) end

-- The colors of a day against your daily limit, as Kolahal colors today's screen time: the warning
-- color from the limit, the error color from one and a half times it. None without a limit.
local function zones(limit)
  if not limit then return nil end
  return { { from = limit, color = "warn" }, { from = limit * 1.5, color = "bad" } }
end

if widget then
  local said = {}
  for i, m in ipairs(days) do
    said[i] = (i == #days and "Today" or weekday(#days - i)) .. " " .. duration(m)
  end
  -- Against your daily limit: the time left, or the time over it. Without one, what the value is.
  local label, against = "Screen time today", nil
  if today.limit then
    local limit = duration(today.limit)
    local left = math.floor(today.limit) - math.floor(today.total)
    if left > 0 then
      label, against = duration(left) .. " left", duration(left) .. " left of your " .. limit .. " limit"
    elseif left == 0 then
      label, against = "At your limit", "At your " .. limit .. " limit"
    else
      label, against = duration(-left) .. " over", duration(-left) .. " over your " .. limit .. " limit"
    end
  end
  -- A screen reader hears the limit and the top app first, then each day.
  local heard = { against }
  -- The app you used most today, with its time ("Maps 48m"): a large card's last line holds 16
  -- characters, so a long name is cut and the time stays. Nil until an app has a minute.
  local top, note = today.apps[1], nil
  if top then
    local time = duration(top.minutes)
    heard[#heard + 1] = "Most used: " .. top.app .. " " .. time
    local room = 16 - #time - 1
    local name = top.app
    if utf8.len(name) and utf8.len(name) > room then
      name = name:sub(1, utf8.offset(name, room) - 1):gsub("%s+$", "") .. "…"
    end
    note = name .. " " .. time
  end
  heard[#heard + 1] = table.concat(said, ", ")
  widget.show{
    title = "Screen time", icon = "timer",
    value = duration(today.total),
    label = label,
    note = note,
    points = days,
    style = "bars",
    min = 0,
    labels = { #days > 1 and weekday(#days - 1) or "Today", "Today" },
    summary = table.concat(heard, ". "),
    -- Your daily limit as a dashed line, in minutes as the bars are; none without a limit.
    goal = today.limit and { value = today.limit, label = "Limit" } or nil,
    -- "warn" or "bad" against your daily limit, as Kolahal colors today's screen time; nil under it.
    color = today.color,
    -- Usage moves all the time: a new look when the card shows after 15 minutes.
    staleAfter = 15 * 60,
    -- The page opens at once; where no page opens, the tap logs today's apps.
    tap = { args = "today", page = "plugin", label = "Show today's apps" },
  }
end

-- The page's two views, the one that shows marked.
local function views(on)
  return {
    { label = "Today", args = "today", on = on == "today" },
    { label = "Weeks", args = "weeks", on = on == "weeks" },
  }
end

-- Apps as rows: each with its icon, its time at the end, and a bar from zero on one scale.
local function appRows(apps)
  local rows = {}
  for i, a in ipairs(apps or {}) do
    rows[i] = { title = a.app, app = a.pkg, trailing = duration(a.minutes), range = { low = 0, high = math.floor(a.minutes) } }
  end
  return rows
end

-- Today's page: the total with the average day and the days over the limit, the apps used most
-- today, and a bar for each day Android keeps (up to 30), each named. The days are the last ones
-- Android has data for, today the last of them. With today alone, an average and one bar say
-- nothing yet: the stat has today's time, and the bars are left out. The limit is the chart's
-- dashed line. Returns false where no page can open.
local function showToday()
  local limit = today.limit
  local sum, over = 0, 0
  for _, m in ipairs(month) do
    sum = sum + m
    if limit and m >= limit then over = over + 1 end
  end
  local more = nil
  if #month > 1 then
    more = { { value = duration(sum / #month), label = "daily average" } }
    if limit then
      more[2] = { value = over == 1 and "1 day" or over .. " days", label = "over the limit" }
    end
  end
  local rows = appRows(today.apps)
  local names, words = {}, {}
  for i, m in ipairs(month) do
    names[i] = fmt.day(noon(#month - i))
    words[i] = duration(m)
  end
  local cards = {
    { kind = "stat", size = "4x1", value = duration(today.total), label = "So far today", color = today.color, more = more },
    { kind = "list", title = "Most used", badge = #rows > 0 and tostring(#rows) or nil, items = rows,
      empty = "No app used for a minute or more yet" },
  }
  if #month > 1 then
    cards[3] = {
      kind = "chart", size = "4x2", style = "bars", points = month, min = 0,
      label = "The last " .. #month .. " days",
      labels = names, texts = words,
      goal = limit and { value = limit, label = "Limit" } or nil,
      zones = zones(limit),
    }
  end
  return page.show{
    title = "Screen time",
    subtitle = "Today, " .. os.date("%a ", noon(0)) .. dayMonth(noon(0)),
    views = views("today"),
    refresh = { args = "today" },
    -- Usage moves all the time: the page is old after 15 minutes, as the card is.
    staleAfter = 15 * 60,
    cards = cards,
  }
end

-- Android's weeks: a bar for each week's average day, the five apps used most over them, and a
-- table of the weeks, the newest first, with their totals and unlocks a day. One description for
-- the page and, where no page opens, the log.
local function weeksPage(s)
  local limit = today.limit
  local n = #s.rows
  local points, names, words = {}, {}, {}
  local rows = { { "Week", "Total", "A day", "Unlocks a day" } }
  for i, r in ipairs(s.rows) do
    points[i] = r.perDay
    names[i] = r.current and "Now" or dayMonth(r.from)
    words[i] = duration(r.perDay)
    rows[n - i + 2] = {
      dayMonth(r.from) .. " – " .. (r.current and "now" or dayMonth(r.to)),
      duration(r.minutes), duration(r.perDay),
      r.unlocks and tostring(math.floor(r.unlocks)) or "",
    }
  end
  local cards = {
    {
      kind = "chart", size = "4x2", style = "bars", points = points, min = 0,
      -- ≈: Android's own totals, about right, as usage week says.
      value = s.perDay and ("≈" .. duration(s.perDay)) or nil,
      label = "A day over " .. n .. (n == 1 and " week" or " weeks"),
      labels = names, texts = words,
      goal = limit and { value = limit, label = "Limit" } or nil,
      zones = zones(limit),
      empty = n == 0 and "No usage recorded yet" or "The bars start next week",
    },
    { kind = "list", title = "Most used", items = appRows(s.top), empty = "No apps recorded yet" },
  }
  if n > 0 then
    cards[#cards + 1] = { kind = "table", title = "Weeks", rows = rows, header = true, align = "lrrr" }
  end
  return {
    title = "Screen time",
    subtitle = n > 0 and ("By week, " .. dayMonth(s.rows[1].from) .. " – now") or "By week",
    views = views("weeks"),
    refresh = { args = "weeks" },
    -- Android's weeks move slowly: the page is old after an hour.
    staleAfter = 60 * 60,
    cards = cards,
  }
end

-- Today's apps in the log, each with its bar on one scale: where no page opens, and a run by hand.
local function logToday()
  if #today.apps == 0 then
    log("Screen time today: " .. duration(today.total), "No app used for a minute or more yet")
    return
  end
  local rows = {}
  for i = 1, math.min(8, #today.apps) do
    local a = today.apps[i]
    rows[i] = { a.app, a.minutes, duration(a.minutes) }
  end
  log("Screen time today: " .. duration(today.total), fmt.bars(rows))
end

-- A tap on the widget, gui screen-time or the page's views: the page, or today's apps (or the
-- weeks) in the log. A run by hand (plugin run screen-time) writes to the log: it gets no page.
if wantsWeeks then
  local s = usage.summary("week")
  if not s then return needsAccess("weeks") end
  local p = weeksPage(s)
  if not page.show(p) then page.log(p) end
elseif wantsToday then
  if word == nil and started == nil then return logToday() end
  if not showToday() then logToday() end
end
