-- snippets.lua: texts you type again and again, such as an address or a reply: a tap copies one. No network.
-- @command
-- @desc Texts you use again and again, such as an address, an account number or a reply: a tap on the card copies one. snippets [<name>|add <name> <text>|rm <name>]
-- @usage [<name>|add <name> <text>|rm <name>|list]
-- @title Snippets
-- @icon content_paste
-- @author Kolahal
-- @version 1.1
-- @widget list 4x2
-- @page list
-- @uses clipboard
-- @share text, link
-- @tags clipboard, copy, paste, text, address, reply, template
-- @requires 1.24.0
--
-- Usage:
--   snippets                       the snippets, in the log
--   snippets home                  copy the one called Home; the start of its name is enough
--   snippets add home 12 Elm Rd    add one with a name of one word
--   snippets rm home               delete one, with Undo
--   gui snippets                   the page
--
-- A tap on a row of the widget copies its text; then paste it in any app. The + adds one, and a tap elsewhere
-- opens the page. There, a long-press on a row opens it, with its whole text, Edit and Delete, or moves it to
-- the top, which is its place on the card too.
--
-- A form's field takes one line of 200 characters. A longer text, or one of several lines, gets in from the
-- clipboard (Paste on the page) or when you share it with this plugin from another app.
--
-- {date} in a text becomes the day it is copied on, such as 2026-12-24, and {time} the time.
--
-- The texts are kept as they are in the plugin's own database, and are in Kolahal's backups: it is no place
-- for passwords.

local MAX, NAME_MAX, LINE_MAX, TEXT_MAX = 60, 40, 200, 4000
-- A deleted snippet can be brought back for a day, then it is gone.
local KEEP = 86400

-- What started this run: a tap on the card or on a line of the log ("action"), the page ("page"), the widgets
-- page ("widget"), a share ("share"), or you (nil).
local started = event and event.name
local values = event and event.values
local tapped = started == "page" or started == "action"

local function oneLine(s) return ((tostring(s or ""):gsub("%s+", " ")):gsub("^ ", ""):gsub(" $", "")) end
local function key(s) return oneLine(s):lower() end
local function length(s) return utf8.len(s) or #s end
-- [s] cut to [n] characters with "…", never in the middle of a letter.
local function cut(s, n)
  if length(s) <= n then return s end
  return s:sub(1, (utf8.len(s) and utf8.offset(s, n) or n) - 1) .. "…"
end
-- [s] without the empty space around it, with its line breaks.
local function trimmed(s) return ((tostring(s or ""):gsub("\r\n?", "\n")):gsub("^%s+", ""):gsub("%s+$", "")) end

-- ---- its database -----------------------------------------------------------------------------------------

-- place is the order on the card, the smallest first. gone is when it was deleted, or 0.
if db.query("PRAGMA user_version")[1].user_version == 0 then
  db.transaction(function()
    db.exec("CREATE TABLE IF NOT EXISTS snippet (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, text TEXT NOT NULL, "
      .. "place INTEGER NOT NULL, gone INTEGER NOT NULL DEFAULT 0)")
    db.exec("PRAGMA user_version = 1")
  end)
end

local function load() return db.query("SELECT id, name, text, place FROM snippet WHERE gone = 0 ORDER BY place, id") end
local all = load()

local function byId(id)
  id = math.tointeger(tonumber(id))
  for _, s in ipairs(all) do if s.id == id then return s end end
end
-- The snippets a typed name means: the one of that name, else those that start with it, else those that have it.
local function named(name)
  local want, starts, has = key(name), {}, {}
  if want == "" then return {} end
  for _, s in ipairs(all) do
    local at = key(s.name):find(want, 1, true)
    if key(s.name) == want then return { s } end
    if at == 1 then starts[#starts + 1] = s elseif at then has[#has + 1] = s end
  end
  return #starts > 0 and starts or has
end

local function add(name, text)
  local id = db.exec("INSERT INTO snippet (name, text, place) VALUES (?, ?, (SELECT coalesce(max(place), 0) + 1 FROM snippet))", { name, text }).id
  all = load()
  return id
end

-- Why [name] can't be the name of the snippet [id], or nil.
local function nameProblem(name, id)
  if name == "" then return "Required" end
  for _, s in ipairs(all) do
    if s.id ~= id and key(s.name) == key(name) then return "Already in the list" end
  end
end
local function textProblem(text)
  if text == "" then return "Required" end
  if length(text) > TEXT_MAX then return "At most " .. TEXT_MAX .. " characters: this has " .. length(text) end
end
local FULL = "There are " .. MAX .. " snippets already"

-- ---- the card and the pages -------------------------------------------------------------------------------

local function names(but)
  local out = {}
  for _, s in ipairs(all) do if s ~= but then out[#out + 1] = s.name end end
  return out
end
-- A text that a field can't hold, long or of several lines, is left out of the form: the rest can still be changed.
local function short(s) return length(s.text) <= LINE_MAX and not s.text:find("\n") end
local function snippetForm(s)
  local fields = { { name = "name", kind = "text", label = "Name", hint = "Home address", max = NAME_MAX, value = s and s.name or nil, notIn = names(s) } }
  if not s or short(s) then
    fields[2] = { name = "text", kind = "text", label = "Text", max = LINE_MAX, value = s and s.text or nil }
  end
  return { title = s and "Edit the snippet" or "Add a snippet", button = "Save", fields = fields }
end

local function row(s, copied)
  return {
    title = s.name, detail = cut(oneLine(s.text), 120), trailing = copied and fmt.tag("good", "Copied") or nil,
    tap = { args = "copy " .. s.id, label = "Copy" },
  }
end

local function fillWidget(copied)
  if not widget then return end
  local rows = {}
  for i = 1, math.min(12, #all) do rows[i] = row(all[i], all[i].id == copied) end
  widget.show{
    title = "Snippets", icon = "content_paste", items = rows,
    empty = "No snippets yet. Tap + to add one", emptyDetail = "A tap on one copies it",
    tap = { args = "list", page = "plugin", label = "Open the list" },
    button = { icon = "add", tap = { args = "add", label = "Add a snippet", form = snippetForm() } },
    -- A change on another card, or typed, fills only that card or the first one.
    staleAfter = 900,
  }
end

local function listPage(copied, undo)
  local rows = {}
  for i, s in ipairs(all) do
    rows[i] = row(s, s.id == copied)
    rows[i].menu = {
      { label = "Open", args = "one " .. s.id, page = "plugin" },
      { label = "Delete", args = "rm " .. s.id, danger = true },
    }
    if i > 1 then table.insert(rows[i].menu, 2, { label = "Move to the top", args = "top " .. s.id }) end
  end
  local buttons = {
    { label = "Add", icon = "add", args = "add", form = snippetForm() },
    { label = "Paste", icon = "content_paste_go", args = "paste", form = { title = "Add what you copied", button = "Save",
      fields = { { name = "name", kind = "text", label = "Name", hint = "Home address", max = NAME_MAX, notIn = names() } } } },
  }
  if undo then buttons[3] = { label = "Undo", icon = "undo", args = undo } end
  return {
    title = "Snippets", subtitle = #all > 0 and (#all == 1 and "1 text" or #all .. " texts") .. ", a tap copies" or nil,
    cards = { { kind = "list", items = rows, empty = "No snippets yet. Tap Add to add one", emptyDetail = "Not for passwords: they are kept as they are" } },
    buttons = buttons, refresh = { args = "list" }, staleAfter = 604800,
  }
end

local function onePage(s, copied)
  return {
    title = s.name, subtitle = copied and "Copied" or length(s.text) .. " characters",
    cards = { { kind = "text", text = cut(s.text, 2000), caption = length(s.text) > 2000 and "The start of it: Copy takes it all" or nil } },
    buttons = {
      { label = "Copy", icon = "content_copy", args = "copy " .. s.id .. " one", main = true },
      { label = "Edit", icon = "edit", args = "edit " .. s.id .. " one", form = snippetForm(s) },
      { label = "Delete", icon = "delete", args = "rm " .. s.id, danger = true },
    },
    refresh = { args = "one " .. s.id }, staleAfter = 604800,
  }
end

-- After a change: the card, and the page it came from; else a line, with Undo.
local function after(undo, title, body)
  fillWidget()
  if started == "page" and page.show(listPage(nil, undo)) then return end
  if event and event.widget then return end
  return log(title, body, undo and { actions = { { label = "Undo", args = undo } } } or nil)
end

-- ---- what to do -------------------------------------------------------------------------------------------

local args = args or {}
local word = (args[1] or ""):lower()

local function copy(s)
  -- A function each: a % in what gsub puts in would mean something else.
  clipboard.set((s.text:gsub("{date}", function() return os.date("%Y-%m-%d") end):gsub("{time}", function() return fmt.clock(os.time()) end)))
  return allowed("clipboard")
end

if started == "widget" then return fillWidget() end

if started == "share" then
  local text = trimmed(event.text)
  local why = #all >= MAX and FULL or textProblem(text)
  if why then return log("Not saved as a snippet", why) end
  for _, s in ipairs(all) do
    if s.text == text then return log("Already a snippet: " .. s.name) end
  end
  -- Named after its first words, with a number when there is such a name.
  local base, n = cut(oneLine(text), 30), 1
  local name = base
  while nameProblem(name) do n = n + 1 name = base .. " " .. n end
  local id = add(name, text)
  fillWidget()
  return log("Saved a snippet", name, { actions = {
    { label = "Rename", args = "name " .. id, form = { title = "Rename the snippet", button = "Save",
      fields = { { name = "name", kind = "text", label = "Name", max = NAME_MAX, value = name } } } },
    { label = "Undo", args = "rm " .. id },
  } })
end

if word == "" or word == "list" and not args[2] then
  fillWidget()
  if word == "list" and page.show(listPage()) then return end
  if #all == 0 then return log("No snippets yet", "To add one: snippets add home 12 Elm Road", { copy = "snippets add home 12 Elm Road" }) end
  local rows = {}
  for i, s in ipairs(all) do if i <= 50 then rows[i] = { s.name, fmt.color("muted", cut(oneLine(s.text), 40)) } end end
  return log("Snippets", fmt.table(rows))
end

local s = tapped and byId(args[2]) or nil

if word == "copy" and tapped then
  if not s then return after(nil, "This snippet was deleted") end
  local done = copy(s)
  if started == "page" then
    if done and page.show(args[3] == "one" and onePage(s, true) or listPage(s.id)) then return end
  elseif event.widget and done then
    -- Copied shows for a moment, then the card is as before.
    fillWidget(s.id)
    sleep(1500)
    return fillWidget()
  end
  if done then return log("Copied " .. s.name) end
  return -- Kolahal's own line says that the clipboard is off
end

if word == "one" and tapped then
  if not s then return after(nil, "This snippet was deleted") end
  return page.show(onePage(s)) or page.log(onePage(s))
end

if word == "top" and tapped then
  if s then
    db.exec("UPDATE snippet SET place = (SELECT min(place) FROM snippet) - 1 WHERE id = ?", { s.id })
    all = load()
  end
  return after(nil, s and s.name .. " is at the top" or "This snippet was deleted")
end

if values and (word == "add" or word == "paste" or word == "edit" or word == "name") then
  local change = word == "edit" or word == "name"
  if change and not s then return form.error("This snippet was deleted") end
  local name = cut(oneLine(values.name), NAME_MAX)
  local why = nameProblem(name, change and s.id or nil)
  if why then return form.error(why, "name") end
  if change then
    local text = values.text and trimmed(values.text) or s.text
    if textProblem(text) then return form.error(textProblem(text), "text") end
    db.exec("UPDATE snippet SET name = ?, text = ? WHERE id = ?", { name, text, s.id })
    all = load()
    if args[3] == "one" then
      fillWidget()
      if page.show(onePage(byId(s.id))) then return end
    end
    return after(nil, "Changed " .. name)
  end
  if #all >= MAX then return form.error(FULL) end
  local text = trimmed(values.text)
  if word == "paste" then
    text = trimmed(clipboard.get())
    if text == "" then return form.error(allowed("clipboard") and "There is no text on the clipboard" or "Its clipboard switch is off") end
  end
  why = textProblem(text)
  if why then return form.error(why, word == "add" and "text" or nil) end
  add(name, text)
  return after(nil, "Added " .. name)
end

local function remove(one)
  db.exec("DELETE FROM snippet WHERE gone > 0 AND gone < ?", { os.time() - KEEP })
  db.exec("UPDATE snippet SET gone = ? WHERE id = ?", { os.time(), one.id })
  all = load()
  return after("back " .. one.id, "Deleted " .. one.name)
end

if word == "rm" and tapped then
  if not s then return after(nil, "This snippet was deleted") end
  return remove(s)
end

if word == "back" and tapped then
  local old = db.query("SELECT id, name FROM snippet WHERE id = ? AND gone > 0", { math.tointeger(tonumber(args[2])) })[1]
  -- Its name may be another one's by now.
  if old and nameProblem(old.name) then return after(nil, "There is another " .. old.name .. " now") end
  if old and #all >= MAX then return after(nil, FULL) end
  if old then
    db.exec("UPDATE snippet SET gone = 0 WHERE id = ?", { old.id })
    all = load()
  end
  return after(nil, old and "Brought back " .. old.name or "Nothing to bring back")
end

if word == "add" then
  -- The text as it was typed, with its own spaces.
  local name, text = argline:match("^%s*%S+%s+(%S+)%s+(.+)$")
  text = trimmed(text)
  if not name or text == "" then return log("Usage: snippets add <name> <text>", "Such as snippets add home 12 Elm Road") end
  local why = #all >= MAX and FULL or nameProblem(cut(name, NAME_MAX)) and "There is a snippet called " .. name .. " already" or textProblem(text)
  if why then return log("Not added", why) end
  name = cut(name, NAME_MAX)
  return after("rm " .. add(name, text), "Added " .. name, "'snippets " .. name .. "' copies it")
end

local wanted = word == "rm" and table.concat(args, " ", 2) or table.concat(args, " ")
if wanted == "" then return log("Usage: snippets rm <name>") end
local found = named(wanted)
if #found == 0 then return log("No snippet called " .. wanted, "'snippets' lists them", { copy = "snippets" }) end
if #found > 1 then
  local list = {}
  for i, one in ipairs(found) do if i <= 10 then list[i] = one.name end end
  return log("Which one?", table.concat(list, "\n"))
end
if word == "rm" then return remove(found[1]) end
if copy(found[1]) then return log("Copied " .. found[1].name) end
