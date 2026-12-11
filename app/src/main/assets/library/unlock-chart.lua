-- unlock-chart.lua — how often you unlocked the phone: today's count, over a bar for each of the last 7 days, and a page of 30. No network.
-- @title Unlocks
-- @icon unlock
-- @desc Today's unlocks, over a bar for each of the last 7 days: a widget. Its page shows 30 days, with the average and the busiest day
-- @author Kolahal
-- @version 1.4
-- @widget chart 2x2
-- @page days
-- @on unlock
-- @tags unlocks, screen time, chart
-- @requires 0.5.38
--
-- Usage:
--   gui unlock-chart            its page of the last 30 days
--
-- Its widget, once you placed it on the widgets page, shows today's count large, over seven bars:
-- one for each day, the oldest first. It runs when you unlock the phone, so the count is right
-- when you arrive. With a daily limit for unlocks (config set usage.unlock-limit 40), the limit
-- shows as a dashed line across the bars, so the days over it stand above it.
-- A tap on it opens its page: today's count with the average day, the most and the least, over a
-- bar for each of the last 30 days that Kolahal has a count for, those over the limit in the
-- warning color. Pages are in Lab (Plugin pages on Settings' Lab page); without them, a tap logs the
-- seven days and turns home to the log, as a run by hand (plugin run unlock-chart) does. A run by
-- hand writes to the log; gui unlock-chart opens the page.
--
-- The counts are the ones the unlocks command shows. It needs no access.

-- What started this run: an unlock, the widgets page ("widget"), a tap ("action"), a page's button
-- ("page"), or you (nil).
local started = event and event.name
-- Every unlock starts a run. With no widget placed, there is nothing to fill.
if started == "unlock" and not (widget and allowed("widget")) then return end
local word = (args or {})[1]

-- The last 7 days, the oldest first: the last number is today's.
local days = device.unlocks(7)
-- An older Kolahal knows only today's count, and gives it as a number.
if type(days) ~= "table" then days = { days } end
local today = math.floor(days[#days] or 0)
-- Your daily limit for unlocks, nil without one: a line on the card.
local limit = device.unlockLimit()
if limit then limit = math.floor(limit) end

-- The weekday of the day that was `ago` days before today ("Mon"), and its date ("14 Nov"). Noon
-- keeps clear of the hour that a clock change adds or removes.
local now = os.date("*t")
local function noon(ago) return os.time({ year = now.year, month = now.month, day = now.day - ago, hour = 12 }) end
local function weekday(ago) return os.date("%a", noon(ago)) end
local function dayMonth(ago) return (os.date("%d %b", noon(ago)):gsub("^0", "")) end

-- A row for each day, the day's name and its count, and the busiest day's count: the top of the bars.
local rows, most = {}, 1
for i, n in ipairs(days) do
  rows[i] = { i == #days and "Today" or weekday(#days - i), math.floor(n) }
  if n > most then most = math.floor(n) end
end
-- The line is on the scale too, so a week under the limit has the line above its bars.
if limit and limit > most then most = limit end

-- Its widget: today's count large, over the bars. The bars start at 0, so a quiet day is a short
-- bar, not a missing one. The summary is what a screen reader says for the bars.
-- A tap runs this script again with "days" and opens its page. The card's name is the same words
-- as its @title line.
if widget then
  local said = {}
  for i, row in ipairs(rows) do said[i] = row[1] .. " " .. row[2] end
  widget.show{
    title = "Unlocks", icon = "unlock",
    value = today,
    label = today == 1 and "Unlock today" or "Unlocks today",
    points = days,
    style = "bars",
    min = 0,
    max = most,
    labels = { rows[1][1], "Today" },
    -- A screen reader hears the limit first, then each day.
    summary = (limit and "Limit " .. limit .. " a day. " or "") .. table.concat(said, ", "),
    -- Your daily limit as a dashed line; none without a limit.
    goal = limit and { value = limit, label = "Limit" } or nil,
    -- The page opens at once; without pages, the tap logs the week.
    tap = { args = "days", page = "plugin", label = "Show 30 days" },
  }
end

-- The page: today's count with the average day, the most and the least, over a bar for each of the
-- last 30 days, those over your limit in the warning color. Returns false where no page can open.
local function showPage()
  local month = device.unlocks(30)
  if type(month) ~= "table" then month = days end
  local sum, high, low = 0, nil, nil
  for _, n in ipairs(month) do
    sum = sum + n
    if not high or n > high then high = n end
    if not low or n < low then low = n end
  end
  local n = #month
  local said = {}
  for i, c in ipairs(month) do said[i] = tostring(math.floor(c)) end
  return page.show{
    title = "Unlocks",
    subtitle = "The last " .. n .. (n == 1 and " day" or " days"),
    cards = {
      {
        kind = "stat", size = "4x1", value = today, label = today == 1 and "Unlock today" or "Unlocks today",
        more = {
          { value = tostring(n > 0 and math.floor(sum / n + 0.5) or 0), label = "A day" },
          { value = tostring(math.floor(high or 0)), label = "Most" },
          { value = tostring(math.floor(low or 0)), label = "Least" },
        },
      },
      {
        kind = "chart", size = "4x4", style = "bars", points = month, min = 0,
        labels = { n > 1 and dayMonth(n - 1) or "Today", "Today" },
        goal = limit and { value = limit, label = "Limit" } or nil,
        zones = limit and { { from = limit, color = "warn" } } or nil,
        summary = (limit and "Limit " .. limit .. " a day. " or "") .. "Unlocks on the last " .. n .. " days: " .. table.concat(said, ", "),
      },
    },
  }
end

-- A tap on the widget or gui unlock-chart: the page; a run by hand, or where no page opens: the days
-- in the log, each with its bar on one scale. A tap on a card drawn before 1.3 ("week") logs, as it
-- did. A run for an unlock or for the widgets page logs nothing.
local asked = started == nil or started == "action" or started == "page"
if asked and word == "days" then
  if not showPage() then log("Unlocks in the last " .. #days .. " days", fmt.bars(rows)) end
elseif started == nil or (asked and word == "week") then
  log("Unlocks in the last " .. #days .. " days", fmt.bars(rows))
end
