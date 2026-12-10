-- @title Template: widget with forms
-- @desc A starting point for a widget that asks for values: a list with a + that adds a row, and Remove on a long-press
-- @author Kolahal
-- @version 1.0
-- @widget list 4x2
-- @tags template, widget, form
-- @requires 0.5.33
--
-- A tap on the + opens a sheet that Kolahal draws from the form below. Save runs this plugin
-- again with the action's args ("add"), and the values in event.values, by field name.
-- A long-press on a row shows its menu: Remove asks first, as its form has no fields.
-- The rows stay in store, one to a line. Nothing leaves the phone.
-- template-widget-form-js does the same in JavaScript.

local rows = {}
for line in (store.get("rows") or ""):gmatch("[^\n]+") do rows[#rows + 1] = line end

local values = event and event.values
local n = tonumber(args[2])
if args[1] == "add" and values then
  -- form.error keeps the sheet open with the message under the field.
  if #rows >= 12 then return form.error("The list has 12 rows already", "text") end
  rows[#rows + 1] = values.text
  store.set("rows", table.concat(rows, "\n"))
elseif args[1] == "remove" and rows[n] then
  table.remove(rows, n)
  store.set("rows", table.concat(rows, "\n"))
end

local items = {}
for i, text in ipairs(rows) do
  items[i] = { title = text, menu = {
    { label = "Remove", args = "remove " .. i, danger = true,
      form = { title = "Remove " .. text .. "?", button = "Remove" } },
  } }
end

local add = { args = "add", label = "Add a row", form = { button = "Add", fields = {
  -- notIn: "Already in the list" shows as you type, before anything runs.
  { name = "text", kind = "text", label = "Text", max = 80, notIn = rows },
} } }
widget.show{ title = "Rows", items = items, empty = "Nothing yet. Tap + to add a row", button = { icon = "add", tap = add } }
