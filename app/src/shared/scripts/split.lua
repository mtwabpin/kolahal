-- split.lua: splits a bill, and settles a trip where several people paid: who pays whom. No network.
-- @command
-- @desc Splits a bill, with a tip if you like, and settles a trip where several people paid: who pays whom, in the fewest payments. split [<amount> <people> [<percent>%]|list|<trip>]
-- @usage [<amount> <people> [<percent>%]|list|<trip>|share <trip>]
-- @title Split a bill
-- @icon payments
-- @author Kolahal
-- @version 1.0
-- @page list
-- @uses clipboard
-- @option currency $ The sign before each amount, such as $, € or £
-- @option decimals 2|0|3 Digits after the point: 0 for yen, 3 for dinars
-- @tags split, bill, tip, trip, expenses, friends, settle, money
-- @requires 1.16.0
--
-- Usage:
--   split 1840 4           what each of 4 people pays
--   split 1840 4 10%       with 10% added, such as a tip
--   gui split              a page of your trips
--   split list             the trips, in the log
--   split Goa              who pays whom for that trip, in the log
--   split share Goa        the same, and copied, to paste in a chat
--
-- An amount that doesn't divide evenly is split to the last cent: split 100 3 says 33.33 each, and
-- 1 pays 33.34. So the parts always add up to the bill.
--
-- On the page, New trip takes a name and the people. A tap on a trip opens it. Add notes what someone
-- paid: what for, how much, who paid, the day, and who it was for. Leave that empty for everyone, or
-- name some of them: Asha, Ben, or all but Chitra. The trip then lists who pays whom, in the fewest
-- payments there can be. A tap on one of these notes that it was paid, all of it or a part. People lists what each paid,
-- their share, and what they get back (+) or owe (-); its button adds a person, who shares what is
-- added from then on. A long-press on a row renames, edits or deletes, and Undo brings back what was
-- just deleted. Someone who is part of an expense can't be removed. Copy copies all of it as text, to
-- paste in a chat; with the clipboard switched off, the text is in the log.
--
-- Where a share leaves a cent over, the people take turns to pay it. Up to 12 people a trip. Nothing
-- is fetched and nothing is paid: it is a notebook, kept in its own database.

local MAX_PEOPLE, MAX_TRIPS, MAX_COSTS = 12, 60, 500
local NAME_MAX, TRIP_MAX, WHAT_MAX, AMOUNT_MAX = 24, 40, 60, 1000000000
-- A page's list keeps 60 rows. A page is at most 64 KB as Kolahal keeps it, with each card as text in a
-- text: one that comes near that shows fewer.
local ROWS, PAGE_BYTES = 60, 58000
-- What was deleted can be brought back for a day, then it is gone.
local KEEP = 86400

local started = event and event.name
local values = event and event.values
local onPage = started == "page"
local tapped = onPage or started == "action"

local today = os.date("%Y-%m-%d")

local function trim(s) return ((s or ""):gsub("^%s+", ""):gsub("%s+$", "")) end
local function oneLine(s) return trim((tostring(s or ""):gsub("%s+", " "))) end
local sign = trim(options.currency)

-- [s] cut to [n] characters, never in the middle of a letter.
local function cut(s, n)
  if (utf8.len(s) or #s) <= n then return s end
  local at = utf8.offset(s, n + 1)
  if not utf8.len(s) or not at then at = n + 1 end
  return s:sub(1, at - 1)
end

local function plural(n, one, many) return n .. " " .. (n == 1 and one or many) end

-- ---- amounts ----------------------------------------------------------------------------------------------

-- Every amount is a whole number of thousandths, so sums are exact, whatever the decimals option says.
-- STEP is the smallest amount that can be paid: a cent is 10 thousandths.
local PLACES = tonumber(options.decimals) or 2
local STEP = PLACES == 0 and 1000 or PLACES == 3 and 1 or 10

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

-- [total] in [n] parts that add up to it: each is [base], and [extra] of them pay one [step] more.
-- An amount noted with more decimals than the option has now is split to its own last digit.
local function parts(total, n)
  local step = STEP
  if total % step ~= 0 then step = total % 10 == 0 and 10 or 1 end
  local units = total // step
  return units // n * step, units % n, step
end

-- ---- its database -----------------------------------------------------------------------------------------

-- trip, person (of a trip), cost (what someone paid) and share (who a cost was for). A cost with
-- back = 1 is a payment from one person to another. gone is when a row was deleted, 0 while it is there.
if db.query("PRAGMA user_version")[1].user_version == 0 then
  db.transaction(function()
    db.exec("CREATE TABLE IF NOT EXISTS trip (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, gone INTEGER NOT NULL DEFAULT 0)")
    db.exec("CREATE TABLE IF NOT EXISTS person (id INTEGER PRIMARY KEY AUTOINCREMENT, trip INTEGER NOT NULL, name TEXT NOT NULL, gone INTEGER NOT NULL DEFAULT 0)")
    db.exec("CREATE TABLE IF NOT EXISTS cost (id INTEGER PRIMARY KEY AUTOINCREMENT, trip INTEGER NOT NULL, payer INTEGER NOT NULL, what TEXT NOT NULL, "
      .. "amount INTEGER NOT NULL, day TEXT NOT NULL, back INTEGER NOT NULL DEFAULT 0, gone INTEGER NOT NULL DEFAULT 0)")
    db.exec("CREATE TABLE IF NOT EXISTS share (cost INTEGER NOT NULL, person INTEGER NOT NULL, PRIMARY KEY (cost, person))")
    db.exec("CREATE INDEX IF NOT EXISTS cost_trip ON cost (trip)")
    db.exec("PRAGMA user_version = 1")
  end)
end

-- Deletes for good what was deleted over a day ago, before anything else is.
local function purge()
  local old = os.time() - KEEP
  db.transaction(function()
    db.exec("DELETE FROM trip WHERE gone > 0 AND gone < ?", { old })
    db.exec("DELETE FROM cost WHERE (gone > 0 AND gone < ?) OR trip NOT IN (SELECT id FROM trip)", { old })
    db.exec("DELETE FROM person WHERE ((gone > 0 AND gone < ?) AND id NOT IN (SELECT payer FROM cost) AND id NOT IN "
      .. "(SELECT person FROM share WHERE cost IN (SELECT id FROM cost))) OR trip NOT IN (SELECT id FROM trip)", { old })
    db.exec("DELETE FROM share WHERE cost NOT IN (SELECT id FROM cost)")
  end)
end

local function key(name) return (oneLine(name):lower()) end

local function trips() return db.query("SELECT id, name FROM trip WHERE gone = 0 ORDER BY id DESC") end
local function tripOf(id)
  id = math.tointeger(tonumber(id))
  return id and db.query("SELECT id, name FROM trip WHERE id = ? AND gone = 0", { id })[1]
end
local function tripNamed(name)
  for _, t in ipairs(trips()) do if key(t.name) == key(name) then return t end end
end

-- Who pays whom so that everyone is even, in the fewest payments there can be. [people] each have a
-- balance, above 0 for those who get money back; all together they are 0. A group of k people whose
-- balances add up to 0 settles in k - 1 payments, so the most such groups make the fewest payments.
-- With at most 12 people, every set of them can be tried.
local function settle(people)
  local who = {}
  for _, p in ipairs(people) do if p.balance ~= 0 then who[#who + 1] = p end end
  local full = (1 << #who) - 1
  local sum, groups, last = { [0] = 0 }, { [0] = 0 }, {}
  for set = 1, full do
    local most
    for i = 1, #who do
      local bit = 1 << (i - 1)
      if set & bit ~= 0 then
        local rest = set ~ bit
        sum[set] = sum[rest] + who[i].balance
        if not most or groups[rest] > most then most, last[set] = groups[rest], i end
      end
    end
    groups[set] = most + (sum[set] == 0 and 1 or 0)
  end
  -- Back from the full set: each time the rest adds up to 0, a new group starts.
  local payments, set = {}, full
  while set > 0 do
    local left = {}
    repeat
      local i = last[set]
      left[#left + 1] = { id = who[i].id, balance = who[i].balance }
      set = set ~ (1 << (i - 1))
    until sum[set] == 0
    while true do
      local low, high = left[1], left[1]
      for _, p in ipairs(left) do
        if p.balance < low.balance then low = p end
        if p.balance > high.balance then high = p end
      end
      local n = math.min(-low.balance, high.balance)
      if n <= 0 then break end
      payments[#payments + 1] = { from = low.id, to = high.id, amount = n }
      low.balance, high.balance = low.balance + n, high.balance - n
    end
  end
  table.sort(payments, function(a, b)
    if a.amount ~= b.amount then return a.amount > b.amount end
    return a.from < b.from or a.from == b.from and a.to < b.to
  end)
  return payments
end

-- A trip in full: its people with what each paid, their share and their balance, its costs, the newest
-- first, and the total.
local function load(trip)
  local t = { id = trip.id, name = trip.name, people = {}, all = {}, costs = {}, total = 0 }
  for _, p in ipairs(db.query("SELECT id, name, gone FROM person WHERE trip = ? ORDER BY id", { trip.id })) do
    p.paid, p.share, p.gave, p.got, p.used, p.balance = 0, 0, 0, 0, 0, 0
    t.all[p.id] = p
    if p.gone == 0 then t.people[#t.people + 1] = p end
  end
  local byCost = {}
  for _, c in ipairs(db.query("SELECT id, payer, what, amount, day, back FROM cost WHERE trip = ? AND gone = 0 ORDER BY day DESC, id DESC", { trip.id })) do
    c.people = {}
    byCost[c.id] = c
    t.costs[#t.costs + 1] = c
  end
  for _, s in ipairs(db.query("SELECT share.cost, share.person FROM share JOIN cost ON cost.id = share.cost "
      .. "WHERE cost.trip = ? AND cost.gone = 0 ORDER BY share.cost, share.person", { trip.id })) do
    local c = byCost[s.cost]
    if c and t.all[s.person] then c.people[#c.people + 1] = s.person end
  end
  for _, c in ipairs(t.costs) do
    local payer = t.all[c.payer]
    payer.used, payer.balance = payer.used + 1, payer.balance + c.amount
    if c.back == 1 then payer.gave = payer.gave + c.amount else payer.paid, t.total = payer.paid + c.amount, t.total + c.amount end
    local base, extra, step = parts(c.amount, #c.people)
    for i, id in ipairs(c.people) do
      -- The cents left over start at another person for each cost, so nobody pays them each time.
      local n = base + ((i + c.id) % #c.people < extra and step or 0)
      local p = t.all[id]
      p.used, p.balance = p.used + 1, p.balance - n
      if c.back == 1 then p.got = p.got + n else p.share = p.share + n end
    end
  end
  return t
end

local function even(t)
  for _, p in ipairs(t.people) do if p.balance ~= 0 then return false end end
  return true
end

-- ---- the texts --------------------------------------------------------------------------------------------

local function timeOf(date)
  local y, m, d = tostring(date):match("^(%d%d%d%d)-(%d%d)-(%d%d)$")
  if not y then return nil end
  return os.time({ year = tonumber(y), month = tonumber(m), day = tonumber(d), hour = 12 })
end
local function dayOf(date) return fmt.day(timeOf(date) or os.time()) end

-- "Paid $900, share $480, got back $300".
local function personLine(p)
  return "Paid " .. money(p.paid) .. ", share " .. money(p.share)
    .. (p.gave > 0 and (", gave " .. money(p.gave)) or "") .. (p.got > 0 and (", got back " .. money(p.got)) or "")
end

-- A trip as text for a chat, without its first line, its name.
local function textOf(t)
  local lines = {}
  if #t.costs == 0 then return "Nothing paid yet" end
  for _, p in ipairs(settle(t.people)) do
    lines[#lines + 1] = t.all[p.from].name .. " pays " .. t.all[p.to].name .. " " .. money(p.amount)
  end
  if #lines == 0 then lines[1] = "Everyone is even" end
  lines[#lines + 1] = ""
  for _, p in ipairs(t.people) do lines[#lines + 1] = p.name .. ": " .. personLine(p):gsub("^Paid", "paid") end
  return table.concat(lines, "\n")
end
local function headOf(t) return t.name .. ", " .. money(t.total) .. " in all" end

-- ---- the forms --------------------------------------------------------------------------------------------

local unit = sign ~= "" and (utf8.len(sign) or #sign) <= 8 and sign or nil

local function amountField(n)
  local places = n and math.max(PLACES, placesOf(n)) or PLACES
  local value = n and (n % 1000 == 0 and n // 1000 or n / 1000) or nil
  return {
    name = "amount", kind = "number", label = "Amount", min = places == 0 and 1 or 10 ^ -places, max = AMOUNT_MAX,
    decimals = places, unit = unit, value = value,
  }
end
local function dateField(date)
  return { name = "date", kind = "date", label = "Day", value = date or "today" }
end

local newTrip = { label = "New trip", icon = "add", args = "new", form = {
  title = "New trip", button = "Save", fields = {
    { name = "name", kind = "text", label = "Name", hint = "Goa", max = TRIP_MAX },
    { name = "people", kind = "text", label = "People, with commas", hint = "Asha, Ben, Chitra", max = 200 },
  },
} }

-- The form of a cost, a new one or [c]. "For" is empty for everyone.
local function costForm(t, c)
  local choices, names, others, has = {}, {}, {}, {}
  for _, id in ipairs(c and c.people or {}) do has[id] = true end
  for _, p in ipairs(t.people) do
    choices[#choices + 1] = { value = tostring(p.id), label = p.name }
    local list = has[p.id] and names or others
    list[#list + 1] = p.name
  end
  -- The field holds 200 characters, which is room for the smaller half of 12 names.
  local these = ""
  if c and #others > 0 then these = #names <= 6 and table.concat(names, ", ") or "all but " .. table.concat(others, ", ") end
  return { title = c and "Edit the expense" or "Add an expense", button = "Save", fields = {
    { name = "what", kind = "text", label = "What for", hint = "Dinner", max = WHAT_MAX, value = c and c.what or nil },
    amountField(c and c.amount),
    { name = "payer", kind = "choice", label = "Paid by", choices = choices, value = c and tostring(c.payer) or nil },
    { name = "people", kind = "text", label = "For, empty for all", hint = "Asha, Ben", max = 200, optional = true, value = these ~= "" and these or nil },
    dateField(c and c.day),
  } }
end

local function nameForm(title, value, max, button)
  return { title = cut(title, 40), button = button or "Rename", fields = { { name = "name", kind = "text", label = "Name", value = value, max = max } } }
end

-- ---- the pages --------------------------------------------------------------------------------------------

local function undoButton(args) return { label = "Undo", icon = "undo", args = "undo " .. args } end

-- [undo]: the words that bring back what was just deleted.
local function tripsPage(undo)
  local rows = {}
  for i, trip in ipairs(trips()) do
    if i > MAX_TRIPS then break end
    local t = load(trip)
    rows[i] = {
      title = t.name, trailing = money(t.total),
      detail = plural(#t.people, "person", "people") .. ", " .. (#t.costs == 0 and "nothing paid yet" or even(t) and "everyone is even" or "not settled"),
      tap = { args = "trip " .. t.id, page = "plugin", label = "Open" },
      menu = {
        { label = "Rename", args = "retitle " .. t.id, form = nameForm("Rename " .. t.name, t.name, TRIP_MAX) },
        { label = "Delete", args = "rmtrip " .. t.id, danger = true, form = { title = cut("Delete " .. t.name, 39) .. "?", button = "Delete" } },
      },
    }
  end
  return {
    title = "Trips", subtitle = "Who paid, and who owes whom",
    cards = { {
      kind = "list", items = rows,
      empty = "No trips yet. Tap New trip to add one",
      emptyDetail = "For one bill, type split 1840 4 at the prompt",
    } },
    buttons = { newTrip, undo and undoButton(undo) or nil },
    refresh = { args = "list" },
  }
end

local function costRow(t, c)
  local payer = t.all[c.payer].name
  local row = { trailing = money(c.amount), menu = {} }
  if c.back == 1 then
    row.title = payer .. " paid " .. (t.all[c.people[1]] or { name = "?" }).name
    row.detail, row.color = dayOf(c.day), "good"
  else
    local names = {}
    for _, id in ipairs(c.people) do names[#names + 1] = t.all[id].name end
    row.title = c.what
    row.detail = cut(payer .. " paid for " .. (#names == #t.people and "everyone" or table.concat(names, ", ")), 90) .. ", " .. dayOf(c.day)
    row.menu[1] = { label = "Edit", args = "edit " .. t.id .. " " .. c.id, form = costForm(t, c) }
  end
  row.menu[#row.menu + 1] = { label = "Delete", args = "rmcost " .. t.id .. " " .. c.id, danger = true }
  return row
end

-- A trip: who pays whom, the people, and what was paid, from [offset] costs on. Past 60, the last row
-- opens the older ones over it.
local function tripPage(t, offset, undo)
  offset = math.max(0, math.min(math.tointeger(tonumber(offset)) or 0, math.max(0, #t.costs - 1)))
  local payments, people = {}, {}
  for i, p in ipairs(settle(t.people)) do
    payments[i] = {
      title = t.all[p.from].name .. " pays " .. t.all[p.to].name, trailing = money(p.amount),
      tap = { label = "Note that it is paid", args = "paid " .. t.id .. " " .. p.from .. " " .. p.to, form = {
        title = cut(t.all[p.from].name .. " paid " .. t.all[p.to].name, 40), button = "Paid", fields = { amountField(p.amount), dateField() },
      } },
    }
  end
  for i, p in ipairs(t.people) do
    local menu = { { label = "Rename", args = "name " .. t.id .. " " .. p.id, form = nameForm("Rename " .. p.name, p.name, NAME_MAX) } }
    if p.used == 0 and #t.people > 2 then menu[2] = { label = "Remove", args = "rmperson " .. t.id .. " " .. p.id, danger = true } end
    people[i] = {
      title = p.name, detail = personLine(p), menu = menu,
      trailing = p.balance == 0 and "Even" or p.balance > 0 and fmt.color("good", "+" .. money(p.balance)) or fmt.color("warn", money(p.balance)),
    }
  end
  local function build(n)
    local rows = {}
    for i = offset + 1, math.min(#t.costs, offset + n) do rows[#rows + 1] = costRow(t, t.costs[i]) end
    local to = offset + #rows
    if to < #t.costs then
      rows[#rows + 1] = {
        title = "Older expenses", trailing = (#t.costs - to) .. " more",
        tap = { args = "trip " .. t.id .. " " .. to, page = "plugin", label = "Older expenses" },
      }
    end
    local expenses = {
      kind = "list", title = "Expenses", badge = tostring(#t.costs), items = rows, empty = "Nothing paid yet. Tap Add to note an expense",
    }
    if offset > 0 then return { title = t.name, subtitle = "Older expenses", cards = { expenses }, refresh = { args = "trip " .. t.id .. " " .. offset } } end
    local cards = {}
    if #t.costs > 0 then
      cards[1] = { kind = "list", title = "To settle", badge = #payments > 0 and tostring(#payments) or nil, items = payments, empty = "Everyone is even",
        footer = #payments > 0 and "Tap one once it is paid" or nil }
    end
    cards[#cards + 1] = {
      kind = "list", title = "People", badge = tostring(#t.people), items = people,
      button = #t.people < MAX_PEOPLE and { icon = "person_add", tap = {
        label = "Add a person", args = "person " .. t.id, form = nameForm("Add a person", nil, NAME_MAX, "Add"),
      } } or nil,
    }
    cards[#cards + 1] = expenses
    local buttons = { { label = "Add", icon = "add", args = "cost " .. t.id, form = costForm(t) } }
    if undo then buttons[2] = undoButton(undo) end
    if #t.costs > 0 then buttons[#buttons + 1] = { label = "Copy", icon = "content_copy", args = "copy " .. t.id } end
    return {
      title = t.name, subtitle = plural(#t.people, "person", "people") .. ", " .. money(t.total) .. " in all",
      cards = cards, buttons = buttons, refresh = { args = "trip " .. t.id },
    }
  end
  local n = #t.costs - offset > ROWS and ROWS - 1 or ROWS
  local desc = build(n)
  while #json.encode(json.encode(desc)) > PAGE_BYTES and n > 10 do
    n = n - 10
    desc = build(n)
  end
  return desc
end

-- ---- the log ----------------------------------------------------------------------------------------------

local function logTrips()
  local rows = { { "Trip", "In all", "" } }
  for i, trip in ipairs(trips()) do
    if i > 49 then break end
    local t = load(trip)
    rows[#rows + 1] = { t.name, money(t.total), #t.costs > 0 and (even(t) and "even" or "not settled") or "" }
  end
  if #rows == 1 then return log("No trips yet", "gui split adds one\nFor one bill: split 1840 4", { copy = "gui split" }) end
  return log("Trips", fmt.table(rows, { header = true, align = "lrl" }))
end

local function logTrip(t) return log(headOf(t), textOf(t), { copy = headOf(t) .. "\n\n" .. textOf(t) }) end

local function usage()
  return log("Usage: split [<word> …]", "<amount> <people> [<percent>%]\nSuch as split 1840 4 10%\nlist, share <trip>, or the name of a trip")
end

-- ---- one bill ---------------------------------------------------------------------------------------------

local function oneBill(total)
  local n = tostring(args[2]):match("^%d+$") and math.tointeger(tonumber(args[2]))
  if not n or n < 1 or n > 1000 then return log("Not a number of people: " .. (args[2] or "?"), "From 1 to 1000, such as split 1840 4") end
  local bill, body = total, money(total)
  if args[3] then
    local a, b = args[3]:match("^(%d+)[%.,]?(%d?%d?)%%?$")
    -- In hundredths of a percent.
    local rate = a and #a <= 4 and math.tointeger(tonumber(a) * 100 + tonumber((b .. "00"):sub(1, 2)))
    if not rate or rate > 100000 then return log("Not a percentage: " .. args[3], "Such as split 1840 4 10%") end
    -- Rounded to the nearest cent, a half up.
    local added = (total * rate + 5000 * STEP) // (10000 * STEP) * STEP
    bill = total + added
    body = body .. " and " .. a .. (b ~= "" and "." .. b or "") .. "% (" .. money(added) .. ") is " .. money(bill)
  end
  local base, extra, step = parts(bill, n)
  local title = money(base) .. " each"
  if extra > 0 then
    title = title .. ", and " .. extra .. (extra == 1 and " pays " or " pay ") .. money(base + step)
  end
  body = body .. ", for " .. plural(n, "person", "people")
  return log(title, body, { copy = body .. ": " .. title })
end

-- ---- changes ----------------------------------------------------------------------------------------------

-- After a change: the page with it, or the log where no page is open.
local function shown(desc, line)
  if page.show(desc) then return end
  return log(line)
end

-- The names in [text], split at commas, or nil after form.error. Each once.
local function names(text)
  local out, seen = {}, {}
  for part in (text or ""):gmatch("[^,;\n]+") do
    local name = cut(oneLine(part), NAME_MAX)
    if name ~= "" then
      if seen[key(name)] then return nil, form.error(name .. " is there twice", "people") end
      seen[key(name)] = true
      out[#out + 1] = name
    end
  end
  return out
end

-- A cost's form: what it says, or nil after form.error.
local function costFrom(t)
  local c = { what = cut(oneLine(values.what), WHAT_MAX), day = values.date, people = {} }
  local n = tonumber(values.amount)
  c.amount = n and math.tointeger(math.floor(n * 1000 + 0.5))
  if c.what == "" then return nil, form.error("Required", "what") end
  if not c.amount or c.amount < 1 or c.amount > AMOUNT_MAX * 1000 then return nil, form.error("Not an amount", "amount") end
  if not timeOf(c.day) then return nil, form.error("Not a day", "date") end
  local byKey = {}
  for _, p in ipairs(t.people) do
    byKey[key(p.name)] = p.id
    if tostring(p.id) == tostring(values.payer) then c.payer = p.id end
  end
  if not c.payer then return nil, form.error("No longer in this trip", "payer") end
  local typed = trim(values.people)
  if typed == "" or (key(typed) == "everyone" or key(typed) == "all") and not byKey[key(typed)] then
    for i, p in ipairs(t.people) do c.people[i] = p.id end
    return c
  end
  local but = typed:match("^[Aa]ll but%s+(.+)$") or typed:match("^[Ee]veryone but%s+(.+)$")
  local list = names(but or typed)
  if not list then return nil end
  local named = {}
  for i, name in ipairs(list) do
    local id = byKey[key(name)]
    if not id then return nil, form.error("Nobody called " .. name, "people") end
    named[id] = true
    if not but then c.people[i] = id end
  end
  if but then
    for _, p in ipairs(t.people) do if not named[p.id] then c.people[#c.people + 1] = p.id end end
  end
  if #list == 0 or #c.people == 0 then return nil, form.error("Names, such as " .. t.people[1].name, "people") end
  return c
end

local function saveShares(id, people)
  db.exec("DELETE FROM share WHERE cost = ?", { id })
  local rows = {}
  for i, p in ipairs(people) do rows[i] = { id, p } end
  db.batch("INSERT INTO share (cost, person) VALUES (?, ?)", rows)
end

local function addCost(t, c, back)
  db.transaction(function()
    local id = db.exec("INSERT INTO cost (trip, payer, what, amount, day, back) VALUES (?, ?, ?, ?, ?, ?)",
      { t.id, c.payer, c.what, c.amount, c.day, back and 1 or 0 }).id
    saveShares(id, c.people)
  end)
end

local word = (args[1] or ""):lower()

if tapped and word == "new" and values then
  local name = cut(oneLine(values.name), TRIP_MAX)
  if not name:match("[^%d%p%s]") then return form.error("A name with a letter, such as Goa", "name") end
  if tripNamed(name) then return form.error("Already in the list", "name") end
  if #trips() >= MAX_TRIPS then return form.error("There are " .. MAX_TRIPS .. " trips already") end
  local people = names(values.people)
  if not people then return end
  if #people < 2 then return form.error("At least 2 names, with a comma between them", "people") end
  if #people > MAX_PEOPLE then return form.error("At most " .. MAX_PEOPLE .. " people", "people") end
  db.transaction(function()
    local id = db.exec("INSERT INTO trip (name) VALUES (?)", { name }).id
    local rows = {}
    for i, p in ipairs(people) do rows[i] = { id, p } end
    db.batch("INSERT INTO person (trip, name) VALUES (?, ?)", rows)
  end)
  return shown(tripsPage(), "Added " .. name)
end

if tapped and word == "undo" then
  local what, id = args[2], math.tointeger(tonumber(args[3]))
  local row
  if what == "trip" then
    row = db.query("SELECT id, name FROM trip WHERE id = ?", { id })[1]
    if row and tripNamed(row.name) == nil then db.exec("UPDATE trip SET gone = 0 WHERE id = ?", { id }) end
    return shown(tripsPage(), row and ("Brought back " .. row.name) or "Nothing to bring back")
  end
  if what == "cost" then
    row = db.query("SELECT trip FROM cost WHERE id = ?", { id })[1]
    db.transaction(function()
      db.exec("UPDATE cost SET gone = 0 WHERE id = ?", { id })
      -- The people it was for come back with it, had they been removed since.
      db.exec("UPDATE person SET gone = 0 WHERE id IN (SELECT payer FROM cost WHERE id = ?) OR id IN (SELECT person FROM share WHERE cost = ?)", { id, id })
    end)
  elseif what == "person" then
    row = db.query("SELECT trip, name FROM person WHERE id = ?", { id })[1]
    local t = row and tripOf(row.trip)
    local free = t ~= nil
    for _, p in ipairs(t and load(t).people or {}) do if key(p.name) == key(row.name) then free = false end end
    if free then db.exec("UPDATE person SET gone = 0 WHERE id = ?", { id }) end
  end
  local trip = row and tripOf(row.trip)
  if not trip then return shown(tripsPage(), "Nothing to bring back") end
  return shown(tripPage(load(trip)), "Brought back")
end

-- The other words of its taps, each with a trip's number.
local TAPS = { trip = true, cost = true, edit = true, paid = true, rmcost = true, person = true, name = true, rmperson = true, retitle = true, rmtrip = true, copy = true }
if tapped and TAPS[word] then
  local trip = tripOf(args[2])
  if not trip then
    if values then return form.error("This trip was deleted") end
    return shown(tripsPage(), "This trip was deleted")
  end
  local t = load(trip)
  local id = math.tointeger(tonumber(args[3]))
  local function again(line, undo) return shown(tripPage(load(tripOf(trip.id)), 0, undo), line) end

  if word == "trip" then return shown(tripPage(t, args[3]), headOf(t)) end

  if word == "copy" then
    clipboard.set(headOf(t) .. "\n\n" .. textOf(t))
    -- The line is in the log on home too: with the text copied, it needs no more than the name.
    if allowed("clipboard") then return log("Copied " .. t.name) end
    return logTrip(t)
  end

  if word == "cost" and values then
    if #t.costs >= MAX_COSTS then return form.error("There are " .. MAX_COSTS .. " expenses already") end
    local c = costFrom(t)
    if not c then return end
    addCost(t, c)
    return again("Added " .. c.what)
  end

  if word == "edit" and values then
    local c = costFrom(t)
    if not c then return end
    local changed
    db.transaction(function()
      changed = db.exec("UPDATE cost SET payer = ?, what = ?, amount = ?, day = ? WHERE id = ? AND trip = ? AND gone = 0",
        { c.payer, c.what, c.amount, c.day, id, t.id }).changes
      if changed > 0 then saveShares(id, c.people) end
    end)
    if changed == 0 then return form.error("This expense was deleted") end
    return again("Changed " .. c.what)
  end

  if word == "paid" and values then
    local to = math.tointeger(tonumber(args[4]))
    local n = tonumber(values.amount)
    n = n and math.tointeger(math.floor(n * 1000 + 0.5))
    if not (t.all[id] and t.all[to] and t.all[id].gone == 0 and t.all[to].gone == 0) then return form.error("No longer in this trip") end
    if not n or n < 1 or n > AMOUNT_MAX * 1000 then return form.error("Not an amount", "amount") end
    if not timeOf(values.date) then return form.error("Not a day", "date") end
    addCost(t, { payer = id, what = "", amount = n, day = values.date, people = { to } }, true)
    return again(t.all[id].name .. " paid " .. t.all[to].name .. " " .. money(n))
  end

  if word == "rmcost" and id then
    purge()
    db.exec("UPDATE cost SET gone = ? WHERE id = ? AND trip = ? AND gone = 0", { os.time(), id, t.id })
    return again("Deleted", "cost " .. id)
  end

  if (word == "person" or word == "name") and values then
    local name = cut(oneLine((tostring(values.name):gsub("[,;]", " "))), NAME_MAX)
    if name == "" then return form.error("Required", "name") end
    for _, p in ipairs(t.people) do
      if key(p.name) == key(name) and p.id ~= id then return form.error("Already in this trip", "name") end
    end
    if word == "name" then
      db.exec("UPDATE person SET name = ? WHERE id = ? AND trip = ?", { name, id, t.id })
      return again("Renamed to " .. name)
    end
    if #t.people >= MAX_PEOPLE then return form.error("At most " .. MAX_PEOPLE .. " people") end
    db.exec("INSERT INTO person (trip, name) VALUES (?, ?)", { t.id, name })
    return again("Added " .. name)
  end

  if word == "rmperson" and id then
    local p = t.all[id]
    if not p or p.gone ~= 0 or p.used > 0 or #t.people <= 2 then return again("Still part of an expense") end
    purge()
    db.exec("UPDATE person SET gone = ? WHERE id = ?", { os.time(), id })
    return again("Removed " .. p.name, "person " .. id)
  end

  if word == "retitle" and values then
    local name = cut(oneLine(values.name), TRIP_MAX)
    if not name:match("[^%d%p%s]") then return form.error("A name with a letter, such as Goa", "name") end
    local other = tripNamed(name)
    if other and other.id ~= t.id then return form.error("Already in the list", "name") end
    db.exec("UPDATE trip SET name = ? WHERE id = ?", { name, t.id })
    return shown(tripsPage(), "Renamed to " .. name)
  end

  if word == "rmtrip" and values then
    purge()
    db.exec("UPDATE trip SET gone = ? WHERE id = ?", { os.time(), t.id })
    return shown(tripsPage("trip " .. t.id), "Deleted " .. t.name)
  end
  return usage()
end

-- ---- typed ------------------------------------------------------------------------------------------------

if word == "" or word == "list" and not args[2] then
  if word == "list" and page.show(tripsPage()) then return end
  return logTrips()
end

local total = parseAmount(args[1])
if total then
  if not args[2] then return usage() end
  return oneBill(total)
end

local share = word == "share" and args[2] ~= nil
local name = share and table.concat(args, " ", 2) or table.concat(args, " ")
local trip = tripNamed(name)
if not trip then
  if args[2] and args[1]:match("%d") then return log("Not an amount: " .. args[1], "Such as split 1840 4") end
  return log("No trip called " .. name, "'split list' lists them", { copy = "split list" })
end
local t = load(trip)
if share then
  clipboard.set(headOf(t) .. "\n\n" .. textOf(t))
elseif page.show(tripPage(t)) then
  return
end
return logTrip(t)
