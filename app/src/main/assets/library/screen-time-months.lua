-- screen-time-months.lua — your screen time a day, a bar for each of Android's months, and a page of them. No network.
-- @title Screen time by month
-- @icon hourglass_bottom
-- @desc Your screen time a day, a bar for each month Android keeps: a widget. Its page shows each month's dates, unlocks and top apps, and Android's years
-- @author Kolahal
-- @version 1.4
-- @widget chart 2x2
-- @page months
-- @uses usage
-- @tags screen time, usage, chart
-- @requires 0.5.38
--
-- Usage:
--   gui screen-time-months          its page of Android's months
--   gui screen-time-months years    its page of Android's years
--
-- Its widget, once you placed it on the widgets page, shows your screen time a day over the months
-- Android keeps (about 6), large, over a bar for each month, the oldest first: the same numbers as
-- the usage month command. Android starts each month where the one before ended, not on
-- the 1st, so the dates are its own. With a daily limit for screen time (config set
-- usage.screen-time-limit 180, in minutes), the limit shows as a dashed line across the bars, so
-- the months whose average day went over it stand above it. A tap on it opens its page.
--
-- The page shows the average day over the months with this month's, the lowest and the highest, a
-- bar for each month in the warning color over the limit (the error color from one and a half
-- times it), a row for each month with its dates and unlocks a day, and the five apps used most
-- over them. Its Years button shows Android's years the same way. Pages are in Lab (Plugin pages on
-- Settings' Lab page); without them, and in the TTY style, a tap logs a row for each month, as a
-- run by hand (script run screen-time-months) does.
-- It needs usage access for Kolahal (allow usage) and its own "Your app usage" switch.

-- What started this run: the widgets page ("widget"), a tap ("action"), a page's button ("page"),
-- or you (nil).
local started = event and event.name
local word = (args or {})[1]
-- A run that may open the page or log: one you started, a tap, or the page's own buttons.
local asked = (started == nil or started == "action" or started == "page") and (word == nil or word == "months" or word == "years")

-- Minutes as people say them: "4h 12m", or "38m".
local function duration(minutes)
  minutes = math.floor(minutes or 0)
  if minutes >= 60 then return string.format("%dh %dm", minutes // 60, minutes % 60) end
  return minutes .. "m"
end

-- A day of a month's start, from seconds since 1970: "13 Jun"; with the year for a year: "13 Jun 2025".
local function day(seconds, year) return (os.date(year and "%d %b %Y" or "%d %b", seconds):gsub("^0", "")) end

local tap = { args = "months", page = "plugin", label = "Show the months" }
local s = usage.summary("month")

-- Nil without usage access or the switch: the card says so, and a tap says what to do.
if s == nil then
  if widget then
    widget.show{ kind = "stat", title = "Screen time by month", icon = "timer", value = "–", label = "Needs usage access",
      tap = { args = "months", page = "log", label = "Show what to do" } }
  end
  if asked then
    log("Screen time by month needs usage access", "Run allow usage, and turn on \"Your app usage\" on this plugin's sheet")
  end
  return
end

local rows = s.rows
-- Your daily limit for screen time in minutes, nil without one: a line on the card.
local today = usage.today(1)
local limit = today and today.limit

if widget then
  if #rows == 0 then
    widget.show{ kind = "stat", title = "Screen time by month", icon = "timer", value = "–", label = "No usage recorded yet", tap = tap }
  else
    local points, said = {}, {}
    for i, r in ipairs(rows) do
      points[i] = r.perDay
      said[i] = day(r.from) .. " " .. duration(r.perDay)
    end
    local last = rows[#rows]
    widget.show{
      title = "Screen time by month", icon = "timer",
      -- ≈: Android's own totals, about right, as usage month says.
      value = "≈" .. duration(s.perDay),
      label = "A day · " .. #rows .. (#rows == 1 and " month" or " months"),
      points = points,
      style = "bars",
      min = 0,
      labels = { day(rows[1].from), last.current and "Now" or day(last.from) },
      -- A screen reader hears the limit first, then each month.
      summary = (limit and "Limit " .. duration(limit) .. " a day. " or "") .. table.concat(said, ", "),
      -- Your daily limit as a dashed line, in minutes a day as the bars are; none without a limit.
      goal = limit and { value = limit, label = "Limit" } or nil,
      -- Months move slowly: a new look when the card shows after an hour.
      staleAfter = 60 * 60,
      -- The page opens at once; without pages, the tap logs the months.
      tap = tap,
    }
  end
end

-- The words for a period: "month" or "year", and how a row is named in its stat ("Jun", "2026").
local WORDS = {
  months = { one = "month", many = "months", this = "This month", name = "%b", title = "Month", other = "years", button = "Years", icon = "calendar_month" },
  years = { one = "year", many = "years", this = "This year", name = "%Y", title = "Year", other = "months", button = "Months", icon = "calendar_month", year = true },
}

-- The page of a period's summary: the average day with the current, the lowest and the highest; a
-- bar for each, in the warning color over the limit and the error color from one and a half times
-- it; a row for each, the newest first; and the five apps used most over them. Returns false where
-- no page can open.
local function showPage(sum, which)
  local w = WORDS[which]
  local points, list, low, high, current = {}, {}, nil, nil, nil
  for i, r in ipairs(sum.rows) do
    points[i] = r.perDay
    if not low or r.perDay < low.perDay then low = r end
    if not high or r.perDay > high.perDay then high = r end
    if r.current then current = r end
    list[#sum.rows - i + 1] = {
      title = day(r.from, w.year) .. " – " .. (r.current and "now" or day(r.to, w.year)),
      detail = r.unlocks and (math.floor(r.unlocks) .. " unlocks a day") or nil,
      trailing = duration(r.perDay) .. " a day",
      color = r.current and "accent" or nil,
    }
  end
  local more = {}
  if current then more[#more + 1] = { value = duration(current.perDay), label = w.this } end
  if low and #sum.rows > 1 then
    more[#more + 1] = { value = duration(low.perDay), label = "Lowest, " .. os.date(w.name, low.from) }
    more[#more + 1] = { value = duration(high.perDay), label = "Highest, " .. os.date(w.name, high.from) }
  end
  local top = {}
  for i, a in ipairs(sum.top or {}) do
    top[i] = { title = a.app, trailing = duration(a.minutes), range = { low = 0, high = math.floor(a.minutes) } }
  end
  local n = #sum.rows
  return page.show{
    title = "Screen time",
    subtitle = "Android's " .. w.many,
    cards = {
      {
        kind = "stat", size = "4x1", value = "≈" .. duration(sum.perDay),
        label = "A day over " .. n .. " " .. (n == 1 and w.one or w.many), more = #more > 0 and more or nil,
      },
      {
        kind = "chart", size = "4x2", style = "bars", points = points, min = 0,
        labels = n > 1 and { day(sum.rows[1].from, w.year), sum.rows[n].current and "Now" or day(sum.rows[n].from, w.year) } or nil,
        goal = limit and { value = limit, label = "Limit" } or nil,
        zones = limit and { { from = limit, color = "warn" }, { from = limit * 1.5, color = "bad" } } or nil,
      },
      { kind = "list", size = "4x4", items = list, empty = "No usage recorded yet" },
      { kind = "list", size = "4x2", items = top, empty = "No apps recorded yet" },
    },
    buttons = { { label = w.button, icon = w.icon, args = w.other } },
  }
end

-- A row for each month (or year) in the log, where no page opens, and from a run by hand.
local function logRows(sum, which)
  local w = WORDS[which]
  local title = "Screen time by " .. w.one
  if #sum.rows == 0 then return log(title, "No usage recorded yet") end
  local t = { { w.title, "Total", "A day" } }
  for _, r in ipairs(sum.rows) do
    t[#t + 1] = { day(r.from, w.year) .. " – " .. (r.current and "now" or day(r.to, w.year)), duration(r.minutes), duration(r.perDay) }
  end
  log(title, fmt.table(t, { header = true, align = "lrr" }))
end

-- A tap on the widget, gui screen-time-months, the page's buttons, or a run by hand: the page, or a
-- row for each month (or year) in the log. A run by hand with no words logs, as it did.
if asked then
  local which = word == "years" and "years" or "months"
  local sum = which == "years" and usage.summary("year") or s
  if not sum then return end
  if word == nil and started == nil then return logRows(sum, which) end
  if not showPage(sum, which) then logRows(sum, which) end
end
