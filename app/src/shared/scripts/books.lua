-- books.lua — the books you finished this year, against a goal, and how far ahead of or behind the pace you are. No network.
-- @command
-- @desc Books finished this year against a goal, with the pace: a widget. books [add|undo|<n>] [<card>]
-- @usage [add|undo|<n>] [<card>]
-- @title Books this year
-- @icon book
-- @author Kolahal
-- @version 1.1
-- @widget progress 2x2
-- @option goal 24 How many books to finish this year; 0 for no goal
-- @tags books, reading, goal
-- @requires 0.5.39
--
-- Usage:
--   books                       this year's count, the pace and last year's count
--   books add                   add a book you finished
--   books undo                  take one back
--   books 12                    set this year's count to 12
--   books undo 2                take one back from card 2 (books 2 in widgets ls)
--
-- Its widget, once you placed it on the widgets page, shows the books you finished this year as a
-- ring toward your goal ("21/24"), and under it how far you are from the pace that reaches the
-- goal on 31 December: "1 ahead of pace", "2 behind" or "On pace". Ahead or on pace, the widget is
-- in the theme's good color; behind, in the warning color. A tap on it adds a book. A long-press on
-- it offers Take a book back, as books undo does, so a tap by mistake is easy to fix. A new year starts again at 0 by itself, and books
-- shows last year's count.
--
-- Its goal option is the number of books for the year (24); with 0 the widget shows the count
-- alone. Each widget keeps its own count, so a second one, with a goal of its own, counts for
-- another reader. Typed words change the first card's count. A card's number after them, the one
-- widgets ls shows after its name (books 2), changes that card's count instead, as in books undo 2
-- or books 12 2; the card shows it within 15 minutes. It needs no access.

-- What started this run: a tap ("action"), the widgets page ("widget"), or you (nil).
local started = event and event.name

local word = (args or {})[1]
local set = word and word:match("^%d+$") and tonumber(word)
-- A card's number after the words: 2 for the card that widgets ls calls books 2, 1 for the first card.
local cardWord = (args or {})[2]
local card = cardWord and #cardWord <= 8 and cardWord:match("^%d+$") and tonumber(cardWord)
if (word ~= nil and word ~= "add" and word ~= "undo" and not set)
  or (cardWord ~= nil and not (card and card >= 1)) or (args or {})[3] ~= nil then
  return log(fmt.color("muted", "Usage: books [add|undo|<n>] [<card>]"))
end
if set and set > 9999 then
  return log("A count can be 9999 at most")
end

local now = os.date("*t")
local year = now.year

-- Each widget of this script keeps its own count: event.instance is "2", "3"… in a run for a
-- second or later widget, and nil for the first one and for a run you start. A card's number
-- typed after the words picks that card's count instead.
local own = (event and event.instance) or ""
local slot = own
if card then slot = card == 1 and "" or tostring(card) end
-- Another card's count than the one this run fills: this run can't show it on that card, and
-- that card's goal is its own option, which this run doesn't read.
local other = slot ~= own

-- The count is kept as "2026=21": the year it is for, and the books. Last year's is kept the same
-- way, once a new year has started.
local function read(key)
  local y, n = (store.get(key .. slot) or ""):match("^(%d+)=(%d+)$")
  return tonumber(y), tonumber(n)
end
local keptYear, count = read("count")
local lastYear, last = read("last")

-- A new year starts at 0. The old count is kept as last year's when it is for the year just
-- before; a count from an older year means no book was added last year, so none is shown. A count
-- for a later year (the clock was set back) is kept as it is, rather than lost.
if keptYear and keptYear < year then
  if keptYear == year - 1 then
    lastYear, last = keptYear, count
    store.set("last" .. slot, lastYear .. "=" .. last)
  end
  count = nil
  store.set("count" .. slot, nil)
end
if lastYear and lastYear ~= year - 1 then
  lastYear, last = nil, nil
  store.set("last" .. slot, nil)
end
count = count or 0

local changed = false
if word == "add" then
  count, changed = count + 1, true
elseif word == "undo" and count > 0 then
  count, changed = count - 1, true
elseif set then
  count, changed = set, true
end
if changed then store.set("count" .. slot, count > 0 and (year .. "=" .. count) or nil) end

-- The goal from its option: 24 by default; 0, nothing or a word is no goal. For another card's
-- count it is left out: that card's goal may be its own.
local goal = math.floor(tonumber(((options.goal or ""):gsub("%s", ""))) or 0)
if goal <= 0 or other then goal = nil end

-- The pace: the share of the goal that the days gone by this year, today included, ask for.
-- Rounded to whole books: 21 read where 22.2 are due is "1 behind".
local function isLeap(y) return (y % 4 == 0 and y % 100 ~= 0) or y % 400 == 0 end
local yearDays = isLeap(year) and 366 or 365
local pace, ahead = nil, 0
if goal then
  ahead = math.floor(count - goal * now.yday / yearDays + 0.5)
  if count >= goal then
    pace = "Goal reached"
  elseif ahead > 0 then
    pace = ahead .. " ahead of pace"
  elseif ahead < 0 then
    pace = (-ahead) .. " behind"
  else
    pace = "On pace"
  end
end

local function books(n) return n == 1 and "1 book" or (n .. " books") end

-- Its widget: a ring toward the goal, the count and the goal in its middle, and the pace under it.
-- Before the first book of the year, it says how to start. Without a goal, the count alone, large.
-- A tap runs this script again with "add". The pace moves each day and the count starts again on
-- 1 January, so the content is old at midnight: the widgets page runs it again when it shows it.
-- It is old after 15 minutes too: a count typed for a further card (books undo 2) reaches that
-- card only when it runs again. A run for another card's count fills no card.
if widget and not other then
  local midnight = os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 })
  local tap = { args = "add", label = "Add a book" }
  -- A long-press takes the last book back, for a tap by mistake; with no book yet there is none.
  local menu = count > 0 and { { label = "Take a book back", args = "undo" } } or nil
  local staleAfter = math.max(60, math.min(900, midnight - os.time()))
  if goal then
    -- Before the first book, no color: the widget says how to start, not how far behind it is.
    local color = nil
    if count > 0 then color = (count >= goal or ahead >= 0) and "good" or "warn" end
    widget.show{
      title = "Books", icon = "book",
      color = color,
      shape = "cookie9",
      style = "ring",
      value = math.min(count, goal),
      max = goal,
      text = count .. "/" .. goal,
      label = count == 0 and "Tap when you finish a book" or pace,
      tap = tap,
      menu = menu,
      staleAfter = staleAfter,
    }
  else
    widget.show{
      kind = "stat", title = "Books", icon = "book",
      value = count,
      label = count == 0 and "Tap when you finish a book" or (count == 1 and "Book this year" or "Books this year"),
      tap = tap,
      menu = menu,
      staleAfter = staleAfter,
    }
  end
end

-- A run by hand, also books add, undo and a count typed: the count, the pace and last year's count.
-- A run for the widgets page or for a tap logs nothing.
if started == nil then
  -- Another card's count is named by its card's number: "card 2".
  local whose = other and ("card " .. (slot == "" and "1" or slot)) or nil
  local title
  if word == "add" then
    title = "Added a book" .. (whose and (" to " .. whose) or "") .. ": " .. count .. (goal and (" of " .. goal) or "")
  elseif word == "undo" then
    title = changed and ("Took a book back" .. (whose and (" from " .. whose) or "") .. ": " .. count
      .. (goal and (" of " .. goal) or "")) or ("No book this year" .. (whose and (" on " .. whose) or "") .. " to take back")
  elseif set then
    title = (whose and ("Books on " .. whose) or "Books this year") .. " set to " .. count .. (goal and (" of " .. goal) or "")
  else
    title = "Books in " .. year .. ": " .. count .. (goal and (" of " .. goal) or "")
  end
  local lines = {}
  if pace then lines[#lines + 1] = pace end
  if last then lines[#lines + 1] = "Last year: " .. books(last) end
  if count == 0 and word == nil then lines[#lines + 1] = "'books add' adds one" end
  log(title, #lines > 0 and table.concat(lines, "\n") or nil,
    (count == 0 and word == nil) and { copy = "books add" } or nil)
end
