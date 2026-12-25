-- shopping.lua: a shopping list in the order of the shop, that knows what you buy often. No network.
-- @command
-- @desc A shopping list in the order of the shop: tick things off on the card, and add again what you buy often. shopping [<things, with commas>|got <thing>|rm <thing>|clear]
-- @usage [<things, with commas>|got <thing>|rm <thing>|clear|list]
-- @title Shopping list
-- @icon shopping_cart
-- @author Kolahal
-- @version 1.0
-- @widget list 4x2
-- @page list
-- @uses clipboard
-- @share text
-- @tags shopping, groceries, list, supermarket, market, food
-- @requires 1.16.0
--
-- Usage:
--   shopping                              the list, in the log
--   shopping milk, 6 eggs, 500 g flour    add things, with how much if you like
--   shopping got milk                     milk is in the basket
--   shopping rm milk                      take milk off the list
--   shopping clear                        take what is in the basket off the list
--   gui shopping                          the page
--
-- A tap on a row of the widget ticks it off, and a second tap takes that back. The + adds a thing, and a tap
-- elsewhere opens the page. The list is in the order of a shop: fruit and vegetables first, then bread, and so
-- on to the household things. Common English names find their place by themselves. For any other, pick the part
-- of the shop once, when you add it or with Edit: the plugin remembers it.
--
-- Bought before, on the page, has the things you had on the list earlier, those you buy most often first: a tap
-- puts one on the list again. What is in the basket leaves the list with Clear, or by itself the next day.
--
-- Share a text with this plugin, such as the ingredients of a recipe, and each of its lines goes on the list.
-- Copy gives the list as text, to send to someone. The clipboard access is for that alone.
--
-- Nothing is fetched. The list is kept in the plugin's own database.

local LIST_MAX, KNOWN_MAX, NAME_MAX, AMOUNT_MAX, ROWS, CARD_ROWS = 100, 300, 40, 16, 60, 12
-- A page is at most 64 KB as Kolahal keeps it, with each card as text in a text.
local PAGE_BYTES = 58000
-- An item's state: off the list (bought before), to buy, or in the basket.
local OFF, TO_BUY, BASKET = 0, 1, 2

-- The parts of a shop in the order you walk them, each with the names that belong there. A name counts when one
-- of these is its last word, or all of it: "red onions" and "sour cream" are found, "orange juice" isn't fruit.
local PARTS = {
  { id = "produce", label = "Fruit and vegetables", words = "apple banana orange lemon lime grape strawberry blueberry raspberry berry pear peach plum mango melon "
    .. "pineapple kiwi avocado tomato potato onion garlic ginger carrot cucumber pepper chili broccoli cauliflower cabbage lettuce salad spinach kale celery "
    .. "leek zucchini courgette eggplant aubergine mushroom corn pea bean pumpkin radish beetroot basil parsley coriander cilantro mint herb fruit vegetable okra" },
  { id = "bakery", label = "Bread", words = "bread baguette roll bun bagel croissant toast tortilla pita naan cake" },
  { id = "dairy", label = "Milk and eggs", words = "milk butter margarine cheese yogurt yoghurt curd cream egg paneer mozzarella parmesan feta quark tofu" },
  { id = "meat", label = "Meat and fish", words = "chicken beef pork lamb mince meat ham bacon sausage salami turkey fish salmon tuna shrimp prawn" },
  { id = "cupboard", label = "Cupboard", words = "rice pasta spaghetti noodle flour sugar salt oil vinegar sauce ketchup mustard mayonnaise honey jam cereal oat muesli "
    .. "lentil chickpea dal spice cinnamon cumin turmeric stock soup nut almond peanut raisin chocolate biscuit cookie cracker crisp chip snack candy yeast" },
  { id = "drinks", label = "Drinks", words = "water juice coffee tea beer wine soda cola lemonade squash" },
  { id = "frozen", label = "Frozen", words = "icecream pizza fries ice" },
  { id = "household", label = "Household", words = "paper towel tissue napkin soap shampoo conditioner toothpaste toothbrush deodorant detergent bleach sponge foil "
    .. "bag bulb battery candle razor diaper nappy wipe cleaner powder tablet" },
  { id = "other", label = "Other", words = "" },
}
local PLACE = {}
for i, part in ipairs(PARTS) do PLACE[part.id] = i end

local started = event and event.name
local values = event and event.values
local tapped = started == "page" or started == "action"
local now = os.date("*t")
local today = os.date("%Y-%m-%d")

local function oneLine(s) return ((tostring(s or ""):gsub("%s+", " ")):gsub("^ ", ""):gsub(" $", "")) end
local function key(s) return oneLine(s):lower() end
local function cut(s, n)
  if (utf8.len(s) or #s) <= n then return s end
  return s:sub(1, (utf8.len(s) and utf8.offset(s, n) or n) - 1) .. "…"
end
local function plural(n, one, many) return n .. " " .. (n == 1 and one or many) end

-- Which part of the shop a name belongs to, by the words above.
local function partOf(name)
  local text = key(name)
  local last = text:match("(%S+)$") or text
  -- "tomatoes", "berries" and "eggs" as "tomato", "berry" and "egg".
  local forms = { [last] = true, [text:gsub(" ", "")] = true, [last:gsub("ies$", "y")] = true, [last:gsub("es$", "")] = true, [last:gsub("s$", "")] = true }
  for _, part in ipairs(PARTS) do
    for word in part.words:gmatch("%S+") do if forms[word] then return part.id end end
  end
  return "other"
end

-- ---- its database -----------------------------------------------------------------------------------------

-- at is when it went on the list, got when it went in the basket, and cleared when it left it: Undo brings back
-- what left at the same moment.
if db.query("PRAGMA user_version")[1].user_version == 0 then
  db.transaction(function()
    db.exec("CREATE TABLE IF NOT EXISTS item (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, amount TEXT NOT NULL DEFAULT '', "
      .. "part TEXT NOT NULL, state INTEGER NOT NULL, times INTEGER NOT NULL DEFAULT 0, last TEXT NOT NULL DEFAULT '', at INTEGER NOT NULL DEFAULT 0, "
      .. "got TEXT NOT NULL DEFAULT '', cleared INTEGER NOT NULL DEFAULT 0)")
    db.exec("PRAGMA user_version = 1")
  end)
end

-- Takes what is in the basket off the list, as bought: all of it, or what went in before the day [before].
local function clear(before)
  local at = os.time()
  local n = db.exec("UPDATE item SET state = 0, times = times + 1, last = got, cleared = ? WHERE state = 2 AND got < ?", { at, before or "9999" }).changes
  -- Of what was bought before, the things you buy least are forgotten.
  if n > 0 then
    db.exec("DELETE FROM item WHERE state = 0 AND id NOT IN (SELECT id FROM item WHERE state = 0 ORDER BY times DESC, last DESC LIMIT " .. KNOWN_MAX .. ")")
  end
  return at, n
end
clear(today)

local items, buy, basket, before
local function load()
  items = db.query("SELECT id, name, amount, part, state, times, last, at FROM item")
  buy, basket, before = {}, {}, {}
  for _, i in ipairs(items) do
    i.place = PLACE[i.part] or #PARTS
    local list = i.state == TO_BUY and buy or i.state == BASKET and basket or before
    list[#list + 1] = i
  end
  local function shopOrder(a, b)
    if a.place ~= b.place then return a.place < b.place end
    if a.at ~= b.at then return a.at < b.at end
    return a.id < b.id
  end
  table.sort(buy, shopOrder)
  table.sort(basket, shopOrder)
  table.sort(before, function(a, b)
    if a.times ~= b.times then return a.times > b.times end
    if a.last ~= b.last then return a.last > b.last end
    return a.id < b.id
  end)
end
load()

local function byId(id)
  id = math.tointeger(tonumber(id))
  for _, i in ipairs(items) do if i.id == id then return i end end
end
local function byName(name)
  for _, i in ipairs(items) do if key(i.name) == key(name) then return i end end
end

-- Puts a thing on the list. Returns it, and whether it is new there.
local function put(name, amount, part)
  local old = byName(name)
  if old and old.state == TO_BUY then
    -- Said again, with another amount: that one counts.
    db.exec("UPDATE item SET amount = ?, part = ? WHERE id = ?", { amount ~= "" and amount or old.amount, part or old.part, old.id })
    load()
    return byId(old.id), false
  end
  local id
  if old then
    id = old.id
    db.exec("UPDATE item SET state = 1, amount = ?, part = ?, at = ?, got = '' WHERE id = ?", { amount, part or old.part, os.time(), id })
  else
    id = db.exec("INSERT INTO item (name, amount, part, state, at) VALUES (?, ?, ?, 1, ?)", { name, amount, part or partOf(name), os.time() }).id
  end
  load()
  return byId(id), true
end

local UNITS = {}
for u in ("g kg mg ml cl dl l liter liters litre litres lb lbs oz pack packs packet packets bottle bottles can cans tin tins box boxes jar jars bag bags "
  .. "bunch bunches cup cups tbsp tsp loaf loaves slice slices piece pieces x"):gmatch("%S+") do UNITS[u] = true end

-- "500 g flour" as "flour" and "500 g", "2x milk" as "milk" and "2", "6 eggs" as "eggs" and "6".
local function read(text)
  text = oneLine(text):gsub("^[%-%*•–]+ ?", ""):gsub("^%[[ xX]?%] ?", "")
  local n, space, rest = text:match("^(%d[%d%.,/½]*)( ?)(.+)$")
  local amount = ""
  if n then
    local unit, name = rest:match("^(%a+)%.? (.+)$")
    if unit and UNITS[unit:lower()] then
      amount, text = unit:lower() == "x" and n or n .. " " .. unit, name:gsub("^of ", "")
    elseif space ~= "" then
      amount, text = n, rest
    end
  end
  -- A small first letter, as people type it, looks unfinished in a list.
  text = cut(text, NAME_MAX):gsub("^%l", string.upper)
  return text, cut(amount, AMOUNT_MAX)
end

-- ---- the card and the page --------------------------------------------------------------------------------

-- [bare]: without the names it must not have, which many rows would repeat; the run checks them anyway.
local function itemForm(i, bare)
  local parts = {}
  for n, part in ipairs(PARTS) do parts[n] = { value = part.id, label = part.label } end
  local names = {}
  for _, other in ipairs(i and not bare and items or {}) do
    if other ~= i and #names < 200 then names[#names + 1] = other.name end
  end
  return { title = i and "Edit " .. cut(i.name, 30) or "Add to the list", button = i and "Save" or "Add", fields = {
    { name = "name", kind = "text", label = "What", hint = "Milk", max = NAME_MAX, value = i and i.name or nil, notIn = #names > 0 and names or nil },
    { name = "amount", kind = "text", label = "How much", hint = "2 l", max = AMOUNT_MAX, optional = true, value = i and i.amount ~= "" and i.amount or nil },
    { name = "part", kind = "choice", label = "Part of the shop", choices = parts, optional = true, value = i and i.part or nil },
  } }
end

local function row(i)
  local got = i.state == BASKET
  return {
    title = i.name, trailing = i.amount ~= "" and i.amount or nil, done = got, detail = PARTS[i.place].label,
    tap = { args = (got and "back " or "got ") .. i.id, label = got and "Put it back" or "Tick it off" },
  }
end

local function listText()
  local lines = {}
  for n, i in ipairs(buy) do lines[n] = (i.amount ~= "" and i.amount .. " " or "") .. i.name end
  return table.concat(lines, "\n")
end

-- [keep]: the thing just ticked off on the card, and [at] the place it had: it stays there, so that nothing
-- moves under the finger.
local function fillWidget(keep, at)
  if not widget then return end
  local rows = {}
  for _, i in ipairs(buy) do if #rows < CARD_ROWS then rows[#rows + 1] = row(i) end end
  for _, i in ipairs(basket) do
    if i.id == keep then
      table.insert(rows, math.min(at, #rows + 1), row(i))
      rows[CARD_ROWS + 1] = nil
    end
  end
  local menu = {}
  if #buy > 0 then menu[1] = { label = "Copy the list", args = "copy" } end
  if #basket > 0 then menu[#menu + 1] = { label = "Clear the basket", args = "clear" } end
  widget.show{
    title = #buy > 0 and #buy .. " to buy" or "Shopping", icon = "shopping_cart", items = rows,
    empty = #basket > 0 and "All in the basket" or "Nothing to buy. Tap + to add something",
    footer = #basket > 0 and #basket .. " in the basket" or nil,
    tap = { args = "list", page = "plugin", label = "Open the list" },
    button = { icon = "add", tap = { args = "add", label = "Add a thing", form = itemForm() } },
    menu = #menu > 0 and menu or nil,
    -- A change on another card, or typed, fills only that card or the first one.
    staleAfter = math.max(60, math.min(900, os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 }) - os.time())),
  }
end

local function views(on)
  return { { label = "To buy", args = "list", on = on == "list" }, { label = "Bought before", args = "before", on = on == "before" } }
end
local function more(n) return n > ROWS and "And " .. (n - ROWS) .. " more" or nil end

-- [plain] leaves the form out of each row, for a list so long that the page would be too large: Edit then opens
-- a page of its own with it.
local function editAction(i, from, plain)
  if plain then return { label = "Edit", args = "one " .. i.id .. " " .. from, page = "plugin" } end
  return { label = "Edit", args = "edit " .. i.id .. " " .. from, form = itemForm(i, true) }
end
local function fits(desc) return #json.encode(json.encode(desc)) <= PAGE_BYTES end

local function listPage(undo, plain)
  local function rows(list)
    local out = {}
    for n = 1, math.min(#list, ROWS) do
      local i = list[n]
      out[n] = row(i)
      out[n].menu = { editAction(i, "list", plain), { label = "Take off the list", args = "off " .. i.id, danger = true } }
    end
    return out
  end
  local cards = { { kind = "list", items = rows(buy), footer = more(#buy), title = #basket > 0 and "To buy" or nil,
    empty = #basket > 0 and "All in the basket" or "Nothing to buy. Tap Add to add something" } }
  if #basket > 0 then
    cards[2] = { kind = "list", title = "In the basket", badge = tostring(#basket), items = rows(basket), footer = more(#basket) }
  end
  local buttons = { { label = "Add", icon = "add", args = "add", form = itemForm() } }
  if #basket > 0 then buttons[2] = { label = "Clear", icon = "remove_shopping_cart", args = "clear" } end
  if undo then
    buttons[#buttons + 1] = { label = "Undo", icon = "undo", args = undo }
  elseif #buy > 0 then
    buttons[#buttons + 1] = { label = "Copy", icon = "content_copy", args = "copy" }
  end
  local desc = {
    title = "Shopping list", subtitle = #buy > 0 and #buy .. " to buy" or nil, views = views("list"), cards = cards, buttons = buttons,
    refresh = { args = "list" }, staleAfter = 3600,
  }
  return (plain or fits(desc)) and desc or listPage(undo, true)
end

local function beforePage(undo, plain)
  local rows = {}
  for n = 1, math.min(#before, ROWS) do
    local i = before[n]
    rows[n] = {
      title = i.name, icon = "add", trailing = i.times > 1 and i.times .. " times" or nil,
      detail = i.last ~= "" and "Last " .. fmt.day(os.time({ year = tonumber(i.last:sub(1, 4)), month = tonumber(i.last:sub(6, 7)), day = tonumber(i.last:sub(9, 10)), hour = 12 })) or nil,
      tap = { args = "again " .. i.id, label = "Put it on the list" },
      menu = { editAction(i, "before", plain), { label = "Forget it", args = "forget " .. i.id, danger = true,
        form = { title = "Forget " .. cut(i.name, 30) .. "?", button = "Forget" } } },
    }
  end
  local desc = {
    title = "Shopping list", subtitle = "What you buy often comes first", views = views("before"),
    cards = { { kind = "list", items = rows, footer = more(#before), empty = "Nothing yet. What you buy is here the next time" } },
    buttons = undo and { { label = "Undo", icon = "undo", args = undo } } or nil,
    refresh = { args = "before" }, staleAfter = 3600,
  }
  return (plain or fits(desc)) and desc or beforePage(undo, true)
end

local function editPage(i, from)
  return {
    title = i.name, subtitle = PARTS[i.place].label,
    cards = { { kind = "stat", size = "4x1", icon = "shopping_cart", value = i.amount ~= "" and i.amount or i.name,
      label = i.times > 0 and "Bought " .. plural(i.times, "time", "times") or "Not bought yet" } },
    buttons = { { label = "Edit", icon = "edit", args = "edit " .. i.id .. " one", form = itemForm(i) } },
    refresh = { args = "one " .. i.id .. " " .. from }, staleAfter = 604800,
  }
end

-- After a change: the card, and the page it came from; else a line, with Undo.
local function after(undo, title, body, keep, at, on)
  fillWidget(keep, at)
  if started == "page" and page.show(on == "before" and beforePage(undo) or listPage(undo)) then return end
  if event and event.widget then return end
  return log(title, body, undo and { actions = { { label = "Undo", args = undo } } } or nil)
end

-- ---- what to do -------------------------------------------------------------------------------------------

local GONE = "It isn't on the list any more"
local FULL = "There are " .. LIST_MAX .. " things on the list already"

-- The things in one line, with commas between them. A comma between two digits is part of a number: "1,5 l juice".
local function split(line)
  local parts = {}
  for part in line:gsub("(%d),(%d)", "%1\1%2"):gmatch("[^,]+") do parts[#parts + 1] = part:gsub("\1", ",") end
  return parts
end

-- Adds the things [texts] name, and says so.
local function addAll(texts)
  local names, ids, known = {}, {}, {}
  for _, text in ipairs(texts) do
    local name, amount = read(text)
    if name ~= "" and #buy < LIST_MAX then
      local i, new = put(name, amount)
      if new then names[#names + 1], ids[#ids + 1] = i.name, i.id else known[#known + 1] = i.name end
    end
  end
  if #names == 0 and #known == 0 then return log("Nothing added", #buy >= LIST_MAX and FULL or "Such as shopping milk, 6 eggs") end
  fillWidget()
  -- An action holds 200 characters: with more things than fit, there is no Undo.
  local undo = "off " .. table.concat(ids, " ")
  return log(#names == 0 and "On the list already" or #names <= 3 and "Added " .. table.concat(names, ", ") or "Added " .. #names .. " things",
    plural(#buy, "thing", "things") .. " to buy", #ids > 0 and #undo <= 200 and { actions = { { label = "Undo", args = undo } } } or nil)
end

local args = args or {}
local word = (args[1] or ""):lower()

if started == "widget" then return fillWidget() end

if started == "share" then
  local texts = {}
  for line in (event.text or ""):gmatch("[^\r\n]+") do texts[#texts + 1] = line end
  -- One line with commas is a list too.
  return addAll(#texts == 1 and split(texts[1]) or texts)
end

local i = tapped and byId(args[2]) or nil

if tapped then
  if (word == "add" or word == "edit") and values then
    local name = cut(oneLine(values.name), NAME_MAX)
    local amount = cut(oneLine(values.amount), AMOUNT_MAX)
    if name == "" then return form.error("Required", "name") end
    if word == "edit" then
      if not i then return form.error("It was forgotten") end
      local other = byName(name)
      if other and other.id ~= i.id then return form.error("Already in the list", "name") end
      db.exec("UPDATE item SET name = ?, amount = ?, part = ? WHERE id = ?", { name, amount, values.part or "other", i.id })
      load()
      if args[3] == "one" then
        fillWidget()
        return page.show(editPage(byId(i.id), "one"))
      end
      return after(nil, "Changed " .. name, nil, nil, nil, args[3])
    end
    if #buy >= LIST_MAX then return form.error(FULL) end
    -- "6 eggs" typed as the name.
    if amount == "" then name, amount = read(name) end
    local new = put(name, amount, values.part)
    return after(nil, "Added " .. new.name)
  end
  if word == "got" or word == "back" then
    if not i or i.state == OFF then return after(nil, GONE) end
    local at = 1
    for n, other in ipairs(word == "got" and buy or basket) do if other.id == i.id then at = n end end
    db.exec("UPDATE item SET state = ?, got = ? WHERE id = ?", { word == "got" and BASKET or TO_BUY, word == "got" and today or "", i.id })
    load()
    return after(nil, i.name .. (word == "got" and " is in the basket" or " is on the list"), nil, event.widget and i.id, at)
  end
  if word == "off" then
    -- Several, from the Undo of a line in the log.
    local n, name, back = 0, nil, nil
    for k = 2, #args do
      local one = byId(args[k])
      if one and one.state ~= OFF then
        db.exec("UPDATE item SET state = 0, got = '' WHERE id = ?", { one.id })
        n, name, back = n + 1, one.name, "on " .. one.id .. " " .. one.state
      end
    end
    load()
    return after(started == "page" and back or nil, n == 0 and GONE or n == 1 and name .. " is off the list" or n .. " things are off the list")
  end
  if word == "on" or word == "again" then
    if not i then return after(nil, "It was forgotten") end
    if #buy >= LIST_MAX then return after(nil, FULL) end
    local state = args[3] == "2" and BASKET or TO_BUY
    db.exec("UPDATE item SET state = ?, got = ?, at = ? WHERE id = ?", { state, state == BASKET and today or "", word == "again" and os.time() or i.at, i.id })
    load()
    return after(word == "again" and "offagain " .. i.id or nil, "Added " .. i.name, nil, nil, nil, word == "again" and "before" or nil)
  end
  if word == "offagain" then
    if i then db.exec("UPDATE item SET state = 0 WHERE id = ?", { i.id }) end
    load()
    return after(nil, i and i.name .. " is off the list" or GONE, nil, nil, nil, "before")
  end
  if word == "forget" then
    if i then db.exec("DELETE FROM item WHERE id = ? AND state = 0", { i.id }) end
    load()
    return after(nil, i and "Forgot " .. i.name or GONE, nil, nil, nil, "before")
  end
  if word == "unclear" then
    local n = db.exec("UPDATE item SET state = 2, times = times - 1, got = ? WHERE cleared = ? AND state = 0", { today, math.tointeger(tonumber(args[2])) or 0 }).changes
    load()
    return after(nil, n == 0 and "Nothing to undo" or plural(n, "thing is", "things are") .. " in the basket again")
  end
  if word == "one" then return i and page.show(editPage(i, args[3] or "list")) or after(nil, GONE) end
  if word == "before" then return page.show(beforePage()) end
end

if word == "copy" and not args[2] then
  if #buy == 0 then return log("Nothing to buy") end
  clipboard.set(listText())
  if allowed("clipboard") then log("Copied " .. plural(#buy, "thing", "things") .. " to buy") end
  return
end

if word == "clear" and not args[2] then
  local at, n = clear()
  load()
  return after(n > 0 and "unclear " .. at or nil, n == 0 and "The basket is empty" or "Took " .. plural(n, "thing", "things") .. " off the list")
end

if word == "" or word == "list" and not args[2] then
  fillWidget()
  if word == "list" and page.show(listPage()) then return end
  if #buy == 0 then return log(#basket > 0 and "All in the basket" or "Nothing to buy", "To add something: shopping milk, 6 eggs", { copy = "shopping milk, 6 eggs" }) end
  local rows = {}
  for n = 1, math.min(#buy, 50) do rows[n] = { buy[n].name, buy[n].amount } end
  return log(plural(#buy, "thing", "things") .. " to buy", fmt.table(rows))
end

if word == "got" or word == "rm" then
  if not args[2] then return log("Usage: shopping " .. word .. " <thing>") end
  local name = table.concat(args, " ", 2)
  local one = byName(name)
  -- "egg" for Eggs: the start of a name is enough when only one has it.
  if not one or one.state == OFF then
    local found = {}
    for _, other in ipairs(buy) do if key(other.name):find(key(name), 1, true) == 1 then found[#found + 1] = other end end
    one = #found == 1 and found[1] or nil
  end
  if not one then return log("Not on the list: " .. name, "'shopping' shows the list", { copy = "shopping" }) end
  if word == "rm" then
    db.exec("UPDATE item SET state = 0, got = '' WHERE id = ?", { one.id })
    load()
    return after("on " .. one.id .. " " .. one.state, one.name .. " is off the list")
  end
  db.exec("UPDATE item SET state = 2, got = ? WHERE id = ?", { today, one.id })
  load()
  return after("back " .. one.id, one.name .. " is in the basket", #buy == 0 and "That was the last one" or plural(#buy, "thing", "things") .. " to buy")
end

return addAll(split((argline:gsub("^%s*[Aa][Dd][Dd]%s+", ""))))
