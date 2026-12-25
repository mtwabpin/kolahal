-- weight.lua — your weight over the last 8 weeks as a line, with the change and a goal, and a page of a year. No network.
-- @command
-- @desc Your weight over the last 8 weeks, with the change since the first entry: a widget. gui weight opens a page of 8 weeks or a year, and every entry
-- @usage [<weight>|undo|weeks|year]
-- @title Weight trend
-- @icon monitor_weight
-- @author Kolahal
-- @version 1.9
-- @widget chart 2x2
-- @page weeks
-- @option unit kg|lb The unit you weigh in
-- @option goal "" [number 0.00..] The weight you aim for, in that unit; empty for none
-- @tags weight, health, chart
-- @requires 1.18.0
--
-- Usage:
--   weight                      the last entries, newest first
--   weight 78.4                 save today's weight; a second one today replaces the first
--   weight undo                 take the newest entry away
--   gui weight                  the page of the last 8 weeks
--   gui weight year             the page of the last year, a point for each week
--
-- Its widget, once you placed it on the widgets page, shows the newest weight large, over a line
-- through your entries of the last 8 weeks, and the change since the first of them. With no entry in
-- that time, it shows the newest one and its day. With a goal set, the goal is a dashed line across.
-- A tap on it opens its page. Before the first entry, it says what to type.
--
-- The page shows a line through the entries of the last 8 weeks, or of the last year as a point for
-- each week (its average), with the goal as a dashed line, from a second entry on; the newest weight
-- with the change over them and how far it is to the goal; and the newest 14 entries of that time.
-- Before the first entry, it says what Add does. 8 weeks and A year
-- under its title switch between the two, Add saves an entry (today's; a second one replaces it),
-- and a long-press on the newest entry removes it, once you confirm it. With its page switched off
-- on its sheet, a tap logs the last entries, as weight does. A typed command writes to the log;
-- gui weight opens the page.
--
-- Its options: unit (kg or lb) and goal (a weight in that unit, or empty for none). Each entry
-- keeps the unit it was typed in, so a change of unit converts the old ones. Every entry is kept in
-- its own store, one a day (about 15 bytes a day). It needs no access.

-- What started this run: the widgets page ("widget"), a tap ("action"), a page's button or form
-- ("page"), or you (nil).
local started = event and event.name

-- The days its widget shows: 8 weeks. A chart keeps 60 points, so one entry a day always fits.
local DAYS = 56
-- The weeks of the year view.
local WEEKS = 52
local KG_PER_LB = 0.45359237

-- The day that was `back` days before today, as "2026-11-14". Noon keeps clear of the hour that a
-- clock change adds or removes.
local now = os.date("*t")
local function noon(back)
  return os.time({ year = now.year, month = now.month, day = now.day - back, hour = 12 })
end
local function day(back) return os.date("%Y-%m-%d", noon(back)) end
local today, oldest = day(0), day(DAYS - 1)

-- "2026-10-02" as the other plugins write a day: "2 Oct"; today is "Today".
local function dayMonth(d)
  if d == today then return "Today" end
  local y, m, dd = d:match("^(%d+)-(%d+)-(%d+)$")
  local t = os.time({ year = tonumber(y), month = tonumber(m), day = tonumber(dd), hour = 12 })
  -- With the year when it is most of a year back.
  return tonumber(dd) .. " " .. os.date("%b", t) .. (d < day(330) and " " .. y or "")
end

local function trim(s) return ((s or ""):gsub("^%s+", ""):gsub("%s+$", "")) end
-- A number as typed: 78.4, or 78,4 where a comma is the decimal mark. Nil for anything else.
local function number(s)
  s = trim(s):gsub(",", ".")
  if not s:match("^%d+%.?%d*$") then return nil end
  return tonumber(s)
end

-- The unit to show, from its option, and the goal in it (nil for none or a word).
local unit = trim(options.unit) == "lb" and "lb" or "kg"
local goal = number(options.goal)
if goal and goal <= 0 then goal = nil end

-- The entries, the oldest first, kept as one text: "2026-10-02=81.2kg 2026-10-03=81.0kg". Each
-- keeps the unit it was typed in. Every entry is kept.
local entries = {}
for d, v, u in (store.get("entries") or ""):gmatch("(%d+%-%d+%-%d+)=([%d.]+)(%a+)") do
  if tonumber(v) then entries[#entries + 1] = { day = d, value = tonumber(v), unit = u } end
end
table.sort(entries, function(a, b) return a.day < b.day end)
local function save()
  local parts = {}
  for i, e in ipairs(entries) do parts[i] = e.day .. "=" .. e.value .. e.unit end
  store.set("entries", #parts > 0 and table.concat(parts, " ") or nil)
end

-- The entries from `from` ("2026-10-02") on, the oldest first.
local function since(from)
  local out = {}
  for _, e in ipairs(entries) do if e.day >= from then out[#out + 1] = e end end
  return out
end

-- An entry's weight in the unit shown, to one decimal.
local function inUnit(e)
  local v = e.value
  if e.unit ~= unit then v = (unit == "lb") and v / KG_PER_LB or v * KG_PER_LB end
  return math.floor(v * 10 + 0.5) / 10
end
-- "78.4 kg"; a goal of 76 is "76".
local function weightText(v) return string.format("%.1f", v) .. " " .. unit end
local function short(v) return (string.format("%.1f", v):gsub("%.0$", "")) end
-- The change from the first of `list` to its newest: "-2.8 kg since 2 Oct", "No change since 2 Oct".
local function changeText(list)
  local first, last = list[1], list[#list]
  local change = inUnit(last) - inUnit(first)
  if math.abs(change) < 0.05 then return "No change since " .. dayMonth(first.day) end
  return string.format("%+.1f", change) .. " " .. unit .. " since " .. dayMonth(first.day)
end

-- Its widget: the newest weight large, over a line through the entries of the last 8 weeks, the
-- oldest first, with the first entry's day and the newest's at its ends. A goal is a dashed line:
-- the chart's scale takes it in. The summary is what a screen reader says for the line. A tap opens
-- the page; where no page opens, it logs the entries.
-- The widget is old at midnight, when "Today" under the newest entry is no longer true.
local function fillWidget()
  if not widget then return end
  local recent = since(oldest)
  local midnight = os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 })
  local card = {
    title = "Weight", icon = "monitor_weight",
    style = "line",
    goal = goal and { value = goal, label = "Goal " .. short(goal) } or nil,
    tap = { args = "weeks", page = "plugin", label = "Show the entries" },
    -- A change on another card, or typed, fills only that card or the first one. So the content
    -- is old after 15 minutes, and at midnight at the latest: this card shows the change then.
    staleAfter = math.max(60, math.min(900, midnight - os.time())),
  }
  if #recent == 0 then
    card.points = {}
    if #entries > 0 then
      -- The entries are older than the line: the newest of them, and its day.
      local newest = entries[#entries]
      card.value = weightText(inUnit(newest))
      card.label = "Last entry " .. dayMonth(newest.day)
      card.summary = "Weight " .. card.value .. " on " .. dayMonth(newest.day) .. ", no entry in the last 8 weeks."
      return widget.show(card)
    end
    card.value = "No entries"
    card.label = "Type weight 78.4 to start"
    card.summary = "No weight saved yet." .. (goal and (" Goal " .. short(goal) .. ".") or "")
    return widget.show(card)
  end
  local points = {}
  for i, e in ipairs(recent) do points[i] = inUnit(e) end
  local first, last = recent[1], recent[#recent]
  card.points = points
  card.value = weightText(inUnit(last))
  local name = unit == "lb" and " pounds" or " kilograms"
  local goalWords = goal and ("; goal " .. short(goal)) or ""
  if #recent == 1 then
    -- One entry: no change yet, and no line to label.
    card.label = "First entry, " .. (first.day == today and "today" or dayMonth(first.day))
    card.summary = "Weight " .. short(inUnit(last)) .. name .. ", the first entry" .. goalWords .. "."
    return widget.show(card)
  end
  card.label = changeText(recent)
  card.labels = { dayMonth(first.day), dayMonth(last.day) }
  local went = inUnit(last) - inUnit(first)
  local trend = math.abs(went) < 0.05 and ("Weight stayed at " .. short(inUnit(last)) .. name)
    or ("Weight " .. (went < 0 and "fell" or "rose") .. " from " .. short(inUnit(first)) .. " to "
      .. short(inUnit(last)) .. name)
  card.summary = trend .. " since " .. dayMonth(first.day) .. goalWords .. "."
  widget.show(card)
end

-- The last entries in the log, the newest first, with the change from the entry before each.
local function logEntries()
  if #entries == 0 then
    return log("No weight saved yet", "'weight 78.4' saves today's", { copy = "weight 78.4" })
  end
  local rows = { { "Day", "Weight", "Change" } }
  for i = #entries, math.max(1, #entries - 9), -1 do
    local e, before = entries[i], entries[i - 1]
    local change = before and string.format("%+.1f", inUnit(e) - inUnit(before)) or ""
    rows[#rows + 1] = { dayMonth(e.day), weightText(inUnit(e)), change }
  end
  local recent = since(oldest)
  local stats = { { weightText(inUnit(entries[#entries])), dayMonth(entries[#entries].day) } }
  if #recent > 1 then stats[2] = { (changeText(recent):match("^(%S+ %a+)")), "since " .. dayMonth(recent[1].day) } end
  if goal then stats[#stats + 1] = { short(goal) .. " " .. unit, "Goal" } end
  log("Weight", fmt.stats(stats) .. "\n" .. fmt.table(rows, { header = true, align = "lrr" }))
end

-- An entry's day at noon, for fmt.day.
local function noonOf(d)
  local y, m, dd = d:match("^(%d+)-(%d+)-(%d+)$")
  return os.time({ year = tonumber(y), month = tonumber(m), day = tonumber(dd), hour = 12 })
end

-- The page, of 8 weeks ("weeks") or a year ("year"), the two its views switch between: a line
-- through the entries, or a point for each week of the year with an entry (its average), the goal
-- as a dashed line, which calls out the lowest and the highest; the newest weight with the change
-- over the line and the way to the goal; and the newest 14 entries of that time, the newest first,
-- whose long-press removes the newest once you confirm it. A time with fewer than two points has
-- no line. Add saves today's weight. The page is old at midnight, when "Today" moves
-- on. Returns false where no page can open.
local function showPage(view)
  -- What the form starts with: the newest weight, when the form takes it.
  local start = #entries > 0 and inUnit(entries[#entries]) or nil
  if start and (start < 1 or start > 999) then start = nil end
  local add = {
    label = "Add", icon = "add", args = "add " .. view,
    form = {
      title = "Today's weight",
      fields = { { name = "weight", kind = "number", label = "Weight", unit = unit, decimals = 1, min = 1, max = 999, value = start } },
    },
  }
  if #entries == 0 then
    return page.show{
      title = "Weight",
      cards = { { kind = "list", items = {}, empty = "No entries yet. Tap Add to save today's weight" } },
      buttons = { add },
    }
  end
  -- The line's points, with the day of each and its weight in words, and the days at its ends.
  local points, labels, texts, firstDay, lastDay = {}, {}, {}, nil, nil
  local function take(v, d)
    points[#points + 1] = v
    labels[#labels + 1] = dayMonth(d)
    texts[#texts + 1] = weightText(v)
    firstDay, lastDay = firstDay or d, d
  end
  if view == "year" then
    for week = WEEKS - 1, 0, -1 do
      local sum, n, last = 0, 0, nil
      for _, e in ipairs(since(day(week * 7 + 6))) do
        if e.day <= day(week * 7) then sum, n, last = sum + inUnit(e), n + 1, e.day end
      end
      if n > 0 then take(math.floor(sum / n * 10 + 0.5) / 10, last) end
    end
  else
    for _, e in ipairs(since(oldest)) do take(inUnit(e), e.day) end
  end
  local newest = entries[#entries]
  local stat = { kind = "stat", size = "4x1", value = weightText(inUnit(newest)), label = "Newest, " .. fmt.day(noonOf(newest.day)) }
  if #points > 1 then
    local change = points[#points] - points[1]
    stat.delta = math.abs(change) < 0.05 and ("0 " .. unit) or (string.format("%+.1f", change) .. " " .. unit)
    stat.trend = math.abs(change) < 0.05 and "flat" or (change < 0 and "down" or "up")
  end
  -- The way to the goal. The lowest and the highest are the line's own callouts.
  if goal then
    local away = inUnit(newest) - goal
    local there = math.abs(away) < 0.05
    stat.more = { { value = there and "Reached" or (short(math.abs(away)) .. " " .. unit), label = there and "the goal" or "to the goal" } }
  end
  -- The newest 14 entries of the time the view shows, the newest first, and how many it has. A
  -- change is in the good color toward the goal and the warning color away from it; without a goal
  -- it has no color.
  local from = view == "year" and day(WEEKS * 7 - 1) or oldest
  local inView = #since(from)
  local rows = {}
  for i = #entries, math.max(1, #entries - 13), -1 do
    local e, before = entries[i], entries[i - 1]
    if e.day < from then break end
    local change = before and (inUnit(e) - inUnit(before)) or 0
    local detail
    if math.abs(change) >= 0.05 then
      detail = string.format("%+.1f", change) .. " " .. unit
      if goal then
        local toward = math.abs(inUnit(e) - goal) < math.abs(inUnit(before) - goal)
        detail = fmt.color(toward and "good" or "warn", detail)
      end
    end
    rows[#rows + 1] = { title = fmt.day(noonOf(e.day)), trailing = weightText(inUnit(e)), detail = detail }
  end
  if rows[1] then rows[1].menu = { {
    -- Its day, so that a page opened before another change removes the entry its sheet names.
    label = "Remove", args = "undo " .. view .. " " .. newest.day, danger = true,
    form = {
      title = newest.day == today and ("Remove today's " .. weightText(inUnit(newest)) .. "?")
        or ("Remove " .. weightText(inUnit(newest)) .. " from " .. dayMonth(newest.day) .. "?"),
      button = "Remove",
    },
  } } end
  local cards = {}
  if #points > 1 then
    cards[1] = {
      kind = "chart", size = "4x4", style = "line", points = points, labels = labels, texts = texts,
      goal = goal and { value = goal, label = "Goal " .. short(goal) } or nil,
      summary = "Weight from " .. short(points[1]) .. " to " .. short(points[#points]) .. " " .. unit
        .. ", " .. dayMonth(firstDay) .. " to " .. dayMonth(lastDay) .. (goal and ("; goal " .. short(goal)) or "") .. ".",
    }
  end
  cards[#cards + 1] = stat
  cards[#cards + 1] = {
    kind = "list", title = "Entries", items = rows,
    badge = #rows < inView and (#rows .. " of " .. inView) or (inView > 0 and tostring(inView) or nil),
    empty = view == "year" and "No entries in the last year" or "No entries in the last 8 weeks",
    footer = #points == 1 and "The line starts with a second entry" or nil,
  }
  return page.show{
    title = "Weight",
    subtitle = view == "year" and "The last year, a point a week" or "The last 8 weeks",
    views = {
      { label = "8 weeks", args = "weeks", on = view ~= "year" },
      { label = "A year", args = "year", on = view == "year" },
    },
    refresh = { args = view },
    staleAfter = math.max(60, os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 }) - os.time()),
    cards = cards,
    buttons = { add },
  }
end

local word = trim(argline)
local first, view, which = word:match("^(%S*)%s*(%S*)%s*(%S*)$")
view = (view == "year") and "year" or "weeks"
-- A page's button or form: the page shows again, in the view it was in.
local fromPage = started == "page"

-- The page, or the entries in the log where no page opens.
local function openPage(v)
  if not showPage(v) then logEntries() end
end

if first == "undo" then
  -- The newest entry, or on the page the one of the row's day. One removed since the page was opened
  -- is left out, and the page shows the entries as they are.
  local at = #entries
  if which ~= "" then
    at = nil
    for i, e in ipairs(entries) do if e.day == which then at = i end end
  end
  local gone = at and table.remove(entries, at)
  if gone then save() end
  fillWidget()
  if fromPage then return openPage(view) end
  if not gone then return log("No entry to take away") end
  if gone.day == today then return log("Took away today's " .. weightText(inUnit(gone))) end
  return log("Took away " .. weightText(inUnit(gone)) .. " from " .. dayMonth(gone.day))
end

if first == "weeks" or first == "year" then
  fillWidget()
  return openPage(first)
end

if first ~= "" then
  -- weight 78.4 typed, or the page's Add, whose form gives the weight.
  local values = (event and event.values) or {}
  local v = (first == "add" and values.weight ~= nil) and tonumber(values.weight) or number(word)
  -- What the page's form takes too.
  if not v or v < 1 or v > 999 then
    if event and event.values then return form.error("A weight from 1 to 999", "weight") end
    return log(fmt.color("muted", "Usage: weight [<number>|undo|weeks|year]"), "Such as weight 78.4")
  end
  local replaced
  if #entries > 0 and entries[#entries].day == today then replaced = table.remove(entries) end
  -- Entries keep the unit they were typed in; one tenth is as fine as a scale shows.
  entries[#entries + 1] = { day = today, value = math.floor(v * 10 + 0.5) / 10, unit = unit }
  save()
  fillWidget()
  if fromPage then return openPage(view) end
  local hints = {}
  if replaced then hints[#hints + 1] = "It replaces today's " .. weightText(inUnit(replaced)) end
  local recent = since(oldest)
  if #recent > 1 then hints[#hints + 1] = changeText(recent) end
  return log("Saved " .. weightText(inUnit(entries[#entries])),
    #hints > 0 and table.concat(hints, "\n") or nil)
end

-- No words: the entries in the log, as weight typed writes them; gui weight runs with weeks. A tap
-- on a card drawn before 1.1 runs with no words: it logs them. A run for the widgets page fills the
-- widget and logs nothing.
fillWidget()
if started == nil then return logEntries() end
if started == "action" then logEntries() end
