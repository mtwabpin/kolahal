-- your-day.lua — your next events, the next reminder, your to-dos and unread headlines, one at a time on a card that turns. It fetches nothing.
-- @command
-- @desc Your next events, the next reminder, your to-dos and unread headlines, one at a time on a widget: a tap turns to the next. your-day logs them
-- @usage [undo]
-- @title Your day
-- @icon today
-- @author Kolahal
-- @version 1.2
-- @widget deck 4x1
-- @uses internet, calendar, reminders, todos, feeds
-- @tags calendar, todo, reminder, feeds, day
-- @requires 1.12.0
--
-- Usage:
--   your-day          what is on: events, the next reminder, to-dos and unread headlines
--   your-day undo     opens the to-do again that the widget marked as done last
--
-- Its widget, once you placed it on the widgets page, shows one thing at a time. A tap turns to the
-- next one, and a to-do with a description turns to that first. In this order:
--   Events      the next two, today or tomorrow, and an all-day one. One that is on now says until when.
--   Reminder    the next one, today or tomorrow.
--   To-dos      three open ones: those due by today first, then in your list's order.
--   Headlines   the two newest unread ones of your feeds.
-- A to-do's button marks it as done, which cancels its reminder too. For an hour after that, a
-- long-press on the card shows Undo, which opens it again and sets its reminder again. A to-do with a
-- reminder is there once, as the to-do. A headline's button opens it in the browser, and marks nothing
-- as read. With nothing at all, the card says "Nothing planned";
-- with every list switched off, what to turn on.
--
-- It reads only what is on the phone. Each list has its own switch on this plugin's sheet, and what is
-- switched off is left out. The events also need Kolahal's access to your calendar: type agenda once.
-- Its sheet lists internet access too, though it fetches nothing: a headline's button is a link, and a
-- link needs it. With that switch off, a headline has no button.

-- What started this run: a tap ("action"), the widgets page ("widget"), or you (nil).
local started = event and event.name
local now = os.time()

-- "done 12" is a to-do's button: 12 is the to-do's id. undo opens the last one again.
local word, id = (args or {})[1], (args or {})[2]
if word ~= nil and word ~= "undo" and not (word == "done" and id and id:match("^%d+$")) then
  return log(fmt.color("muted", "Usage: your-day [undo]"))
end
if word == "done" and todos.setDone(id, true) then
  store.set("last", id .. " " .. now)
end

-- The to-do the button marked last, and when.
local lastId, lastAt = (store.get("last") or ""):match("^(%d+) (%d+)$")
if word == "undo" then
  local opened = lastId ~= nil and todos.setDone(lastId, false)
  if opened then store.set("last", nil) end
  lastId = nil
  if not opened and started == nil then return log(fmt.color("muted", "Nothing to undo")) end
end

-- The day a time is on, as words inside a line: "today", "Tue 20 Oct".
local NEAR = { Today = "today", Tomorrow = "tomorrow", Yesterday = "yesterday" }
local function day(t)
  local d = fmt.day(t)
  return NEAR[d] or d
end
-- "18:30" today, "Tomorrow 18:30" on another day; [inside] a line, "tomorrow 18:30".
local function time(t, inside)
  if fmt.day(t) == fmt.day(now) then return fmt.clock(t) end
  return (inside and day(t) or fmt.day(t)) .. " " .. fmt.clock(t)
end

local cards = {}
local function add(card) cards[#cards + 1] = card end

-- The content is old after 15 minutes, or when the next thing begins or ends, but not within a minute.
local stale = 900
local function changesAt(t)
  if t > now then stale = math.max(60, math.min(stale, t - now)) end
end

-- The events of today and tomorrow. Those that are over are not in the list. Two with a time, and
-- always the next one to begin, also while two are on now; then the first all-day one.
local timed, ahead, allDay = {}, false, nil
for _, e in ipairs(calendar.events(2)) do
  if e.allDay then
    allDay = allDay or e
  else
    local on = e.starts <= now
    if #timed < 2 or (not on and not ahead) then timed[#timed + 1] = e end
    ahead = ahead or not on
  end
end
for _, e in ipairs(timed) do
  local on = e.starts <= now
  local text = time(e.starts)
  if on then
    text = "Now, until " .. time(e.ends, true)
  elseif e.ends > e.starts then
    -- An end on another day than the start says its day.
    text = text .. " to " .. (fmt.day(e.ends) == fmt.day(e.starts) and fmt.clock(e.ends) or time(e.ends, true))
  end
  changesAt(on and e.ends or e.starts)
  add{ icon = "event", title = e.title ~= "" and e.title or "Event", text = text, color = on and "good" or nil }
end
if allDay then
  -- It ends at a midnight: half a day before that is its last day.
  local last = allDay.ends - 12 * 3600
  local text = fmt.day(allDay.starts) .. ", all day"
  if last > allDay.starts and fmt.day(last) ~= fmt.day(allDay.starts) then
    text = fmt.day(allDay.starts) .. " to " .. day(last)
  end
  add{ icon = "event", title = allDay.title ~= "" and allDay.title or "Event", text = text }
end

-- The open to-dos, those due by today first, the earliest first, then in the list's own order.
local date = os.date("*t", now)
local function midnight(days) return os.time({ year = date.year, month = date.month, day = date.day + days, hour = 0 }) end
local due, rest, lastDone = {}, {}, false
for i, t in ipairs(todos.list()) do
  if t.done then
    if tostring(t.id) == lastId then lastDone = true end
  elseif t.due and t.due < midnight(1) then
    due[#due + 1] = { t = t, i = i }
  else
    rest[#rest + 1] = { t = t, i = i }
  end
end
table.sort(due, function(a, b)
  if a.t.due ~= b.t.due then return a.t.due < b.t.due end
  return a.i < b.i
end)
for _, x in ipairs(rest) do due[#due + 1] = x end

local todoCards, shownTodos = {}, {}
for i = 1, math.min(3, #due) do
  local t = due[i].t
  local text, late = "To-do", false
  if t.due then
    -- A day alone is late from the next day, a time from that time.
    if t.allDay then late = t.due < midnight(0) else late = t.due < now end
    text = (late and "Was due " or "Due ") .. day(t.due) .. (t.allDay and "" or " " .. fmt.clock(t.due))
    if not t.allDay then
      changesAt(t.due)
      shownTodos[t.text .. "\n" .. t.due] = true
    end
  end
  todoCards[i] = {
    icon = "task_alt", title = t.text, text = text, color = late and "warn" or nil,
    back = t.description and t.description:match("%S") and t.description or nil,
    button = { icon = "check", tap = { args = "done " .. t.id, label = "Mark as done" } },
  }
end

-- The next reminder, today or tomorrow, but not a to-do's own: that to-do is here already.
for _, r in ipairs(reminders.list()) do
  if r.at >= midnight(2) then break end
  if not shownTodos[r.text .. "\n" .. r.at] then
    changesAt(r.at)
    add{ icon = "alarm", title = r.text, text = "Reminder, " .. day(r.at) .. " " .. fmt.clock(r.at) .. (r.repeats and ", " .. r.repeats or "") }
    break
  end
end
for _, card in ipairs(todoCards) do add(card) end

-- The newest unread headlines. A link that breaks a rule is an error, so one that isn't a web link, or
-- any while the internet switch is off, gives no button.
local online = allowed("internet")
for _, item in ipairs(feeds.unread(2)) do
  local link = (item.link or ""):match("^%s*(.-)%s*$")
  if not online or #link > 2000 or not link:lower():match("^https?://%S+$") then link = nil end
  add{
    icon = "rss_feed", title = item.title ~= "" and item.title or "(no title)",
    text = item.feed .. (item.time and ", " .. fmt.ago(item.time) or ""),
    button = link and { icon = "open_in_new", tap = { url = link, label = "Open the article" } } or nil,
  }
end

local nothing = #cards == 0
-- With every list switched off there is nothing to read: that is no free day.
local off = not (allowed("calendar") or allowed("reminders") or allowed("todos") or allowed("feeds"))
if off then add{ icon = "lock", title = "Your day needs your lists", text = "Turn on at least one on this plugin's sheet" }
elseif nothing then add{ icon = "sunny", title = "Nothing planned", text = fmt.day(now) } end

-- Its widget. For an hour after a to-do was marked as done, a long-press shows Undo. At midnight
-- "today" is another day.
if widget then
  changesAt(midnight(1))
  local undo = lastDone and now - tonumber(lastAt) < 3600
  widget.show{
    title = "Your day", icon = "today",
    items = cards,
    staleAfter = stale,
    menu = undo and { { label = "Undo mark as done", args = "undo" } } or nil,
  }
end

-- Typed, it logs the same list. A run for the widgets page or for a tap logs nothing.
if started == nil then
  if off then return log(cards[1].title, cards[1].text) end
  if nothing then return log("Nothing planned") end
  local rows = {}
  for i, card in ipairs(cards) do rows[i] = { card.title, card.text } end
  log("Your day", fmt.table(rows))
end
