-- What this plugin shows: the reminder's words, the widget's card and the page.
local things = require("things")
local cards = {}

-- "9:12", with the day when that isn't today.
local function moment(t)
  local day = fmt.day(t)
  return day == "Today" and fmt.clock(t) or day .. ", " .. fmt.clock(t)
end
local function since(t)
  local words = moment(t)
  return "Since " .. (words:gsub("^Yesterday", "yesterday"))
end

local function join(names)
  if #names < 2 then return names[1] end
  return table.concat(names, ", ", 1, #names - 1) .. " and " .. names[#names]
end

-- The title and the body for the spells that are due.
function cards.reminder(list, now)
  if #list == 1 then
    return things.of(list[1].thing).says, since(list[1].start) .. ", " .. fmt.duration(now - list[1].start) .. " now"
  end
  local names, lines = {}, {}
  for i, s in ipairs(list) do
    local t = things.of(s.thing)
    names[i], lines[i] = i == 1 and t.name or t.name == "Do Not Disturb" and t.name or t.name:lower(), t.name .. ": " .. since(s.start):lower()
  end
  return join(names) .. " are still on", table.concat(lines, "\n")
end

-- "Silent since 9:12", for the status line and the log: the one that is on the longest, and how many more.
function cards.line(list)
  local first = list[1]
  return things.of(first.thing).name .. " " .. since(first.start):gsub("^S", "s") .. (#list > 1 and ", and " .. #list - 1 .. " more" or "")
end

-- What it reminds you of: "Silent after 3h, airplane mode after 3h".
function cards.when()
  local out = {}
  for _, t in ipairs(things.list) do
    local hours = things.hours(t.id)
    if hours > 0 then out[#out + 1] = t.name .. " after " .. fmt.duration(math.floor(hours * 3600)) end
  end
  return #out > 0 and "Reminds you: " .. table.concat(out, ", ") or "All its reminders are off: its options have the hours"
end

local function row(s, page)
  local t = things.of(s.thing)
  local r = {
    title = t.name, icon = t.icon, detail = since(s.start), color = "warn",
    menu = { { label = "It is off", args = "off " .. s.id } },
  }
  if s.hush == 1 then
    r.trailing = page and "No reminder" or nil
  else
    table.insert(r.menu, 1, { label = "Don't remind me", args = "leave " .. s.id })
    r.trailing = page and s.due and "Reminder " .. fmt.clock(s.due) or nil
  end
  return r
end

function cards.card(list)
  local rows = {}
  for i, s in ipairs(list) do rows[i] = row(s) end
  return {
    title = "Left on", icon = "notifications_off", items = rows,
    empty = "Nothing is left on",
    tap = { args = "page", page = "plugin", label = "Open the page" },
    -- Every change fills the card by itself. Only the days' names get old.
    staleAfter = #list > 0 and 3600 or 86400,
  }
end

function cards.page(list, past, now)
  local on, before, rules = {}, {}, {}
  for i, s in ipairs(list) do on[i] = row(s, true) end
  for i, s in ipairs(past) do
    local t = things.of(s.thing)
    before[i] = { title = t.name, icon = t.icon, detail = moment(s.start) .. " to " .. (fmt.day(s.start) == fmt.day(s.stop) and fmt.clock(s.stop) or moment(s.stop)), trailing = fmt.duration(s.stop - s.start) }
  end
  for i, t in ipairs(things.list) do
    local hours = things.hours(t.id)
    rules[i] = { title = t.name, icon = t.icon, trailing = hours > 0 and "After " .. fmt.duration(math.floor(hours * 3600)) or "Never" }
  end
  local out = {
    { kind = "list", title = "On now", items = on, empty = "Nothing is left on" },
    { kind = "list", title = "Reminders", items = rules, footer = "The hours are in the plugin's options" },
  }
  if #before > 0 then out[3] = { kind = "list", title = "Before", items = before } end
  if not allowed("schedule") then
    table.insert(out, 2, { kind = "text", text = "Nothing reminds you: allow this plugin to choose when it runs, on its sheet." })
  end
  return { title = "Left on", subtitle = #list > 0 and cards.line(list) or nil, cards = out, refresh = { args = "page" }, staleAfter = 900 }
end

return cards
