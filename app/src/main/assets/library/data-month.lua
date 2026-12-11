-- data-month.lua — your mobile data this month, against your plan, and a page of the month day by day. No network.
-- @title Data this month
-- @icon data_usage
-- @desc Mobile data since your plan's day, as a bar toward your plan: a widget. Its page shows the plan month day by day, with Wi-Fi, and the months before
-- @author Kolahal
-- @version 1.6
-- @widget progress 2x1
-- @page month
-- @uses usage
-- @tags data, usage, progress
-- @requires 0.5.38
--
-- Usage:
--   gui data-month              its page of this plan month
--   gui data-month month 1      the plan month before; 2 the one before that
--
-- Its widget, once you placed it on the widgets page, shows the mobile data used since your plan
-- started again this month, with a bar toward your plan: the same month as the data month command.
-- Set your plan in GB with config set data.plan 75, and the day it starts again with
-- config set data.start-day 5. The bar turns red when the pace for the month goes over the plan.
-- Without a plan it shows the data alone. A tap on it opens its page.
--
-- The page shows the plan month: the mobile data toward your plan with the pace, a bar for each
-- day's mobile data (in the warning color over the plan's share of a day), and the Wi-Fi data. Its
-- buttons go to the plan month before and after, two plan months back: Android keeps about three
-- months of data use. Pages are in Lab (Plugin pages on Settings' Lab page); without them a tap
-- logs the month, as a run by hand (plugin run data-month) does: that one always writes to the log.
-- It needs usage access for Kolahal (allow usage) and its own "Your app usage" switch.
-- On Android 9, which doesn't tell the mobile data, it shows the Wi-Fi data.

-- What started this run: the widgets page ("widget"), a tap ("action"), a page's button ("page"),
-- or you (nil).
local started = event and event.name
local word = (args or {})[1]
local asked = (started == nil or started == "action" or started == "page") and (word == nil or word == "month")
local GB, MB = 1e9, 1e6
-- How many plan months back the page goes. Android deletes its data use after about 90 days, so
-- a month further back would show 0 as if nothing was used.
local BACK = 2
local tap = { args = "month", page = "plugin", label = "Show the month" }

-- The plan's month, as Kolahal counts it: nil without usage access or the switch.
local month = usage.data("month")

-- In GB with one decimal: "31.2".
local function gb(bytes) return string.format("%.1f", (bytes or 0) / GB) end
-- A day as "5 Nov".
local function dayMonth(t) return (os.date("%d %b", t):gsub("^0", "")) end
-- A day as "5 Nov", with the year when it isn't this one: "5 Nov 2026".
local function dated(t)
  if os.date("%Y", t) == os.date("%Y") then return dayMonth(t) end
  return dayMonth(t) .. " " .. os.date("%Y", t)
end

if month == nil then
  if widget then
    widget.show{ kind = "stat", title = "Data this month", icon = "wifi", value = "–",
      label = "Needs usage access", tap = { args = "month", page = "log", label = "Show what to do" } }
  end
  if asked then
    log("Data this month needs usage access", "Run allow usage, and turn on \"Your app usage\" on this plugin's sheet")
  end
  return
end

local sinceText = dayMonth(month.since)
local mobile, plan = month.mobile, month.plan

if widget then
  if mobile == nil then
    -- Android 9: no mobile data. The Wi-Fi data as a number: there is no plan to show a bar toward.
    widget.show{ kind = "stat", title = "Wi-Fi this month", icon = "wifi", value = gb(month.wifi), unit = "GB",
      label = "Since " .. sinceText, staleAfter = 30 * 60, tap = tap }
  elseif plan then
    widget.show{
      title = "Data this month", icon = "wifi",
      value = mobile / GB, max = plan / GB,
      text = gb(mobile), label = "Of " .. math.floor(plan / GB) .. " GB",
      -- Red when the pace for the month goes over the plan.
      color = month.pace > plan and "bad" or nil,
      staleAfter = 30 * 60,
      tap = tap,
    }
  else
    -- No plan: the data as a number, with no bar that would stand for nothing.
    widget.show{ kind = "stat", title = "Data this month", icon = "wifi", value = gb(mobile), unit = "GB",
      label = "Mobile since " .. sinceText, staleAfter = 30 * 60, tap = tap }
  end
end

-- The first day of the plan month `back` months before this one, at midnight; -1 is the next one.
-- Kolahal's plan day is 1 to 28, so every month has it.
local first = os.date("*t", month.since)
local function startOf(back)
  if back == 0 then return month.since end
  return os.time({ year = first.year, month = first.month - back, day = first.day, hour = 0 })
end

-- The data used from `from` to `to`, from Android's data since each: { mobile, wifi }, mobile nil
-- on Android 9. `to` is nil for now.
local function between(a, b)
  b = b or { mobile = 0, wifi = 0 }
  return {
    mobile = a.mobile and b.mobile and math.max(0, a.mobile - b.mobile) or nil,
    wifi = math.max(0, (a.wifi or 0) - (b.wifi or 0)),
  }
end

-- The page of the plan month `back` months before this one: the mobile data toward the plan, a bar
-- for each day's mobile data (Wi-Fi on Android 9), and the Wi-Fi data. Returns false where no page
-- can open.
local function showPage(back)
  local from = startOf(back)
  local to = back > 0 and startOf(back - 1) or nil
  local d = os.date("*t", from)
  -- Each day's data: Android tells the data since a time, so a day is the data since its midnight
  -- less the data since the next one. A run asks Android once for each day of the month.
  local totals, i = {}, 0
  while true do
    local t = os.time({ year = d.year, month = d.month, day = d.day + i, hour = 0 })
    if (to and t >= to) or t > os.time() then break end
    totals[#totals + 1] = usage.data(t)
    i = i + 1
  end
  local last = to and usage.data(to) or nil
  local wifiDays = mobile == nil
  local points = {}
  for k, a in ipairs(totals) do
    local day = between(a, totals[k + 1] or last)
    points[k] = math.floor((wifiDays and day.wifi or day.mobile or 0) / MB + 0.5)
  end
  local whole = between(totals[1] or usage.data(from), last)
  -- The month's length in days, to the next plan day: the plan's share of a day.
  local monthDays = math.floor((startOf(back - 1) - from) / 86400 + 0.5)
  local share = plan and (plan / MB / monthDays) or nil
  local used = whole.mobile
  local cards = {}
  if used ~= nil and plan then
    local text = gb(used) .. " of " .. math.floor(plan / GB) .. " GB"
    local label = back == 0 and ("On pace for " .. gb(month.pace) .. " GB") or (math.floor(used / plan * 100) .. "% of the plan")
    local over = back == 0 and month.pace > plan or used > plan
    cards[#cards + 1] = { kind = "progress", size = "4x1", style = "bar", value = used / GB, max = plan / GB,
      text = text, label = label, color = over and "bad" or nil }
  elseif used ~= nil then
    cards[#cards + 1] = { kind = "stat", size = "4x1", value = gb(used), unit = "GB", label = "Mobile, no plan set" }
  end
  cards[#cards + 1] = {
    kind = "chart", size = "4x2", style = "bars", points = points, min = 0,
    label = wifiDays and "Wi-Fi a day, in MB" or "Mobile data a day, in MB",
    labels = #points > 1 and { dayMonth(from), back == 0 and "Today" or dayMonth(os.time({ year = d.year, month = d.month, day = d.day + #points - 1, hour = 12 })) } or nil,
    goal = (share and not wifiDays) and { value = math.floor(share + 0.5), label = "Plan a day" } or nil,
    zones = (share and not wifiDays) and { { from = math.floor(share + 0.5), color = "warn" } } or nil,
  }
  local more = {}
  if used ~= nil then more[#more + 1] = { value = gb(used) .. " GB", label = "Mobile" } end
  if back == 0 then
    more[#more + 1] = { value = tostring(month.daysLeft), label = month.daysLeft == 1 and "Day left" or "Days left" }
    if used ~= nil then more[#more + 1] = { value = gb(month.pace) .. " GB", label = "On pace for" } end
  end
  cards[#cards + 1] = { kind = "stat", size = "4x1", value = gb(whole.wifi), unit = "GB", label = "Wi-Fi", more = #more > 0 and more or nil }
  local buttons = {}
  if back < BACK then
    buttons[#buttons + 1] = { label = os.date("%B", startOf(back + 1)), icon = "chevron_left", args = "month " .. (back + 1) }
  end
  if back > 0 then
    buttons[#buttons + 1] = { label = os.date("%B", startOf(back - 1)), icon = "chevron_right", args = "month " .. (back - 1) }
  end
  return page.show{
    title = "Data",
    subtitle = dated(from) .. " – " .. (to and dated(to - 43200) or "today"),
    cards = cards,
    buttons = buttons,
  }
end

-- This plan month in the log, where no page opens, and from a run by hand.
local function logMonth()
  local lines = {}
  if mobile ~= nil then
    lines[#lines + 1] = "Mobile: " .. gb(mobile) .. " GB"
    if plan then
      lines[#lines + 1] = fmt.bar(mobile / GB, { max = plan / GB })
      lines[#lines + 1] = string.format("%d%% of %d GB · on pace for %s GB · %d %s left",
        math.floor(mobile / plan * 100), math.floor(plan / GB), gb(month.pace), month.daysLeft, month.daysLeft == 1 and "day" or "days")
    else
      lines[#lines + 1] = "No plan · config set data.plan 75"
    end
  end
  lines[#lines + 1] = "Wi-Fi: " .. gb(month.wifi) .. " GB"
  log("Data since " .. sinceText, table.concat(lines, "\n"))
end

-- A plan month before this one in the log, where no page opens.
local function logBefore(back)
  local from, to = startOf(back), startOf(back - 1)
  local used = between(usage.data(from), usage.data(to))
  local lines = {}
  if used.mobile ~= nil then
    lines[#lines + 1] = "Mobile: " .. gb(used.mobile) .. " GB" .. (plan and string.format(", %d%% of %d GB", math.floor(used.mobile / plan * 100), math.floor(plan / GB)) or "")
  end
  lines[#lines + 1] = "Wi-Fi: " .. gb(used.wifi) .. " GB"
  log("Data " .. dated(from) .. " – " .. dated(to - 43200), table.concat(lines, "\n"))
end

-- A tap on the widget, gui data-month, the page's buttons, or a run by hand: the page, or the month
-- in the log. A run by hand with no words writes this plan month to the log.
if asked then
  local back = math.floor(tonumber((args or {})[2] or "0") or -1)
  if back < 0 or back > BACK then
    return log(fmt.color("muted", "Usage: gui data-month month [0-" .. BACK .. "]"), "0 is this plan month, 1 the one before")
  end
  if word == nil and started == nil then return logMonth() end
  if showPage(back) then return end
  if back == 0 then logMonth() else logBefore(back) end
end
