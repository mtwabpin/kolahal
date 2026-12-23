-- lend.lua — the money you lent to people and what they paid back: who owes you what, on a page. No network.
-- @command
-- @desc Who owes you what: the money you lent and what came back, each with its day and a remark, on a page and a widget. lend [<amount> <name>|back <amount> <name>|list|<name>]
-- @usage [list|settled|<amount> <name> [<date>] [<remark>]|back <amount> <name> [<date>] [<remark>]|<name>]
-- @title Lending
-- @icon money
-- @author Kolahal
-- @version 1.1
-- @widget list 4x2
-- @page list
-- @option currency $ The sign before each amount, such as $, € or £
-- @tags lending, loans, money, people, list
-- @requires 0.5.38
--
-- Usage:
--   lend                                     who owes you, the most first, in the log
--   lend list                                the same
--   lend settled                             those who paid back all of it
--   gui lend                                 a page of them
--   lend 500 Sam                             you lent Sam 500 today
--   lend 500 Sam train tickets               with a remark
--   lend 500 Sam 2026-12-05 train tickets    on that day
--   lend 1,250.50 "Sam Lee" deposit          a new name with a space in it goes in quotes
--   lend back 200 Sam                        Sam paid back 200 today
--   lend Sam                                 what Sam owes you, and each time you lent or were
--                                            paid back, the newest first
--
-- A name you used before is matched without capitals and spaces, and can be typed without quotes:
-- lend 50 sam lee lunch adds to Sam Lee. A new name with a space in it goes in quotes; else its
-- first word is the name and the rest the remark. The words list, settled and back come first:
-- lend list lists, whoever is called List.
--
-- What someone owes you is what you lent them less what they paid back. Paying back more than
-- they owe is refused: "More than Sam owes: $300". Someone who owes nothing is settled: they move
-- from Owing to Settled on the page, with every entry kept.
--
-- The page shows what everyone owes you in all, then the people who owe you, the most first, each
-- with how often you lent to them and when last. Lend notes a loan: a name (one you used before
-- adds to that person), the amount, the day and a remark. Settled, under the title, lists those
-- who owe nothing. A tap on a person opens their page over it: what they owe, what you lent and
-- what came back in all, and every entry, the newest first, with Lent more and Paid back. A
-- long-press on an entry edits or deletes it; a long-press on the figures at the top, or on a
-- person in the list, renames them or deletes them with their entries. Past 60 entries, the last
-- row opens the older ones.
--
-- Its widget, once you placed it on the widgets page, shows what you are owed in all, large, over
-- the people who owe you the most. Its + notes a loan, a tap on a person opens their page, and a
-- tap elsewhere opens the page. A typed command writes to the log; gui lend opens the page.
--
-- Its currency option is the sign written before each amount ($). Nothing is fetched and nothing
-- is paid: it is a notebook, kept in its own store. It needs no access.

-- At most this many people, and this many entries for one person. A person's entries are one value
-- of the store, which holds 1 MB, and an entry with a long remark takes up to about 900 bytes.
local MAX_PEOPLE = 500
local MAX_ENTRIES = 1000
-- The longest name and remark, and the largest amount.
local NAME_MAX, REMARK_MAX, AMOUNT_MAX = 40, 200, 1000000000
-- A page's list keeps 60 rows: a person's page shows their newest 59 entries and a row to the older.
local ROWS = 60
-- A page is at most 64 KB. One that comes out larger shows fewer rows, or its rows without menus.
local PAGE_BYTES = 56000
-- The newest entries a person's line in the log shows.
local LOGGED = 50

-- What started this run: the page's rows, buttons and forms ("page"), a tap on the card or a
-- button under a line ("action"), the widgets page ("widget"), or you (nil).
local started = event and event.name
local values = event and event.values
local onCard = event and event.widget

local now = os.date("*t")
local today = os.date("%Y-%m-%d", os.time({ year = now.year, month = now.month, day = now.day, hour = 12 }))
local midnight = os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 })

local function trim(s) return ((s or ""):gsub("^%s+", ""):gsub("%s+$", "")) end
local sign = trim(options.currency)

-- [s] cut to [n] characters, never in the middle of a letter. Text that isn't valid UTF-8 is
-- measured in bytes, so it is cut in bytes too: Lua can't find its letters.
local function cut(s, n)
  if (utf8.len(s) or #s) <= n then return s end
  local at = utf8.offset(s, n + 1)
  if not utf8.len(s) or not at then at = n + 1 end
  return s:sub(1, at - 1)
end

-- A whole number from what the store or a tap gives, or nil.
local function int(x)
  x = tonumber(x)
  return x and math.floor(x + 0.5) or nil
end

-- An amount in cents as people write it: "$500", "$1,250.50".
local function money(cents)
  local whole = tostring(cents // 100):reverse():gsub("(%d%d%d)", "%1,"):reverse():gsub("^,", "")
  if cents % 100 ~= 0 then whole = whole .. string.format(".%02d", cents % 100) end
  return sign .. whole
end

-- An amount in cents as a form's number field takes it: 500, or 12.5.
local function asNumber(cents) return cents % 100 == 0 and cents // 100 or cents / 100 end

-- Whether [w] is digits in groups of three after the first, split by [sep]: "1.250", "12.345.678".
-- The first group doesn't start with 0: "0.500" is half of one.
local function grouped(w, sep)
  local rest = w:match("^[1-9]%d?%d?(.*)$")
  return rest ~= nil and rest ~= "" and rest:gsub("%" .. sep .. "%d%d%d", "") == ""
end

-- "500", "$500", "1,250" or "1,250.50" in cents, and the way much of Europe writes them: "12,50",
-- "1.250" or "1.250,50". A comma before one or two last digits is a decimal comma, and then points
-- split the thousands. The currency's sign, or another sign, may come first; a point, a comma or
-- a minus sign stays: ".50" is half of one, and "-50" isn't an amount. Nil when it isn't an
-- amount above 0.
local function parseAmount(s)
  s = s or ""
  if sign ~= "" and s:sub(1, #sign) == sign then s = s:sub(#sign + 1) end
  s = s:gsub("^[^%w%.,%-]+", "")
  local whole, part = s:match("^([%d.]*),(%d%d?)$")
  if whole and (not whole:find(".", 1, true) or grouped(whole, ".")) then
    s = whole:gsub("%.", "") .. "." .. part
  elseif grouped(s, ".") then
    s = s:gsub("%.", "")
  else
    s = s:gsub(",", "")
  end
  local n = tonumber(s)
  if not n or s:match("[^%d%.]") then return nil end
  local cents = math.floor(n * 100 + 0.5)
  if cents < 1 or cents > AMOUNT_MAX * 100 then return nil end
  return cents
end

-- A day as "2026-12-05" at local noon, which keeps clear of the hour that a clock change adds or
-- removes; nil when it isn't a real day.
local function timeOf(date)
  local y, m, d = (date or ""):match("^(%d%d%d%d)-(%d%d)-(%d%d)$")
  if not y then return nil end
  y, m, d = tonumber(y), tonumber(m), tonumber(d)
  local t = os.time({ year = y, month = m, day = d, hour = 12 })
  local back = os.date("*t", t)
  if back.year ~= y or back.month ~= m or back.day ~= d then return nil end
  return t
end

-- A day as Kolahal writes days: "Today", "Yesterday", "Sat 12 Dec", with the year when it isn't
-- this one. In a sentence, today and yesterday are in small letters.
local function dayOf(date) return fmt.day(timeOf(date) or os.time()) end
local function inLine(words)
  if words == "Today" or words == "Yesterday" then return words:lower() end
  return words
end

-- A name as it is matched: without capitals and spaces, so "sam lee" finds "Sam Lee".
local function key(name) return (trim(name):lower():gsub("%s+", "")) end
local function cleanName(s) return cut((trim(s):gsub("%s+", " ")), NAME_MAX) end
-- A name has a letter: "500" or "2026-12-05" would read as an amount or a day when typed.
local function isName(s) return s:match("^[%d%p%s]*$") == nil end
local function cleanRemark(s)
  s = cut(trim((s or ""):gsub("[\r\n]+", " ")), REMARK_MAX)
  return s ~= "" and s or nil
end

local function decode(raw)
  if not raw then return nil end
  local ok, v = pcall(json.decode, raw)
  if ok and type(v) == "table" then return v end
  return nil
end

-- The people, in "people" as JSON: { next, list }. `next` is the next person's id, and each of
-- `list` is { id, name, lent, back, times, lastLent, last, count, seq }: what was lent and paid back
-- in all, in cents, how many times it was lent and the day it was last, the newest entry's day, how
-- many entries there are, and the next entry's id. So the main page and the widget read one value.
-- Each person's entries are in "p<id>", as JSON, the oldest first:
-- { id, kind ("lent" or "back"), cents, date ("2026-12-05"), remark }.
local book = decode(store.get("people")) or {}
local people = {}
local nextId = int(book.next) or 1
for _, p in ipairs(type(book.list) == "table" and book.list or {}) do
  if type(p) == "table" and int(p.id) and type(p.name) == "string" then
    people[#people + 1] = {
      id = int(p.id), name = p.name, lent = int(p.lent) or 0, back = int(p.back) or 0,
      times = int(p.times) or 0, lastLent = p.lastLent, last = p.last, count = int(p.count) or 0,
      seq = int(p.seq) or 1,
    }
    if people[#people].id >= nextId then nextId = people[#people].id + 1 end
  end
end

local function owed(p) return p.lent - p.back end

local function byId(id)
  id = int(id)
  for i, p in ipairs(people) do
    if p.id == id then return p, i end
  end
  return nil
end

local function byName(name)
  local k = key(name)
  if k == "" then return nil end
  for _, p in ipairs(people) do
    if key(p.name) == k then return p end
  end
  return nil
end

-- A person's entries, the oldest first; the same day in the order they were noted.
local function sortEntries(list)
  table.sort(list, function(a, b)
    if a.date ~= b.date then return a.date < b.date end
    return a.id < b.id
  end)
  return list
end

local function entriesOf(p)
  local list = {}
  for _, e in ipairs(decode(store.get("p" .. p.id)) or {}) do
    if type(e) == "table" and int(e.id) and int(e.cents) and (e.kind == "lent" or e.kind == "back")
        and type(e.date) == "string" then
      list[#list + 1] = {
        id = int(e.id), kind = e.kind, cents = int(e.cents), date = e.date,
        remark = type(e.remark) == "string" and e.remark ~= "" and e.remark or nil,
      }
    end
  end
  return sortEntries(list)
end

-- What [list] adds up to, as [p]'s totals.
local function sum(p, list)
  p.lent, p.back, p.times, p.lastLent, p.last, p.count = 0, 0, 0, nil, nil, #list
  for _, e in ipairs(list) do
    if e.kind == "lent" then
      p.lent, p.times, p.lastLent = p.lent + e.cents, p.times + 1, e.date
    else
      p.back = p.back + e.cents
    end
    p.last = e.date
  end
end

-- Whether a list of entries pays back more than it lends.
local function overpaid(list)
  local balance = 0
  for _, e in ipairs(list) do balance = balance + (e.kind == "lent" and e.cents or -e.cents) end
  return balance < 0
end

local function put(k, v)
  local ok, err = pcall(store.set, k, v)
  if not ok then return false, "Couldn't save: " .. tostring(err):gsub("^.-:%d+: ", "") end
  return true
end

local function saveBook() return put("people", json.encode({ next = nextId, list = people })) end

-- Keeps [p]'s entries and their totals. False and why, when the store refuses them.
local function saveEntries(p, list)
  sum(p, list)
  local ok, err = put("p" .. p.id, #list > 0 and json.encode(list) or nil)
  if not ok then return false, err end
  return saveBook()
end

-- Removes [p] and their entries. False and why, when the store refuses.
local function removePerson(p)
  local _, i = byId(p.id)
  table.remove(people, i)
  local ok, err = put("p" .. p.id, nil)
  if not ok then return false, err end
  return saveBook()
end

-- The people who owe you, the most first, with what they owe in all; and those who are settled,
-- the last to settle first.
local function split()
  local owing, settled, total = {}, {}, 0
  for _, p in ipairs(people) do
    if owed(p) > 0 then
      owing[#owing + 1] = p
      total = total + owed(p)
    else
      settled[#settled + 1] = p
    end
  end
  table.sort(owing, function(a, b)
    if owed(a) ~= owed(b) then return owed(a) > owed(b) end
    return a.name:lower() < b.name:lower()
  end)
  table.sort(settled, function(a, b)
    if (a.last or "") ~= (b.last or "") then return (a.last or "") > (b.last or "") end
    return a.name:lower() < b.name:lower()
  end)
  return owing, settled, total
end

local function plural(n, one, many) return n .. " " .. (n == 1 and one or many) end
local function often(n) return n == 1 and "once" or n == 2 and "twice" or (n .. " times") end

-- The line under a person's name, on the page and the card alike: "Lent twice, last Sat 12 Dec",
-- or "Lent $800 in all, settled today".
local function personDetail(p)
  if p.count == 0 then return "No entries" end
  if owed(p) > 0 then
    return "Lent " .. often(p.times) .. (p.lastLent and (", last " .. inLine(dayOf(p.lastLent))) or "")
  end
  return "Lent " .. money(p.lent) .. " in all, settled " .. inLine(dayOf(p.last))
end

-- "Sam owes you $300", or "Sam is settled".
local function owesLine(p)
  if owed(p) > 0 then return p.name .. " owes you " .. money(owed(p)) end
  return p.name .. " is settled"
end

-- ---- forms ------------------------------------------------------------------------------------------------

local unit = sign ~= "" and (utf8.len(sign) or #sign) <= 8 and sign or nil

local function amountField(cents)
  return {
    name = "amount", kind = "number", label = "Amount", min = 0.01, max = AMOUNT_MAX, decimals = 2, unit = unit,
    value = cents and asNumber(cents) or nil,
  }
end
local function dateField(date)
  -- A day after today (the phone's clock went back) stays editable: a value past max would be refused.
  return { name = "date", kind = "date", label = "Date", value = date or "today", max = (not date or date <= today) and "today" or nil }
end
local function remarkField(remark)
  return { name = "remark", kind = "text", label = "Remark", optional = true, max = REMARK_MAX, hint = "What it was for", value = remark }
end

local function lendForm()
  return { title = "Lend money", button = "Save", fields = {
    { name = "name", kind = "text", label = "Name", hint = "Sam", max = NAME_MAX },
    amountField(), dateField(), remarkField(),
  } }
end

-- [back] says where a change leads: "list" or "settled" (the main page's views), "log", or a
-- number, the person's page from that many entries on.
local function lentMore(p, back)
  return { label = "Lent more", args = "more " .. p.id .. " " .. back, form = {
    title = cut("Lent more to " .. p.name, 40), button = "Save", fields = { amountField(), dateField(), remarkField() },
  } }
end
local function paidBack(p, back)
  return { label = "Paid back", args = "paid " .. p.id .. " " .. back, form = {
    title = cut("Paid back by " .. p.name, 40), button = "Save", fields = { amountField(), dateField(), remarkField() },
  } }
end
local function renameAction(p, back)
  return { label = "Rename", args = "rename " .. p.id .. " " .. back, form = {
    title = cut("Rename " .. p.name, 40), button = "Rename",
    fields = { { name = "name", kind = "text", label = "Name", value = p.name, max = NAME_MAX } },
  } }
end
local function deleteAction(p, back)
  local title = "Delete " .. p.name .. " and their entries?"
  if (utf8.len(title) or #title) > 40 then title = "Delete " .. cut(p.name, 32) .. "?" end
  return { label = "Delete person", args = "forget " .. p.id .. " " .. back, danger = true,
    form = { title = title, button = "Delete" } }
end

-- ---- the widget -------------------------------------------------------------------------------------------

-- Its widget: what you are owed in all, large, over the people who owe you the most. A tap on a
-- person opens their page, a tap elsewhere the page, and + notes a loan. A row's day says "today"
-- until midnight, so the content is old then at the latest.
local function fillWidget()
  if not widget then return end
  local owing, _, total = split()
  local rows = {}
  for i = 1, math.min(12, #owing) do
    local p = owing[i]
    rows[i] = {
      title = p.name, detail = personDetail(p), trailing = money(owed(p)),
      tap = { args = "person " .. p.id, page = "plugin", label = "Open" },
    }
  end
  widget.show{
    title = "Lending", icon = "money",
    lead = #owing > 0 and { value = money(total), label = "owed to you by " .. plural(#owing, "person", "people") } or nil,
    items = rows,
    empty = "Nobody owes you. Tap + to note a loan",
    tap = { args = "list", page = "plugin", label = "Open the list" },
    button = { icon = "add", tap = { args = "add", label = "Lend", form = lendForm() } },
    -- A change on another card, or typed, fills only that card or the first one. So the content
    -- is old after 15 minutes, and at midnight at the latest: this card shows the change then.
    staleAfter = math.max(60, math.min(900, midnight - os.time())),
  }
end

-- ---- the pages --------------------------------------------------------------------------------------------

local function untilMidnight() return math.max(60, midnight - os.time()) end
local function tooLarge(p) return #json.encode(p) > PAGE_BYTES end

-- The main page: what everyone owes you in all and the people who owe, the most first; or, as the
-- Settled view, those who owe nothing. A tap on a person opens their page over this one; a
-- long-press offers Lent more, Paid back, Rename and Delete person. Lend notes a loan. A page
-- of many people that would be too large keeps the main entry and Delete person in each menu, or
-- else no menus: a person's own page has them all.
local function mainPage(settledView)
  local owing, settled, total = split()
  local back = settledView and "settled" or "list"
  local shown = settledView and settled or owing
  -- menus: 2 every entry, 1 Paid back (Lent more for one who owes nothing) and Delete person, 0 none.
  local function rows(menus)
    local out = {}
    for i = 1, math.min(ROWS, #shown) do
      local p = shown[i]
      local menu = nil
      if menus == 2 then
        menu = { lentMore(p, back) }
        if owed(p) > 0 then menu[#menu + 1] = paidBack(p, back) end
        menu[#menu + 1] = renameAction(p, back)
        menu[#menu + 1] = deleteAction(p, back)
      elseif menus == 1 then
        menu = { owed(p) > 0 and paidBack(p, back) or lentMore(p, back), deleteAction(p, back) }
      end
      out[i] = {
        title = p.name, detail = personDetail(p), trailing = owed(p) > 0 and money(owed(p)) or nil,
        tap = { args = "person " .. p.id, page = "plugin", label = "Open" }, menu = menu,
      }
    end
    return out
  end
  -- The log's table holds fewer rows than the page, so the rest are found by name.
  local more = #shown > ROWS and ("And " .. (#shown - ROWS) .. " more: type lend and a name") or nil
  local function build(menus)
    local cards
    if #people == 0 then
      cards = { { kind = "list", items = {}, empty = "Nobody yet. Tap Lend to note money you lent" } }
    elseif settledView then
      cards = { {
        kind = "list", title = "Settled", badge = tostring(#settled), items = rows(menus), footer = more,
        empty = "Nobody has paid back all of it yet",
      } }
    else
      local lentAll, backAll = 0, 0
      for _, p in ipairs(people) do lentAll, backAll = lentAll + p.lent, backAll + p.back end
      cards = {
        {
          kind = "stat", size = "4x1", icon = "money", value = money(total), label = "Owed to you in all",
          more = { { value = money(lentAll), label = "lent in all" }, { value = money(backAll), label = "paid back" } },
        },
        {
          kind = "list", title = "Owe you", badge = tostring(#owing), items = rows(menus), footer = more,
          empty = "Nobody owes you anything",
        },
      }
    end
    return {
      title = "Lending",
      cards = cards,
      views = #people > 0 and {
        { label = "Owing", args = "list", on = not settledView or nil },
        { label = "Settled", args = "settled", on = settledView or nil },
      } or nil,
      refresh = { args = back },
      staleAfter = untilMidnight(),
      buttons = { { label = "Lend", icon = "add", args = "add", form = lendForm() } },
    }
  end
  local menus = 2
  local desc = build(menus)
  while tooLarge(desc) and menus > 0 do
    menus = menus - 1
    desc = build(menus)
  end
  return desc
end

-- An entry's row: "Lent" or "Paid back", its amount at the end, and its day and remark under it.
-- A long-press edits or deletes it.
local function entryRow(p, e, back)
  local what = (e.kind == "lent" and "Lent " or "Paid back ") .. money(e.cents)
  return {
    title = e.kind == "lent" and "Lent" or "Paid back",
    detail = cut(dayOf(e.date) .. (e.remark and (", " .. e.remark) or ""), 120),
    trailing = money(e.cents),
    color = e.kind == "back" and "good" or nil,
    menu = {
      { label = "Edit", args = "edit " .. p.id .. " " .. e.id .. " " .. back, form = {
        title = "Edit the entry", button = "Save", fields = {
          { name = "kind", kind = "choice", label = "Entry", value = e.kind, choices = {
            { value = "lent", label = "Lent" }, { value = "back", label = "Paid back" },
          } },
          amountField(e.cents), dateField(e.date), remarkField(e.remark),
        },
      } },
      { label = "Delete", args = "rm " .. p.id .. " " .. e.id .. " " .. back, danger = true,
        form = { title = cut("Delete " .. what .. "?", 40), button = "Delete" } },
    },
  }
end

-- A person's page: what they owe, what you lent and what came back in all, then their entries, the
-- newest first, from [offset] entries on. Past 60, the last row opens the older ones over it.
local function personPage(p, offset)
  local list = entriesOf(p)
  local total = #list
  offset = math.max(0, math.min(int(offset) or 0, math.max(0, total - 1)))
  local function build(n)
    local rows = {}
    for i = total - offset, math.max(1, total - offset - n + 1), -1 do
      rows[#rows + 1] = entryRow(p, list[i], offset)
    end
    local to = offset + #rows
    if to < total then
      rows[#rows + 1] = {
        title = "Older entries", trailing = (total - to) .. " more",
        tap = { args = "person " .. p.id .. " " .. to, page = "plugin", label = "Older entries" },
      }
    end
    local buttons = { lentMore(p, 0) }
    if owed(p) > 0 then buttons[2] = paidBack(p, 0) end
    buttons[1].icon = "add"
    if buttons[2] then buttons[2].icon = "money" end
    return {
      title = p.name,
      subtitle = offset > 0 and "Older entries" or nil,
      cards = {
        {
          kind = "stat", size = "4x1", icon = "person", value = money(owed(p)),
          label = owed(p) > 0 and "Owes you" or "Settled",
          more = { { value = money(p.lent), label = "lent in all" }, { value = money(p.back), label = "paid back" } },
          menu = { renameAction(p, offset), deleteAction(p, offset) },
        },
        {
          kind = "list", title = "Entries", badge = tostring(total), items = rows,
          empty = "No entries. Tap Lent more to note one",
        },
      },
      refresh = { args = "person " .. p.id .. (offset > 0 and (" " .. offset) or "") },
      staleAfter = untilMidnight(),
      buttons = buttons,
    }
  end
  local n = total - offset > ROWS and ROWS - 1 or ROWS
  local desc = build(n)
  while tooLarge(desc) and n > 10 do
    n = n - 10
    desc = build(n)
  end
  return desc
end

-- ---- the log ----------------------------------------------------------------------------------------------

local function logMain(settledView)
  local owing, settled, total = split()
  if #people == 0 then
    return log("Nobody owes you yet", "To note a loan: lend 500 Sam", { copy = "lend 500 Sam" })
  end
  if settledView then
    if #settled == 0 then return log("Nobody has paid back all of it yet") end
    local rows = { { "Name", "Lent", "Settled" } }
    for _, p in ipairs(settled) do
      rows[#rows + 1] = { p.name, money(p.lent), p.last and dayOf(p.last) or "" }
    end
    return log("Settled", fmt.table(rows, { header = true, align = "lrl" }))
  end
  if #owing == 0 then
    return log("Nobody owes you anything", plural(#settled, "person is", "people are") .. " settled: lend settled lists them",
      { copy = "lend settled" })
  end
  local rows = { { "Name", "Owes", "Lent", "Last lent" } }
  for _, p in ipairs(owing) do
    rows[#rows + 1] = { p.name, money(owed(p)), often(p.times), p.lastLent and dayOf(p.lastLent) or "" }
  end
  log("Owed to you", fmt.stats({ { money(total), "in all" }, { tostring(#owing), #owing == 1 and "person" or "people" } }) .. "\n" ..
    fmt.table(rows, { header = true, align = "lrrl" }))
end

-- A person's line: what they owe, and their newest entries; Lent more and Paid back under it.
local function logPerson(p)
  local list = entriesOf(p)
  local body = fmt.stats({
    { money(owed(p)), owed(p) > 0 and "owes you" or "settled" },
    { money(p.lent), "lent in all" }, { money(p.back), "paid back" },
  })
  if #list > 0 then
    local rows = { { "Day", "Entry", "Amount", "Remark" } }
    for i = #list, math.max(1, #list - LOGGED + 1), -1 do
      local e = list[i]
      rows[#rows + 1] = { dayOf(e.date), e.kind == "lent" and "Lent" or "Paid back", money(e.cents), e.remark or "" }
    end
    body = body .. "\n" .. fmt.table(rows, { header = true, align = "llrl" })
    if #list > LOGGED then body = body .. "\n" .. plural(#list - LOGGED, "older entry", "older entries") .. ": gui lend " .. p.name end
  end
  local actions = { lentMore(p, "log") }
  if owed(p) > 0 then actions[2] = paidBack(p, "log") end
  log(p.name, body, { actions = actions })
end

local function usage()
  log("Usage: lend [<word> …]",
    "<amount> <name> [<date>] [<remark>]\nSuch as lend 500 Sam train tickets\nback <amount> <name> [<date>] [<remark>]\nlist, settled, or a name")
end

-- ---- changes ----------------------------------------------------------------------------------------------

-- After a change: the page it came from, with the change on it; nothing for a tap on the card,
-- which shows it; else a line in the log. [p] is the person, if they are still there.
local function after(back, p, title, body, ctx)
  fillWidget()
  if started == "page" then
    if p and byId(p.id) and tonumber(back) then
      local shown = page.show(personPage(p, tonumber(back)))
      if shown then return end
    elseif page.show(mainPage(back == "settled")) then
      return
    end
  end
  if onCard then return end
  return log(title, body, ctx)
end

-- Notes an entry for [p] (nil: a new person called [name]). Returns the person and the entry, or
-- nil, why and the field it is about.
local function addEntry(p, name, kind, cents, date, remark)
  local list = {}
  if p then
    list = entriesOf(p)
  else
    if kind == "back" then return nil, "Nobody called " .. name, "name" end
    if not isName(name) then return nil, "A name, such as Sam", "name" end
    if #people >= MAX_PEOPLE then return nil, "There are " .. MAX_PEOPLE .. " people already" end
    p = { id = nextId, name = name, lent = 0, back = 0, times = 0, count = 0, seq = 1, new = true }
  end
  if #list >= MAX_ENTRIES then return nil, p.name .. " has " .. MAX_ENTRIES .. " entries already" end
  if kind == "back" then
    if owed(p) <= 0 then return nil, p.name .. " owes you nothing", "amount" end
    if cents > owed(p) then return nil, "More than " .. p.name .. " owes: " .. money(owed(p)), "amount" end
  end
  local e = { id = p.seq, kind = kind, cents = cents, date = date, remark = remark }
  p.seq = p.seq + 1
  list[#list + 1] = e
  sortEntries(list)
  if p.new then
    p.new = nil
    people[#people + 1] = p
    nextId = nextId + 1
  end
  local ok, err = saveEntries(p, list)
  if not ok then return nil, err end
  return p, e
end

-- An entry, noted: from a form, a tap, or typed.
local function noted(p, name, kind, cents, date, remark, back)
  local who, e, field = addEntry(p, name, kind, cents, date, remark)
  if not who then return form.error(e, field) end
  local title = kind == "lent" and ("Lent " .. money(cents) .. " to " .. who.name) or (who.name .. " paid back " .. money(cents))
  return after(back, who, title, owesLine(who), { actions = { { label = "Undo", args = "rm " .. who.id .. " " .. e.id .. " log" } } })
end

-- A form's amount, day and remark: cents, day and remark, or nil after form.error.
local function fromForm()
  local n = tonumber(values.amount)
  local cents = n and math.floor(n * 100 + 0.5)
  if not cents or cents < 1 or cents > AMOUNT_MAX * 100 then return nil, form.error("Not an amount", "amount") end
  local date = values.date
  if not timeOf(date) then return nil, form.error("Not a day", "date") end
  return cents, date, cleanRemark(values.remark)
end

-- The person that typed words name, and where the words after the name start: the most words that
-- are someone's name, else the first word (a new person's name, or one in quotes).
local function nameIn(words, from)
  for k = #words, from, -1 do
    local p = byName(table.concat(words, " ", from, k))
    if p then return p, p.name, k + 1 end
  end
  return nil, cleanName(words[from] or ""), from + 1
end

-- Typed: lend [back] <amount> <name> [<date>] [<remark>], from words[from] on.
local function typed(kind, words, from)
  local cents = parseAmount(words[from])
  if not words[from] or not words[from + 1] then return usage() end
  if not cents then return log("Not an amount: " .. words[from], "Such as lend 500 Sam") end
  local p, name, at = nameIn(words, from + 1)
  local date = today
  if words[at] and words[at]:match("^%d%d%d%d%-%d%d%-%d%d$") then
    if not timeOf(words[at]) or words[at] > today then
      return log("Not a day up to today: " .. words[at], "Such as " .. today)
    end
    date, at = words[at], at + 1
  end
  return noted(p, name, kind, cents, date, cleanRemark(table.concat(words, " ", at)), "log")
end

-- ---- what to do -------------------------------------------------------------------------------------------

local word = (args[1] or ""):lower()
-- The words its taps and forms send (person, more, paid, edit, rm, rename, forget and add) count
-- only in a tap's run, with the number of a person: typed, "lend person 2" looks for a name.
local id = started ~= nil and int(args[2]) or nil
local person = id and byId(id)
-- Where a change leads: the page's view or the person's page it came from, or the log.
local back = args[#args]
if started ~= "page" then back = "log" end

if started == "widget" then return fillWidget() end

-- list (gui lend, the card's tap) and settled (the page's view): the page where one opens. Else,
-- and with no words, the list in the log.
if word == "" or word == "list" or word == "settled" then
  fillWidget()
  if word ~= "" and page.show(mainPage(word == "settled")) then return end
  return logMain(word == "settled")
end

if word == "back" then return typed("back", args, 2) end

-- The page's Lend, and the card's +: a name you used before adds to that person.
if word == "add" and values then
  local name = cleanName(values.name)
  local cents, date, remark = fromForm()
  if not cents then return end
  return noted(byName(name), name, "lent", cents, date, remark, "list")
end

if word == "person" and id then
  fillWidget()
  if not person then
    if page.show(mainPage(false)) then return end
    return logMain(false)
  end
  if page.show(personPage(person, args[3])) then return end
  return logPerson(person)
end

-- A tap on someone who was deleted meanwhile.
if id and not person and (word == "more" or word == "paid" or word == "edit" or word == "rm" or word == "rename" or word == "forget") then
  if values then return form.error("This person was deleted") end
  return after(back, nil, "Nobody with that number", "'lend list' lists who owes you", { copy = "lend list" })
end

if (word == "more" or word == "paid") and person and values then
  local cents, date, remark = fromForm()
  if not cents then return end
  return noted(person, person.name, word == "more" and "lent" or "back", cents, date, remark, back)
end

-- Edit and Delete on an entry. Neither may leave someone having paid back more than they were lent.
-- Delete comes from its confirmation, or from Undo under a line in the log.
if (word == "edit" and values or word == "rm" and (values or started == "action")) and person and int(args[3]) then
  local list = entriesOf(person)
  local at
  for i, e in ipairs(list) do
    if e.id == int(args[3]) then at = i end
  end
  if not at then
    if values then return form.error("This entry was deleted") end
    return after(back, person, "No such entry", "'lend " .. person.name .. "' lists them")
  end
  local e = list[at]
  local before = (e.kind == "lent" and "Lent " or "Paid back ") .. money(e.cents)
  if word == "rm" then
    table.remove(list, at)
    if overpaid(list) then return form.error("Then " .. person.name .. " would have paid back more than you lent") end
    local again = "lend " .. (e.kind == "back" and "back " or "") .. string.format("%.2f", e.cents / 100) .. " \"" .. person.name .. "\" " .. e.date
      .. (e.remark and (" " .. e.remark) or "")
    local title = "Deleted: " .. before .. (e.kind == "lent" and " to " or " by ") .. person.name
    -- Undo in the log, of a loan to a new name: the name goes with its only entry. On the person's
    -- page, a person with no entries stays.
    if back == "log" and #list == 0 then
      local ok, err = removePerson(person)
      if not ok then return form.error(err) end
      return after(back, nil, title, "To note it again: " .. again, { copy = again })
    end
    local ok, err = saveEntries(person, list)
    if not ok then return form.error(err) end
    return after(back, person, title, owesLine(person) .. "\nTo note it again: " .. again, { copy = again })
  end
  local cents, date, remark = fromForm()
  if not cents then return end
  local kind = values.kind == "back" and "back" or "lent"
  local was = { kind = e.kind, cents = e.cents, date = e.date, remark = e.remark }
  e.kind, e.cents, e.date, e.remark = kind, cents, date, remark
  if overpaid(list) then
    -- What they owe without this entry: more than that can't have come back.
    local rest = person.lent - person.back + (was.kind == "back" and was.cents or 0) - (was.kind == "lent" and was.cents or 0)
    if kind == "back" and rest > 0 then
      return form.error("More than " .. person.name .. " owes: " .. money(rest), "amount")
    end
    return form.error("Then " .. person.name .. " would have paid back more than you lent", "amount")
  end
  local ok, err = saveEntries(person, sortEntries(list))
  if not ok then return form.error(err) end
  return after(back, person, "Changed: " .. before, owesLine(person))
end

if word == "rename" and person and values then
  local name = cleanName(values.name)
  if not isName(name) then return form.error("A name, such as Sam", "name") end
  local other = byName(name)
  if other and other ~= person then return form.error("Already in the list: " .. other.name, "name") end
  local was = person.name
  person.name = name
  local ok, err = saveBook()
  if not ok then return form.error(err) end
  return after(back, person, "Renamed " .. was .. " to " .. name)
end

-- Delete person, from its confirmation.
if word == "forget" and person and values then
  local ok, err = removePerson(person)
  if not ok then return form.error(err) end
  -- Their page is gone: the page shows the list in its place.
  return after(back == "settled" and "settled" or "list", nil, "Deleted " .. person.name,
    plural(person.count, "entry", "entries") .. " with them")
end

if parseAmount(args[1]) then return typed("lent", args, 1) end

-- lend <name>: that person's entries.
local p = byName(table.concat(args, " "))
if p then
  fillWidget()
  if page.show(personPage(p, 0)) then return end
  return logPerson(p)
end
if started == nil then
  return log("Nobody called " .. table.concat(args, " "), "'lend list' lists who owes you", { copy = "lend list" })
end
return usage()
