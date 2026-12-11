-- screen-time.lua — your screen time today, over a bar for each of the last 7 days, and a page of 30 days. No network.
-- @title Screen time
-- @icon hourglass_bottom
-- @desc Today's screen time, over a bar for each of the last 7 days: a widget. Its page shows 30 days, today's apps and Android's weeks
-- @author Kolahal
-- @version 1.8
-- @widget chart 2x2
-- @page today
-- @uses usage
-- @tags screen time, usage, chart
-- @requires 0.5.38
--
-- Usage:
--   gui screen-time             its page: the last 30 days and today's apps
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
-- The page shows today's total with the average day and the days over the limit, a bar for each
-- day Android keeps (up to 30), and the apps you used most today, each with a bar on one scale.
-- Its Weeks button shows Android's weeks instead: a bar for each week's average day, the five apps
-- used most over them, and a row for each week. Pages are in Lab (Plugin pages on Settings' Lab
-- page); without them, a tap logs the apps you used most today, as a run by
-- hand (plugin run screen-time) does.
-- It needs usage access for Kolahal (allow usage) and its own "Your app usage" switch.

-- What started this run: the widgets page ("widget"), a tap ("action"), a page's button ("page"),
-- or you (nil).
local started = event and event.name
local word = (args or {})[1]
-- A run that may open the page: one you started, a tap, or the page's own buttons.
local asked = started == nil or started == "action" or started == "page"
local wantsToday = asked and (word == nil or word == "today")
local wantsWeeks = asked and word == "weeks"

-- Minutes as people say them: "4h 12m", or "38m".
local function duration(minutes)
  minutes = math.floor(minutes or 0)
  if minutes >= 60 then return string.format("%dh %dm", minutes // 60, minutes % 60) end
  return minutes .. "m"
end

-- A run that may show today's page asks Android once for the page's 30 days and 12 apps; the card
-- and the log take the last 7 days and the first 8 apps of them.
local forPage = wantsToday and not (word == nil and started == nil)
local today = usage.today(forPage and 12 or 8)
local month = usage.days(forPage and 30 or 7)
local days = month
if month and #month > 7 then days = { table.unpack(month, #month - 6) } end

-- Nil without usage access or the switch: the card says so, and a tap says what to do.
if today == nil or days == nil then
  if widget then
    widget.show{ kind = "stat", title = "Screen time", icon = "timer", value = "–", label = "Needs usage access",
      tap = { args = "today", page = "log", label = "Show what to do" } }
  end
  if wantsToday or wantsWeeks then
    log("Screen time needs usage access", "Run allow usage, and turn on \"Your app usage\" on this plugin's sheet")
  end
  return
end

-- The weekday of the day that was `ago` days before today ("Mon"), and a day as "14 Nov". Noon
-- keeps clear of the hour that a clock change adds or removes.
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
    -- The page opens at once; without pages, the tap logs today's apps.
    tap = { args = "today", page = "plugin", label = "Show today's apps" },
  }
end

-- Today's page: the total with the average day and the days over the limit, a bar for each day
-- Android keeps (up to 30), and the apps used most today, each with a bar on one scale. Returns
-- false where no page can open.
local function showToday()
  local limit = today.limit
  local sum, over = 0, 0
  for _, m in ipairs(month) do
    sum = sum + m
    if limit and m >= limit then over = over + 1 end
  end
  local more = {
    { value = duration(#month > 0 and sum / #month or 0), label = "A day over " .. #month .. (#month == 1 and " day" or " days") },
  }
  if limit then
    more[#more + 1] = { value = duration(limit), label = "Limit" }
    more[#more + 1] = { value = tostring(over), label = over == 1 and "Day over it" or "Days over it" }
  end
  local rows = {}
  for i, a in ipairs(today.apps) do
    rows[i] = { title = a.app, trailing = duration(a.minutes), range = { low = 0, high = math.floor(a.minutes) } }
  end
  local said = {}
  for i, m in ipairs(month) do said[i] = duration(m) end
  return page.show{
    title = "Screen time",
    subtitle = "Today, " .. os.date("%a ", noon(0)) .. dayMonth(noon(0)),
    cards = {
      { kind = "stat", size = "4x1", value = duration(today.total), label = "Today", color = today.color, more = more },
      {
        kind = "chart", size = "4x2", style = "bars", points = month, min = 0,
        label = "The last " .. #month .. (#month == 1 and " day" or " days"),
        labels = { #month > 1 and dayMonth(noon(#month - 1)) or "Today", "Today" },
        goal = limit and { value = limit, label = "Limit" } or nil,
        zones = zones(limit),
        summary = "Screen time on the last " .. #month .. " days: " .. table.concat(said, ", "),
      },
      { kind = "list", size = "4x4", items = rows, empty = "No app used for a minute or more yet" },
    },
    buttons = { { label = "Weeks", icon = "calendar_view_week", args = "weeks" } },
  }
end

-- Android's weeks: a bar for each week's average day, the five apps used most over them, and a row
-- for each week, the newest first. Returns false where no page can open.
local function showWeeks(s)
  local limit = today.limit
  local points, weeks = {}, {}
  for i, r in ipairs(s.rows) do
    points[i] = r.perDay
    weeks[#s.rows - i + 1] = {
      title = dayMonth(r.from) .. " – " .. (r.current and "now" or dayMonth(r.to)),
      detail = r.unlocks and (math.floor(r.unlocks) .. " unlocks a day") or nil,
      trailing = duration(r.perDay) .. " a day",
      color = r.current and "accent" or nil,
    }
  end
  local top = {}
  for i, a in ipairs(s.top or {}) do
    top[i] = { title = a.app, trailing = duration(a.minutes), range = { low = 0, high = math.floor(a.minutes) } }
  end
  return page.show{
    title = "Screen time",
    subtitle = "Android's weeks",
    cards = {
      {
        kind = "chart", size = "4x2", style = "bars", points = points, min = 0,
        value = "≈" .. duration(s.perDay), label = "A day over " .. #s.rows .. (#s.rows == 1 and " week" or " weeks"),
        labels = #s.rows > 1 and { dayMonth(s.rows[1].from), s.rows[#s.rows].current and "Now" or dayMonth(s.rows[#s.rows].from) } or nil,
        goal = limit and { value = limit, label = "Limit" } or nil,
        zones = zones(limit),
      },
      { kind = "list", size = "4x2", items = top, empty = "No apps recorded yet" },
      { kind = "list", size = "4x4", items = weeks, empty = "No weeks recorded yet" },
    },
    buttons = { { label = "Today", icon = "today", args = "today" } },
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

-- Android's weeks in the log, where no page opens.
local function logWeeks(s)
  if #s.rows == 0 then return log("Screen time by week", "No usage recorded yet") end
  local t = { { "Week", "Total", "A day" } }
  for _, r in ipairs(s.rows) do
    t[#t + 1] = { dayMonth(r.from) .. " – " .. (r.current and "now" or dayMonth(r.to)), duration(r.minutes), duration(r.perDay) }
  end
  log("Screen time by week", fmt.table(t, { header = true, align = "lrr" }))
end

-- A tap on the widget, gui screen-time or the page's buttons: the page, or today's apps (or the
-- weeks) in the log. A run by hand (plugin run screen-time) writes to the log: it gets no page.
if wantsWeeks then
  local s = usage.summary("week")
  if not s then
    return log("Screen time needs usage access", "Run allow usage, and turn on \"Your app usage\" on this plugin's sheet")
  end
  if not showWeeks(s) then logWeeks(s) end
elseif wantsToday then
  if word == nil and started == nil then return logToday() end
  if not showToday() then logToday() end
end
