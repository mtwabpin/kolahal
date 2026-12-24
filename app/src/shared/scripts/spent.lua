-- spent.lua: what you spend, typed at the prompt: today, this week and this month, by kind. No network.
-- @command
-- @desc Notes what you spend: spent 250 lunch. Today, this week and this month on a card with the month by kind, a page to correct entries, and export as CSV. spent [<amount> <what for>|list|export]
-- @usage [<amount> <what for> [#<kind>] [yesterday|<date>]|list|month <month>|export [<month>|all]]
-- @title Expenses
-- @icon receipt_long
-- @author Kolahal
-- @version 1.1
-- @widget share 4x2
-- @page list
-- @uses files
-- @option currency $ The sign before each amount, such as $, € or £
-- @option decimals 2|0|3 Digits after the point: 0 for yen, 3 for dinars
-- @option week monday|sunday|saturday The first day of the week
-- @option kinds "Food, Groceries, Transport, Home, Bills, Health, Fun, Clothes, Travel, Gifts, Other" The kinds, up to 12, with commas
-- @tags expenses, spending, money, budget, diary, csv
-- @requires 1.16.0
--
-- Usage:
--   spent 250 lunch               today, with the kind Kolahal knows for lunch: Food
--   spent 12.50 bus yesterday     or a day, such as 2026-12-05
--   spent 80 cinema #fun          with the kind you say
--   spent                         today, this week and this month, and the month by kind, in the log
--   gui spent                     a page of this month
--   spent month 2026-11           another month, in the log
--   spent export                  this month as a CSV file in the folder you picked
--   spent export 2026-11          another month; spent export all is everything
--
-- The kind comes from the words: a list of common ones, and what you chose before. When you give an
-- entry another kind, the same words get that kind from then on. A line in the log has Undo, and
-- Change kind to choose another.
--
-- Its widget, once you placed it on the widgets page, shows this month in all and by kind, with today
-- under it. A tap opens the page; a long-press has Add. The page shows a month, by kind and entry
-- by entry; the button row and a swipe turn to other months. A tap on an entry corrects it, and a
-- long-press deletes it, with Undo. At the end are the exports. Past 40 entries, the last row opens the
-- older ones.
--
-- The kinds option is your own list; Other is always there. An entry keeps its kind when the list
-- changes. The CSV has a line for each entry: date, kind, what, amount.
--
-- Nothing is fetched, and there is no account and no bank: it is a notebook, kept in its own database.
-- It needs the folder you pick only for an export.

local AMOUNT_MAX, WHAT_MAX, KIND_MAX, KINDS_MAX = 1000000000, 60, 24, 12
-- A page is at most 64 KB as Kolahal keeps it, with each card as text in a text and each kind of a form
-- written twice: one that comes near that shows fewer entries.
local ROWS, PAGE_BYTES = 40, 46000
-- A deleted entry can be brought back for a day, then it is gone.
local KEEP = 86400

-- The kind of common words, where your list has that kind.
local WORDS = {
  Food = "food breakfast lunch dinner brunch snack snacks coffee tea cafe restaurant pizza burger takeaway takeout beer drinks bar ice",
  Groceries = "groceries grocery supermarket milk bread vegetables fruit eggs meat rice market",
  Transport = "transport bus train metro tram taxi cab uber fuel petrol gas diesel parking toll ticket ferry bike rickshaw auto",
  Home = "home rent furniture repair cleaning laundry plumber tools plants",
  Bills = "bills bill electricity water internet phone mobile insurance tax subscription recharge",
  Health = "health doctor dentist medicine medicines pharmacy gym glasses hospital haircut",
  Fun = "fun cinema movie movies concert game games book books museum party music sport",
  Clothes = "clothes shoes shirt trousers jacket dress socks jeans",
  Travel = "travel hotel flight flights hostel visa trip luggage",
  Gifts = "gifts gift present presents donation flowers",
}

local started = event and event.name
local values = event and event.values
local tapped = started == "page" or started == "action"

local now = os.date("*t")
local today = os.date("%Y-%m-%d")
local thisMonth = today:sub(1, 7)
local midnight = os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 })

local function trim(s) return ((s or ""):gsub("^%s+", ""):gsub("%s+$", "")) end
local function oneLine(s) return trim((tostring(s or ""):gsub("%s+", " "))) end
local function key(s) return oneLine(s):lower() end
local function plural(n, one, many) return n .. " " .. (n == 1 and one or many) end
local sign = trim(options.currency)

-- [s] cut to [n] characters, never in the middle of a letter.
local function cut(s, n)
  if (utf8.len(s) or #s) <= n then return s end
  local at = utf8.offset(s, n + 1)
  if not utf8.len(s) or not at then at = n + 1 end
  return s:sub(1, at - 1)
end

-- ---- amounts ----------------------------------------------------------------------------------------------

-- Every amount is a whole number of thousandths, so sums are exact, whatever the decimals option says.
local PLACES = tonumber(options.decimals) or 2

-- The digits after the point that [n] needs: none for a whole amount, else 2, or 3.
local function placesOf(n) return n % 1000 == 0 and 0 or n % 10 == 0 and 2 or 3 end

-- An amount as people write it: "$500", "$1,250.50".
local function money(n)
  local whole, part, places = math.abs(n) // 1000, math.abs(n) % 1000, placesOf(n)
  local s = tostring(whole):reverse():gsub("(%d%d%d)", "%1,"):reverse():gsub("^,", "")
  if places == 2 then s = s .. string.format(".%02d", part // 10) end
  if places == 3 then s = s .. string.format(".%03d", part) end
  return (n < 0 and "-" or "") .. sign .. s
end

-- Whether [w] is digits in groups split by [sep]: "1.250", "12.345.678", and "1,00,000" as in India.
local function grouped(w, sep)
  local first, rest = w:match("^([1-9]%d?%d?)(.*)$")
  if not first or not rest:match("%" .. sep .. "%d%d%d$") then return false end
  return rest:gsub("%" .. sep .. "%d%d%d?", "") == ""
end

-- "500", "$500", "1,250.50" or "12,50" in thousandths, or nil when it isn't an amount above 0 with
-- at most the decimals the currency has. A single point or comma before three digits splits the
-- thousands, but a point is a decimal one where the currency has three.
local function parseAmount(s)
  s = trim(s)
  if sign ~= "" then
    if s:sub(1, #sign) == sign then s = s:sub(#sign + 1) elseif s:sub(-#sign) == sign then s = s:sub(1, -#sign - 1) end
  end
  s = s:gsub("^[^%w%.,%-]+", "")
  if not s:match("^[%d%.,]+$") or not s:match("%d") then return nil end
  local whole, sep, part = s:match("^(.-)([%.,])(%d*)$")
  if not whole then
    whole, part = s, ""
  else
    local other = whole:match("[%.,]")
    if (not other or other == sep) and grouped(s, sep) and not (PLACES == 3 and sep == "." and not other) then
      whole, part = s:gsub("[%.,]", ""), ""
    elseif other then
      if other == sep or not grouped(whole, other) then return nil end
      whole = whole:gsub("[%.,]", "")
    end
  end
  if #part > PLACES or #whole > 10 then return nil end
  local n = (tonumber(whole == "" and "0" or whole)) * 1000 + tonumber((part .. "000"):sub(1, 3))
  n = math.tointeger(n)
  if not n or n < 1 or n > AMOUNT_MAX * 1000 then return nil end
  return n
end

-- An amount for the CSV and to type again: "1250.50", no sign and nothing between the thousands.
local function plain(n)
  local places = math.max(PLACES, placesOf(n))
  if places == 0 then return tostring(n // 1000) end
  return string.format("%d.%s", n // 1000, string.format("%03d", n % 1000):sub(1, places))
end

-- ---- days -------------------------------------------------------------------------------------------------

-- A day as "2026-12-05" at local noon, which keeps clear of the hour that a clock change adds or
-- removes; nil when it isn't a real day.
local function timeOf(date)
  local y, m, d = tostring(date):match("^(%d%d%d%d)-(%d%d)-(%d%d)$")
  if not y then return nil end
  local t = os.time({ year = tonumber(y), month = tonumber(m), day = tonumber(d), hour = 12 })
  return os.date("%Y-%m-%d", t) == date and t or nil
end
local function daysAgo(n) return os.date("%Y-%m-%d", os.time({ year = now.year, month = now.month, day = now.day - n, hour = 12 })) end
local WEEK = { sunday = 1, monday = 2, saturday = 7 }
local weekStart = daysAgo((now.wday - (WEEK[options.week] or 2)) % 7)

-- A month as "2026-12", [more] months on; nil when it isn't one.
local function monthPlus(month, more)
  local y, m = tostring(month):match("^(%d%d%d%d)-(%d%d)$")
  y, m = tonumber(y), tonumber(m)
  if not y or m < 1 or m > 12 or y < 1970 then return nil end
  local n = y * 12 + m - 1 + (more or 0)
  return string.format("%04d-%02d", n // 12, n % 12 + 1)
end
local function monthName(month, year) return os.date(year and "%B %Y" or "%B", timeOf(month .. "-01")) end

-- ---- its database -----------------------------------------------------------------------------------------

-- entry: amounts in thousandths, day as "2026-12-05", gone when it was deleted, or 0. word: the kind you
-- chose for these words.
if db.query("PRAGMA user_version")[1].user_version == 0 then
  db.transaction(function()
    -- AUTOINCREMENT: the Undo of an old line in the log never meets a newer entry with the same number.
    db.exec("CREATE TABLE IF NOT EXISTS entry (id INTEGER PRIMARY KEY AUTOINCREMENT, day TEXT NOT NULL, kind TEXT NOT NULL, what TEXT NOT NULL, "
      .. "amount INTEGER NOT NULL, gone INTEGER NOT NULL DEFAULT 0)")
    db.exec("CREATE INDEX IF NOT EXISTS entry_day ON entry (day)")
    db.exec("CREATE TABLE IF NOT EXISTS word (word TEXT PRIMARY KEY, kind TEXT NOT NULL)")
    db.exec("PRAGMA user_version = 1")
  end)
end

-- What was spent from one day to another, both counted.
local function spent(from, to)
  return db.query("SELECT coalesce(sum(amount), 0) AS n FROM entry WHERE gone = 0 AND day BETWEEN ? AND ?", { from, to })[1].n
end
-- A month: what was spent in all, how many entries, and each kind with its sum, the most first.
local function monthOf(month)
  local m = { month = month, total = 0, count = 0 }
  m.kinds = db.query("SELECT kind, sum(amount) AS n, count(*) AS c FROM entry WHERE gone = 0 AND day BETWEEN ? AND ? GROUP BY kind ORDER BY n DESC, kind",
    { month .. "-01", month .. "-31" })
  for _, k in ipairs(m.kinds) do m.total, m.count = m.total + k.n, m.count + k.c end
  return m
end
local function entryOf(id)
  id = math.tointeger(tonumber(id))
  return id and db.query("SELECT id, day, kind, what, amount FROM entry WHERE id = ? AND gone = 0", { id })[1]
end

-- ---- kinds ------------------------------------------------------------------------------------------------

local kinds = {}
do
  local seen = {}
  for part in (options.kinds or ""):gmatch("[^,;\n]+") do
    local kind = cut(oneLine(part), KIND_MAX)
    if kind ~= "" and not seen[key(kind)] and #kinds < KINDS_MAX then
      seen[key(kind)] = true
      kinds[#kinds + 1] = kind
    end
  end
  if not seen.other then kinds[math.min(#kinds + 1, KINDS_MAX)] = "Other" end
end

-- The kind of your list called [name], or that starts with it when [short]. Nil without one.
local function kindOf(name, short)
  name = key(name)
  if name == "" then return nil end
  for _, k in ipairs(kinds) do if key(k) == name then return k end end
  for _, k in ipairs(kinds) do if short and key(k):sub(1, #name) == name then return k end end
end

-- The kind for [what]: the one you chose for these words, else the first word that is a kind or a
-- common word of one, else Other.
local function guess(what)
  local chosen = db.query("SELECT kind FROM word WHERE word = ?", { key(what) })[1]
  if chosen and kindOf(chosen.kind) then return kindOf(chosen.kind) end
  for w in key(what):gmatch("[^%s%p]+") do
    if kindOf(w) then return kindOf(w) end
    for kind, list in pairs(WORDS) do
      if (" " .. list .. " "):find(" " .. w .. " ", 1, true) and kindOf(kind) then return kindOf(kind) end
    end
  end
  return kindOf("Other")
end
-- Remembers the kind you chose for [what], where the words alone would give another.
local function learn(what, kind)
  if key(what) ~= "" and guess(what) ~= kind then db.exec("INSERT OR REPLACE INTO word (word, kind) VALUES (?, ?)", { key(what), kind }) end
end

-- ---- the forms --------------------------------------------------------------------------------------------

local unit = sign ~= "" and (utf8.len(sign) or #sign) <= 8 and sign or nil

-- The kinds to choose from, with that of an entry that your list no longer has.
local function choicesWith(kind)
  local list, has = {}, kind == nil
  for i, k in ipairs(kinds) do
    list[i] = k
    if k == kind then has = true end
  end
  if not has then list[math.min(#list + 1, KINDS_MAX)] = kind end
  return list
end

-- A new entry, whose kind can be left to its words, or [e].
local function entryForm(e)
  local places = e and math.max(PLACES, placesOf(e.amount)) or PLACES
  return { title = e and "Edit the entry" or "Add an expense", button = "Save", fields = {
    {
      name = "amount", kind = "number", label = "Amount", min = places == 0 and 1 or 10 ^ -places, max = AMOUNT_MAX, decimals = places, unit = unit,
      value = e and (e.amount % 1000 == 0 and e.amount // 1000 or e.amount / 1000) or nil,
    },
    { name = "what", kind = "text", label = "What for", hint = "Lunch", max = WHAT_MAX, optional = true, value = e and e.what ~= "" and e.what or nil },
    { name = "kind", kind = "choice", label = "Kind", choices = choicesWith(e and e.kind), value = e and e.kind or nil, optional = not e or nil },
    { name = "day", kind = "date", label = "Day", value = e and e.day or "today", max = (not e or e.day <= today) and "today" or nil },
  } }
end

-- ---- the card ---------------------------------------------------------------------------------------------

-- A month's kinds as the parts of a share card: the 5 largest and the rest, or all 6.
local function shares(m)
  local items, rest = {}, 0
  for i, k in ipairs(m.kinds) do
    if i <= 5 or #m.kinds == 6 then items[i] = { label = k.kind, value = k.n / 1000, text = cut(money(k.n), 24) } else rest = rest + k.n end
  end
  if rest > 0 then items[6] = { label = "The rest", value = rest / 1000, text = cut(money(rest), 24), color = "muted" } end
  return items
end

local function addAction() return { label = "Add", args = "add", form = entryForm() } end

local function fillWidget()
  if not widget then return end
  local m = monthOf(thisMonth)
  local card = {
    title = "Expenses", icon = "receipt_long",
    tap = { args = "list", page = "plugin", label = "Open the month" },
    -- A change on another card, or typed, fills only that card or the first one. So the content is old
    -- after 15 minutes, and at midnight at the latest.
    staleAfter = math.max(60, math.min(900, midnight - os.time())),
  }
  local footer = "Today " .. money(spent(today, today))
  if m.total == 0 then
    -- Early in a month, the week can still have some of the month before.
    card.kind, card.text, card.caption = "text", "Nothing spent this month", footer
    card.button = { icon = "add", tap = addAction() }
  else
    card.items, card.value, card.label, card.footer = shares(m), money(m.total), "This month", footer
    card.menu = { addAction() }
  end
  widget.show(card)
end

-- ---- the page ---------------------------------------------------------------------------------------------

local function entryRow(e, month)
  local when = fmt.day(timeOf(e.day) or os.time())
  -- "Today" is a word inside the line after the kind, and stands alone without what it was for.
  local inside = (e.day == today or e.day == daysAgo(1)) and when:lower() or when
  return {
    title = e.what ~= "" and e.what:gsub("^%l", string.upper) or e.kind,
    detail = e.what ~= "" and e.kind .. ", " .. inside or when,
    trailing = money(e.amount),
    tap = { args = "edit " .. e.id .. " " .. month, label = "Edit", form = entryForm(e) },
    menu = { { label = "Delete", args = "rm " .. e.id .. " " .. month, danger = true } },
  }
end

-- A month from [offset] entries on, the newest first. [undo]: the entry that was just deleted.
local function monthPage(month, offset, undo)
  offset = math.max(0, math.tointeger(tonumber(offset)) or 0)
  local m = monthOf(month)
  local list = db.query("SELECT id, day, kind, what, amount FROM entry WHERE gone = 0 AND day BETWEEN ? AND ? ORDER BY day DESC, id DESC LIMIT ? OFFSET ?",
    { month .. "-01", month .. "-31", ROWS, offset })
  local first = db.query("SELECT min(day) AS day FROM entry WHERE gone = 0")[1].day
  local add = addAction()
  add.icon = "add"

  local function build(n)
    local rows = {}
    for i = 1, math.min(n, #list) do rows[i] = entryRow(list[i], month) end
    local to = offset + #rows
    if to < m.count then
      rows[#rows + 1] = {
        title = "Older entries", trailing = (m.count - to) .. " more",
        tap = { args = "month " .. month .. " " .. to, page = "plugin", label = "Older entries" },
      }
    end
    local entries = {
      kind = "list", title = "Entries", badge = m.count > 0 and tostring(m.count) or nil, items = rows,
      empty = month == thisMonth and "Nothing spent this month. Tap Add to note something" or "Nothing spent this month",
    }
    local desc = {
      title = "Expenses", subtitle = monthName(month, true) .. (offset > 0 and ", older entries" or ""),
      refresh = { args = "month " .. month .. (offset > 0 and " " .. offset or "") },
      staleAfter = math.max(60, midnight - os.time()),
    }
    if offset > 0 then
      desc.cards = { entries }
      return desc
    end
    local cards = {}
    if month == thisMonth then
      cards[1] = {
        kind = "stat", size = "4x1", icon = "receipt_long", value = money(m.total), label = "This month",
        more = { { value = money(spent(today, today)), label = "today" }, { value = money(spent(weekStart, today)), label = "this week" } },
      }
    else
      cards[1] = { kind = "stat", size = "4x1", icon = "receipt_long", value = money(m.total), label = "In all" }
    end
    if m.total > 0 then cards[#cards + 1] = { kind = "share", size = "4x2", title = "By kind", items = shares(m) } end
    cards[#cards + 1] = entries
    if first then
      local exports = { { title = "Everything", icon = "download", tap = { args = "export all", label = "Export everything" } } }
      if m.count > 0 then
        table.insert(exports, 1, { title = monthName(month, true), icon = "download", tap = { args = "export " .. month, label = "Export this month" } })
      end
      cards[#cards + 1] = { kind = "list", title = "Export as CSV", items = exports }
    end
    desc.cards, desc.buttons = cards, { add }
    if undo then
      -- With the months in it, the row holds one button: Undo takes their place this once.
      desc.buttons[2] = { label = "Undo", icon = "undo", args = "back " .. undo .. " " .. month }
    else
      if first and first:sub(1, 7) < month then
        local before = monthPlus(month, -1)
        desc.previous = { label = monthName(before), args = "month " .. before }
      end
      if month < thisMonth then
        local after = monthPlus(month, 1)
        desc.next = { label = monthName(after), args = "month " .. after }
      end
    end
    return desc
  end

  local n = ROWS
  local desc = build(n)
  while #json.encode(json.encode(desc)) > PAGE_BYTES and n > 10 do
    n = n - 10
    desc = build(n)
  end
  return desc
end

-- ---- the log ----------------------------------------------------------------------------------------------

local function logMonth(month)
  local m = monthOf(month)
  local current = month == thisMonth
  local stats = { { money(m.total), current and "this month" or "in all" } }
  if current then
    stats[2], stats[3] = { money(spent(weekStart, today)), "this week" }, { money(spent(today, today)), "today" }
  end
  if m.count == 0 and not current then return log("Nothing spent in " .. monthName(month, true)) end
  if m.count == 0 and not db.query("SELECT id FROM entry WHERE gone = 0 LIMIT 1")[1] then
    return log("Nothing spent yet", "To note something: spent 250 lunch", { copy = "spent 250 lunch" })
  end
  local bars = {}
  for i, k in ipairs(m.kinds) do bars[i] = { k.kind, k.n, money(k.n) } end
  return log("Expenses, " .. monthName(month, true), fmt.stats(stats) .. (#bars > 0 and "\n" .. fmt.bars(bars) or ""))
end

-- ---- changes ----------------------------------------------------------------------------------------------

-- After a change: the card, and the page with [month] it came from; else a line in the log.
local function after(month, undo, title, body, ctx)
  fillWidget()
  if started == "page" and page.show(monthPage(monthPlus(month) or thisMonth, 0, undo)) then return end
  if event and event.widget then return end
  return log(title, body, ctx)
end

local function add(amount, what, kind, day, month)
  local id = db.exec("INSERT INTO entry (day, kind, what, amount) VALUES (?, ?, ?, ?)", { day, kind, what, amount }).id
  local body = kind .. (day ~= today and ", " .. fmt.day(timeOf(day)) or "") .. "\nToday " .. money(spent(today, today)) .. ", this month " .. money(spent(thisMonth .. "-01", today))
  return after(month, nil, "Spent " .. money(amount) .. (what ~= "" and " on " .. what or ""), body, { actions = {
    { label = "Undo", args = "rm " .. id },
    { label = "Change kind", args = "kind " .. id, form = { title = "Kind", fields = { { name = "kind", kind = "choice", label = "Kind", choices = choicesWith(kind), value = kind } } } },
  } })
end

-- Text in a CSV: in quotes where it has a comma, a quote or a line break.
local function csv(s) return s:find('[,"\r\n]') and '"' .. s:gsub('"', '""') .. '"' or s end

local function export(month)
  local from, to = "0000-00-00", "9999-99-99"
  if month then from, to = month .. "-01", month .. "-31" end
  local lines, at, step = { "date,kind,what,amount" }, 0, 5000
  repeat
    local rows = db.query("SELECT day, kind, what, amount FROM entry WHERE gone = 0 AND day BETWEEN ? AND ? ORDER BY day, id LIMIT ? OFFSET ?", { from, to, step, at })
    for _, e in ipairs(rows) do lines[#lines + 1] = table.concat({ e.day, csv(e.kind), csv(e.what), plain(e.amount) }, ",") end
    at = at + #rows
  until #rows < step
  if at == 0 then return log(month and "Nothing spent in " .. monthName(month, true) or "Nothing spent yet") end
  local name = month and "spent-" .. month .. ".csv" or "spent.csv"
  files.write(name, table.concat(lines, "\r\n") .. "\r\n")
  return log("Saved " .. name, plural(at, "entry", "entries") .. ", in the folder you picked")
end

local function usage()
  return log("Usage: spent [<word> …]", "<amount> <what for> [#<kind>] [yesterday|<date>]\nSuch as spent 250 lunch\nlist\nmonth 2026-11\nexport [2026-11|all]")
end

-- ---- what to do -------------------------------------------------------------------------------------------

local word = (args[1] or ""):lower()

if started == "widget" then return fillWidget() end

if tapped and (word == "add" or word == "edit") and values then
  local n = tonumber(values.amount)
  local amount = n and math.tointeger(math.floor(n * 1000 + 0.5))
  if not amount or amount < 1 or amount > AMOUNT_MAX * 1000 then return form.error("Not an amount", "amount") end
  if not timeOf(values.day) then return form.error("Not a day", "day") end
  local what = cut(oneLine(values.what), WHAT_MAX)
  local kind = values.kind and cut(oneLine(values.kind), KIND_MAX) or guess(what)
  if word == "add" then
    if values.kind then learn(what, kind) end
    return add(amount, what, kind, values.day, values.day:sub(1, 7))
  end
  local e = entryOf(args[2])
  if not e then return form.error("This entry was deleted") end
  db.exec("UPDATE entry SET amount = ?, what = ?, kind = ?, day = ? WHERE id = ?", { amount, what, kind, values.day, e.id })
  if kind ~= e.kind then learn(what, kind) end
  return after(args[3], nil, "Changed " .. money(amount) .. (what ~= "" and " on " .. what or ""))
end

if tapped and word == "kind" and values then
  local e = entryOf(args[2])
  if not e then return form.error("This entry was deleted") end
  local kind = kindOf(values.kind) or e.kind
  db.exec("UPDATE entry SET kind = ? WHERE id = ?", { kind, e.id })
  learn(e.what, kind)
  return after(nil, nil, (e.what ~= "" and e.what or money(e.amount)) .. ": " .. kind)
end

if tapped and word == "rm" then
  local e = entryOf(args[2])
  if not e then return after(args[3], nil, "This entry was deleted") end
  db.exec("DELETE FROM entry WHERE gone > 0 AND gone < ?", { os.time() - KEEP })
  db.exec("UPDATE entry SET gone = ? WHERE id = ?", { os.time(), e.id })
  return after(args[3], e.id, "Deleted " .. money(e.amount) .. (e.what ~= "" and " on " .. e.what or ""), nil,
    { actions = { { label = "Undo", args = "back " .. e.id } } })
end

if tapped and word == "back" then
  db.exec("UPDATE entry SET gone = 0 WHERE id = ?", { math.tointeger(tonumber(args[2])) })
  local e = entryOf(args[2])
  return after(args[3], nil, e and "Brought back " .. money(e.amount) .. (e.what ~= "" and " on " .. e.what or "") or "Nothing to bring back")
end

if word == "" or word == "list" and not args[2] then
  fillWidget()
  if word == "list" and page.show(monthPage(thisMonth)) then return end
  return logMonth(thisMonth)
end

if word == "month" and args[2] then
  local month = monthPlus(args[2])
  if not month then return log("Not a month: " .. args[2], "Such as spent month " .. thisMonth) end
  if page.show(monthPage(month, args[3])) then return end
  return logMonth(month)
end

if word == "export" and not args[3] then
  if key(args[2]) == "all" then return export() end
  local month = monthPlus(args[2] or thisMonth)
  if not month then return log("Not a month: " .. args[2], "Such as spent export " .. thisMonth) end
  return export(month)
end

-- Typed: the amount first or last, then the words, a kind with # before it, and a day.
local words = {}
for i, w in ipairs(args) do words[i] = w end
local amount = parseAmount(words[1])
if amount then table.remove(words, 1) else
  amount = #words > 1 and parseAmount(words[#words]) or nil
  if amount then words[#words] = nil end
end
if not amount then
  if args[1]:match("%d") then return log("Not an amount: " .. args[1], "Such as spent 250 lunch") end
  return usage()
end
local kind, day
local rest = {}
for i, w in ipairs(words) do
  if w:match("^#.") then
    kind = kindOf(w:sub(2), true)
    if not kind then return log("No kind called " .. w:sub(2), "The kinds: " .. table.concat(kinds, ", ")) end
  elseif not day and (i == 1 or i == #words) and (w:lower() == "today" or w:lower() == "yesterday" or w:match("^%d%d%d%d%-%d%d%-%d%d$")) then
    day = w:lower() == "today" and today or w:lower() == "yesterday" and daysAgo(1) or w
    if not timeOf(day) or day > today then return log("Not a day up to today: " .. w, "Such as " .. today) end
  else
    rest[#rest + 1] = w
  end
end
local what = cut(oneLine(table.concat(rest, " ")), WHAT_MAX)
if kind then learn(what, kind) end
return add(amount, what, kind or guess(what), day or today)
