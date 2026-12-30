-- screen-time.lua — your screen time today over the last 7 days, or a day over Android's months, and a page of days, weeks, months and years. No network.
-- @title Screen time
-- @icon hourglass_bottom
-- @desc Today's screen time over a bar for each of the last 7 days, or your screen time a day over a bar for each month: a widget. Its page shows today's apps, 30 days, and Android's weeks, months and years
-- @author Kolahal
-- @version 2.1
-- @widget chart 2x2
-- @page today
-- @uses usage
-- @option view days|months What a card shows: today over the last 7 days, or your screen time a day over each month Android keeps
-- @tags screen time, usage, chart
-- @requires 1.25.0
--
-- Usage:
--   gui screen-time                its page: today's apps and the last 30 days
--   gui screen-time weeks          its page of Android's weeks; months and years open those
--   plugin run screen-time         the apps you used most today, in the log
--   plugin run screen-time months  Android's months in the log; also weeks and years
--
-- Its widget, once you placed it on the widgets page, shows one of two views, picked with the view
-- option:
--   days    today's screen time large, over a bar for each of the last 7 days, the oldest first.
--           The days are those Android has usage data for, so on a phone that keeps less than a
--           week there are fewer bars
--   months  your screen time a day over the months Android keeps (about 6), large, over a bar for
--           each month: the same numbers as the usage month command. Android starts each month
--           where the one before ended, not on the 1st, so the dates are its own
-- To see both, place the widget again and set the further card's view on its settings page, under
-- This card. A tap on a card opens the page at the matching view: Today or Months.
-- With a daily limit for screen time (config set usage.screen-time-limit 180, in minutes), the limit
-- shows as a dashed line across the bars, so the days or months over it stand above it. The days
-- card is then in the warning color from the limit and in the error color from one and a half times
-- it, and its label says the time left ("1h 12m left"), or the time over it ("22m over").
-- On a 2x2 days card in the Plain or Tonal look, its last line names the app you used most today
-- ("Maps 48m").
--
-- The page has four views. Today: today's total with the average day and the days over the limit,
-- the apps you used most today (up to 30), each with its icon and a bar on one scale, and a bar for
-- each day Android keeps (up to 30), each named, with the highest called out; the
-- average and the bars start once Android has a day before today. Weeks, Months and Years: the
-- average day with the current week's (month's, year's), a bar for each, named, in the warning
-- color over the limit, the five apps used most over them, and a table of them with their dates,
-- totals and unlocks a day. A drag down at the top shows it again. With its page switched off on its
-- sheet, a tap logs the same, as a run by hand does.
-- It needs usage access for Kolahal (allow usage) and its own "Your app usage" switch. Without
-- them the card says so, and a tap opens the page, which says what to do.

-- What started this run: the widgets page ("widget"), a tap ("action"), a tap on its page ("page"),
-- or you (nil).
local started = event and event.name
local word = (args or {})[1]
-- A run that may open the page: one you started, a tap, or a tap on the page.
local asked = started == nil or started == "action" or started == "page"
local wantsToday = asked and (word == nil or word == "today")

-- The page's views of Android's own periods: the period's name for usage.summary, the words for the
-- current one, and the table's title and first column.
local PERIODS = {
  weeks = { period = "week", this = "this week", table = "Weeks", column = "Week" },
  months = { period = "month", this = "this month", table = "Months", column = "Month" },
  years = { period = "year", this = "this year", table = "Years", column = "Year", year = true },
}
-- The period this run shows, "weeks", "months" or "years"; nil for none.
local which = asked and PERIODS[word] and word or nil

-- What the card shows: its own option on a further card, the plugin's on the first one.
local byMonth = options.view == "months"
local tap = {
  args = byMonth and "months" or "today", page = "plugin",
  label = byMonth and "Show the months" or "Show today's apps",
}

-- A total in Kolahal's words, in whole hours from 100 hours: "438h", "54h 12m".
local function total(seconds)
  if seconds >= 100 * 3600 then return math.floor(seconds / 3600 + 0.5) .. "h" end
  return fmt.duration(seconds)
end
-- The whole minutes of a time, for the charts: a screen reader says the limit's number.
local function minutes(seconds) return math.floor(seconds / 60) end
local function allMinutes(list)
  local out = {}
  for i, s in ipairs(list) do out[i] = minutes(s) end
  return out
end

-- A run that may show today's page asks Android once for the page's 30 days and 30 apps; the days
-- card and the log take the last 7 days and the first 8 apps of them. The rest needs only the
-- daily limit.
local forPage = wantsToday and not (word == nil and started == nil)
local needsDays = wantsToday or (widget and not byMonth)
local today = usage.today(forPage and 30 or needsDays and 8 or 1)
local month = needsDays and usage.days(forPage and 30 or 7) or nil
local days = month
if month and #month > 7 then days = { table.unpack(month, #month - 6) } end

-- A period's summary, asked for once in a run: the months card and the page can need the same one.
local summaries = {}
local function summaryOf(name)
  if not summaries[name] then summaries[name] = usage.summary(PERIODS[name].period) end
  return summaries[name]
end

-- Without usage access or the switch: the page says what to do; where no page opens, the log. It
-- is old after a minute, so it looks again once you come back with access on.
local function needsAccess(view)
  local shown = page.show{
    title = "Screen time",
    subtitle = "Needs usage access",
    refresh = { args = view },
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
if today == nil or (needsDays and days == nil) then
  if widget then
    widget.show{ kind = "stat", title = "Screen time", icon = "timer", value = "–", label = "Needs usage access",
      tap = { args = tap.args, page = "plugin", label = "Show what to do" } }
  end
  if wantsToday or which then needsAccess(which or "today") end
  return
end

-- The day that was `ago` days before today, at noon; its weekday ("Mon"); and a day as "14 Nov".
-- Noon keeps clear of the hour that a clock change adds or removes.
local now = os.date("*t")
local function noon(ago) return os.time({ year = now.year, month = now.month, day = now.day - ago, hour = 12 }) end
local function weekday(ago) return os.date("%a", noon(ago)) end
local function dayMonth(t) return (os.date("%d %b", t):gsub("^0", "")) end
-- The same, with the year when it isn't this year ("14 Nov 2025"): Android keeps more than 12
-- months, so two of its months can start on the same day of the same month.
local function dayOf(t)
  local year = os.date("%Y", t)
  return dayMonth(t) .. (year ~= os.date("%Y") and " " .. year or "")
end

-- The colors of a day against your daily limit, as Kolahal colors today's screen time: the warning
-- color from the limit, the error color from one and a half times it, in minutes as the bars are.
-- None without a limit.
local function zones(limit)
  if not limit then return nil end
  return { { from = minutes(limit), color = "warn" }, { from = minutes(limit) * 1.5, color = "bad" } }
end

-- The days card: today's screen time over a bar for each of the last 7 days.
if widget and not byMonth then
  local said = {}
  for i, s in ipairs(days) do
    said[i] = (i == #days and "Today" or weekday(#days - i)) .. " " .. fmt.duration(s)
  end
  -- Against your daily limit: the time left, or the time over it. Without one, what the value is.
  local label, against = "Screen time today", nil
  if today.limit then
    local limit = fmt.duration(today.limit)
    -- By whole minutes, as the total is shown, so that the two add up to the limit.
    local left = (minutes(today.limit) - minutes(today.total)) * 60
    if left > 0 then
      label, against = fmt.duration(left) .. " left", fmt.duration(left) .. " left of your " .. limit .. " limit"
    elseif left == 0 then
      label, against = "At your limit", "At your " .. limit .. " limit"
    else
      label, against = fmt.duration(-left) .. " over", fmt.duration(-left) .. " over your " .. limit .. " limit"
    end
  end
  -- A screen reader hears the limit and the top app first, then each day.
  local heard = { against }
  -- The app you used most today, with its time ("Maps 48m"): a large card's last line holds 16
  -- characters, so a long name is cut and the time stays. Nil until an app has a minute.
  local top, note = today.apps[1], nil
  if top then
    local time = fmt.duration(top.seconds)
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
    value = fmt.duration(today.total),
    label = label,
    note = note,
    points = allMinutes(days),
    style = "bars",
    min = 0,
    labels = { #days > 1 and weekday(#days - 1) or "Today", "Today" },
    summary = table.concat(heard, ". "),
    -- Your daily limit as a dashed line, in minutes as the bars are; none without a limit.
    goal = today.limit and { value = minutes(today.limit), label = "Limit" } or nil,
    -- "warn" or "bad" against your daily limit, as Kolahal colors today's screen time; nil under it.
    color = today.color,
    -- Usage moves all the time: a new look when the card shows after 15 minutes.
    staleAfter = 15 * 60,
    -- The page opens at once; where no page opens, the tap logs today's apps.
    tap = tap,
  }
end

-- The months card: your screen time a day over them, over a bar for each month, the oldest first.
if widget and byMonth then
  local s = summaryOf("months")
  local rows = s and s.rows or {}
  if #rows == 0 then
    widget.show{ kind = "stat", title = "Screen time by month", icon = "timer", value = "–", label = "No usage recorded yet", tap = tap }
  else
    local limit = today.limit
    -- A bar's name on the card: with the year only where a year of months leaves two of one name.
    local name = #rows > 12 and dayOf or dayMonth
    local points, said = {}, {}
    for i, r in ipairs(rows) do
      points[i] = minutes(r.perDay)
      -- Kolahal keeps 200 characters of the summary: the last 8 months fit, the newest with them.
      if i > #rows - 8 then said[#said + 1] = name(r.from) .. " " .. fmt.duration(r.perDay) end
    end
    local last = rows[#rows]
    widget.show{
      title = "Screen time by month", icon = "timer",
      -- ≈: Android's own totals, about right, as usage month says. A first month counts in the
      -- average once it has run a week: until then, its own days.
      value = "≈" .. fmt.duration(s.perDay or last.perDay),
      label = "A day · " .. #rows .. (#rows == 1 and " month" or " months"),
      points = points,
      style = "bars",
      min = 0,
      labels = #rows > 1 and { name(rows[1].from), last.current and "Now" or name(last.from) } or nil,
      -- A screen reader hears the limit first, then each month.
      summary = (limit and "Limit " .. fmt.duration(limit) .. " a day. " or "") .. table.concat(said, ", "),
      -- Your daily limit as a dashed line, in minutes a day as the bars are; none without a limit.
      goal = limit and { value = minutes(limit), label = "Limit" } or nil,
      -- Months move slowly: a new look when the card shows after an hour.
      staleAfter = 60 * 60,
      -- The page opens at once; where no page opens, the tap logs the months.
      tap = tap,
    }
  end
end

-- The page's four views, the one that shows marked.
local function views(on)
  return {
    { label = "Today", args = "today", on = on == "today" },
    { label = "Weeks", args = "weeks", on = on == "weeks" },
    { label = "Months", args = "months", on = on == "months" },
    { label = "Years", args = "years", on = on == "years" },
  }
end

-- Apps as rows: each with its icon, its time at the end (as `words` writes it), and a bar from zero
-- on one scale.
local function appRows(apps, words)
  local rows = {}
  for i, a in ipairs(apps or {}) do
    rows[i] = { title = a.app, app = a.pkg, trailing = words(a.seconds), range = { low = 0, high = a.seconds } }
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
  for _, s in ipairs(month) do
    sum = sum + s
    if limit and s >= limit then over = over + 1 end
  end
  local more = nil
  if #month > 1 then
    more = { { value = fmt.duration(sum / #month), label = "daily average" } }
    if limit then
      more[2] = { value = over == 1 and "1 day" or over .. " days", label = "over the limit" }
    end
  end
  local rows = appRows(today.apps, fmt.duration)
  local names, words = {}, {}
  for i, s in ipairs(month) do
    names[i] = fmt.day(noon(#month - i))
    words[i] = fmt.duration(s)
  end
  local cards = {
    { kind = "stat", size = "4x1", value = fmt.duration(today.total), label = "So far today", color = today.color, more = more },
    { kind = "list", title = "Most used", badge = #rows > 0 and tostring(#rows) or nil, items = rows,
      empty = "No app used for a minute or more yet" },
  }
  if #month > 1 then
    cards[3] = {
      kind = "chart", size = "4x2", style = "bars", points = allMinutes(month), min = 0,
      label = "The last " .. #month .. " days",
      labels = names, texts = words,
      goal = limit and { value = minutes(limit), label = "Limit" } or nil,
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

-- The page of Android's weeks, months or years: the average day with the current one's; a bar for
-- each, named, in the warning color over the limit and the error color from one and a half times
-- it; the five apps used most over them; and a table of them, the newest first. The subtitle has
-- the dates they cover. A week or a month is named by the day it starts, and a year by its year
-- alone. The bars start with a second one. One description for the page and, where no page opens,
-- the log.
local function periodPage(s)
  local w, limit = PERIODS[which], today.limit
  local n = #s.rows
  local points, names, words, current = {}, {}, {}, nil
  local grid = { { w.column, "Total", "A day", "Unlocks a day" } }
  for i, r in ipairs(s.rows) do
    points[i] = minutes(r.perDay)
    names[i] = r.current and "Now" or (w.year and os.date("%Y", r.from) or dayOf(r.from))
    words[i] = fmt.duration(r.perDay)
    if r.current then current = r end
    grid[n - i + 2] = {
      w.year and os.date("%Y", r.from) or (dayOf(r.from) .. " – " .. (r.current and "now" or dayOf(r.to))),
      total(r.seconds), fmt.duration(r.perDay),
      r.unlocks and tostring(math.floor(r.unlocks)) or "",
    }
  end
  local cards
  if n == 0 then
    cards = { { kind = "list", items = {}, empty = "No usage recorded yet" } }
  else
    -- ≈: Android's own totals, about right, as usage month says. A first week, month or year counts
    -- in the average once it has run a week: until then, its own days.
    cards = {
      {
        kind = "stat", size = "4x1",
        value = "≈" .. fmt.duration(s.perDay or s.rows[n].perDay),
        label = s.perDay and "Daily average" or "Daily average so far",
        more = n > 1 and current and { { value = fmt.duration(current.perDay), label = w.this } } or nil,
      },
    }
    if n > 1 then
      cards[#cards + 1] = {
        kind = "chart", size = "4x2", style = "bars", points = points, min = 0,
        label = "The last " .. n .. " " .. which,
        labels = names, texts = words,
        goal = limit and { value = minutes(limit), label = "Limit" } or nil,
        zones = zones(limit),
      }
    end
    cards[#cards + 1] = { kind = "list", title = "Most used", items = appRows(s.top, total), empty = "No apps recorded yet" }
    cards[#cards + 1] = { kind = "table", title = w.table, rows = grid, header = true, align = "lrrr" }
  end
  return {
    title = "Screen time",
    subtitle = n > 0 and ((w.year and dayMonth(s.rows[1].from) .. os.date(" %Y", s.rows[1].from) or dayOf(s.rows[1].from)) .. " – now") or nil,
    views = views(which),
    refresh = { args = which },
    -- Android's own periods move slowly: the page is old after an hour.
    staleAfter = 60 * 60,
    cards = cards,
  }
end

-- Today's apps in the log, each with its bar on one scale: where no page opens, and a run by hand.
local function logToday()
  if #today.apps == 0 then
    log("Screen time today: " .. fmt.duration(today.total), "No app used for a minute or more yet")
    return
  end
  local rows = {}
  for i = 1, math.min(8, #today.apps) do
    local a = today.apps[i]
    rows[i] = { a.app, a.seconds, fmt.duration(a.seconds) }
  end
  log("Screen time today: " .. fmt.duration(today.total), fmt.bars(rows))
end

-- A tap on the widget, gui screen-time or the page's views: the page, or the same in the log. A run
-- by hand (plugin run screen-time) writes to the log: it gets no page.
if which then
  local s = summaryOf(which)
  if not s then return needsAccess(which) end
  local p = periodPage(s)
  if not page.show(p) then page.log(p) end
elseif wantsToday then
  if word == nil and started == nil then return logToday() end
  if not showToday() then logToday() end
end
