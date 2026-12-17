-- screen-time-months.lua — your screen time a day, a bar for each of Android's months, and a page of them. No network.
-- @title Screen time by month
-- @icon hourglass_bottom
-- @desc Your screen time a day, a bar for each month Android keeps: a widget. Its page shows each month's dates, unlocks and top apps, and Android's years
-- @author Kolahal
-- @version 1.10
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
-- The page has two views, Months and Years. Each shows the average day with the current month's
-- (or year's), a bar for each, named, in the warning color over the limit (the error color from
-- one and a half times it), with the highest called out, the five apps used most
-- over them, each with its icon, and a table of them with their dates, totals and unlocks a day.
-- A drag down at the top shows it again. With its page switched off on its sheet, a tap logs the
-- same, as a run by hand (plugin run screen-time-months) does.
-- It needs usage access for Kolahal (allow usage) and its own "Your app usage" switch. Without
-- them the card says so, and a tap opens the page, which says what to do.

-- What started this run: the widgets page ("widget"), a tap ("action"), a tap on its page ("page"),
-- or you (nil).
local started = event and event.name
local word = (args or {})[1]
-- A run that may open the page or log: one you started, a tap, or a tap on the page.
local asked = (started == nil or started == "action" or started == "page") and (word == nil or word == "months" or word == "years")

-- Minutes in Kolahal's words: "4h 12m", "3h" or "38m".
local function duration(minutes) return fmt.duration(math.floor(minutes or 0) * 60) end

-- A day of a month's start, from seconds since 1970: "13 Jun"; with the year for a year: "13 Jun 2025".
local function day(seconds, year) return (os.date(year and "%d %b %Y" or "%d %b", seconds):gsub("^0", "")) end
-- The same, with the year when it isn't this year: Android keeps more than 12 months, so two of
-- its months can start on the same day of the same month.
local thisYear = os.date("%Y")
local function dayOf(seconds) return day(seconds, os.date("%Y", seconds) ~= thisYear) end

-- A total in Kolahal's words, in whole hours from 100 hours: "438h", "54h 12m".
local function total(minutes)
  if minutes >= 100 * 60 then return math.floor(minutes / 60 + 0.5) .. "h" end
  return duration(minutes)
end

local tap = { args = "months", page = "plugin", label = "Show the months" }
local s = usage.summary("month")

-- Nil without usage access or the switch: the card says so, and a tap opens the page, which says
-- what to do; where no page opens, the log does. The page is old after a minute, so it looks again
-- once you come back with access on.
if s == nil then
  if widget then
    widget.show{ kind = "stat", title = "Screen time by month", icon = "timer", value = "–", label = "Needs usage access",
      tap = { args = "months", page = "plugin", label = "Show what to do" } }
  end
  if asked then
    local shown = page.show{
      title = "Screen time",
      subtitle = "Needs usage access",
      refresh = { args = word == "years" and "years" or "months" },
      staleAfter = 60,
      cards = { { kind = "text", text = "Run " .. fmt.bold("allow usage") .. ", and turn on \"Your app usage\" on this plugin's sheet",
        caption = "Then pull down here to look again" } },
    }
    if not shown then
      log("Screen time by month needs usage access", "Run allow usage, and turn on \"Your app usage\" on this plugin's sheet")
    end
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
      -- The page opens at once; where no page opens, the tap logs the months.
      tap = tap,
    }
  end
end

-- The words for a period: "month" or "year", the current one, the subtitle's start, and the table's
-- title and first column.
local WORDS = {
  months = { this = "this month", table = "Months", column = "Month" },
  years = { this = "this year", table = "Years", column = "Year", year = true },
}

-- The page of a period's summary: the average day with the current one's; a bar for each, named,
-- in the warning color over the limit and the error color from one and a half times it; the five
-- apps used most over them; and a table of them, the newest first. The subtitle has the dates
-- they cover. A month or a year is named by the day it starts, and a year by its year alone. The
-- bars start with a second month or year; with none yet, one line says so. One description for
-- the page and, where no page opens, the log.
local function pageOf(sum, which)
  local w = WORDS[which]
  local n = #sum.rows
  local points, names, words, current = {}, {}, {}, nil
  local grid = { { w.column, "Total", "A day", "Unlocks a day" } }
  for i, r in ipairs(sum.rows) do
    points[i] = r.perDay
    names[i] = r.current and "Now" or (w.year and os.date("%Y", r.from) or dayOf(r.from))
    words[i] = duration(r.perDay)
    if r.current then current = r end
    grid[n - i + 2] = {
      w.year and os.date("%Y", r.from) or (dayOf(r.from) .. " – " .. (r.current and "now" or dayOf(r.to))),
      total(r.minutes), duration(r.perDay),
      r.unlocks and tostring(math.floor(r.unlocks)) or "",
    }
  end
  local top = {}
  for i, a in ipairs(sum.top or {}) do
    top[i] = { title = a.app, app = a.pkg, trailing = total(a.minutes), range = { low = 0, high = math.floor(a.minutes) } }
  end
  local cards
  if n == 0 then
    cards = { { kind = "list", items = {}, empty = "No usage recorded yet" } }
  else
    cards = {
      {
        kind = "stat", size = "4x1",
        -- ≈: Android's own totals, about right, as usage month says.
        value = sum.perDay and ("≈" .. duration(sum.perDay)) or "–",
        label = "Daily average",
        more = current and { { value = duration(current.perDay), label = w.this } } or nil,
      },
    }
    if n > 1 then
      cards[#cards + 1] = {
        kind = "chart", size = "4x2", style = "bars", points = points, min = 0,
        labels = names, texts = words,
        goal = limit and { value = limit, label = "Limit" } or nil,
        zones = limit and { { from = limit, color = "warn" }, { from = limit * 1.5, color = "bad" } } or nil,
      }
    end
    cards[#cards + 1] = { kind = "list", title = "Most used", items = top, empty = "No apps recorded yet" }
    cards[#cards + 1] = { kind = "table", title = w.table, rows = grid, header = true, align = "lrrr" }
  end
  return {
    title = "Screen time",
    subtitle = n > 0 and (day(sum.rows[1].from, w.year) .. " – now") or nil,
    views = {
      { label = "Months", args = "months", on = which == "months" },
      { label = "Years", args = "years", on = which == "years" },
    },
    refresh = { args = which },
    -- Android's months and years move slowly: the page is old after an hour.
    staleAfter = 60 * 60,
    cards = cards,
  }
end

-- A tap on the widget, gui screen-time-months or the page's views: the page, or the same in the
-- log. A run by hand writes to the log: it gets no page.
if asked then
  local which = word == "years" and "years" or "months"
  local sum = s
  if which == "years" then sum = usage.summary("year") end
  if not sum then return end
  local p = pageOf(sum, which)
  if not page.show(p) then page.log(p) end
end
