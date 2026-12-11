-- @title Template: page
-- @desc A starting point for a page of its own: a card whose tap opens it, titled lists, Add, and the same page in the log
-- @author Kolahal
-- @version 1.0
-- @command
-- @widget stat 2x1
-- @page list
-- @tags template, widget, page
-- @requires 0.5.38
--
-- A tap on the card opens the page at once and runs this plugin with "list" to fill it; so does
-- `gui template-page` (the @page line). Typed, `template-page` gets false from page.show, and
-- page.log writes the same page to the log. As on every page: the title names the thing and the
-- subtitle the part shown; each list has a title, its count as the badge; a figure has a field of
-- its own; Add is the one button, Remove is in a row's long-press menu, and Refresh is the page's.
-- The ideas stay in store, a time and a text to a line. Nothing leaves the phone.
-- template-page-js does the same in JavaScript.

local ideas = {}
for at, text in (store.get("ideas") or ""):gmatch("(%d+) ([^\n]*)") do
  ideas[#ideas + 1] = { at = tonumber(at), text = text }
end

local function save()
  local lines = {}
  for i, idea in ipairs(ideas) do lines[i] = idea.at .. " " .. idea.text end
  store.set("ideas", table.concat(lines, "\n"))
end
local n = tonumber(args[2])
if args[1] == "add" and event and event.values then
  table.insert(ideas, 1, { at = os.time(), text = event.values.text }); save()
elseif args[1] == "remove" and ideas[n] then
  table.remove(ideas, n); save()
end

-- The card shows the figure the page's subtitle starts with, and its tap opens the page.
widget.show{ value = #ideas, label = "Ideas", tap = { args = "list", page = "plugin", label = "Open the ideas" } }
if event and event.name == "widget" then return end

-- Newest first, a list for this week and one for the rest; each row's age at its end.
local week, earlier = {}, {}
for i, idea in ipairs(ideas) do
  local rows = os.time() - idea.at < 7 * 86400 and week or earlier
  rows[#rows + 1] = { title = idea.text, trailing = fmt.ago(idea.at), menu = {
    { label = "Remove", args = "remove " .. i, danger = true, form = { title = "Remove this idea?", button = "Remove" } },
  } }
end
local cards = {
  { kind = "list", title = "This week", badge = tostring(#week), items = week, empty = "None this week. Tap Add to write one" },
}
if #earlier > 0 then cards[2] = { kind = "list", title = "Earlier", badge = tostring(#earlier), items = earlier } end

local add = { label = "Add", icon = "add", args = "add", form = { title = "New idea", button = "Add", fields = {
  { name = "text", kind = "text", label = "Idea", max = 80 },
} } }
local p = {
  title = "Ideas", subtitle = #ideas == 1 and "1 idea" or (#ideas .. " ideas"),
  cards = cards, buttons = { add }, refresh = { args = "list" },
}
if not page.show(p) then page.log(p) end
