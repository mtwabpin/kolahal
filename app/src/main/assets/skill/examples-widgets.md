### Widget: `stat`

```lua
-- @title Battery
-- @widget stat 2x1
-- @every 30m

local b = device.battery()
widget.show{
  value = b.level and tostring(b.level) or "?",
  unit = "%",
  label = b.charging and "Charging" or "Battery",
  progress = b.level and b.level / 100 or nil,
  color = (b.level or 100) < 20 and "warn" or "good",
  icon = "battery",
}
```

### Widget: `text`

```lua
-- @title Daily line
-- @widget text 2x2
-- @at 00:01
-- @option lines "Drink water;Call a friend;Take a walk" Lines, with ; between

local lines = {}
for l in options.lines:gmatch("[^;]+") do lines[#lines + 1] = l end
local day = tonumber(os.date("%j"))
widget.show{
  title = "Today",
  text = lines[day % #lines + 1] or "",
  caption = os.date("%A"),
}
```

### Widget: `list`

A tap on a row ticks that todo.

```lua
-- @title Open todos
-- @widget list 4x2
-- @uses todos
-- @every 1h

if event and event.name == "action" and args[1] == "done" then todos.setDone(args[2], true) end
local rows = {}
for _, t in ipairs(todos.list()) do
  if not t.done then
    rows[#rows + 1] = { title = t.text, done = false, tap = { args = "done " .. t.id, label = "done" } }
  end
end
widget.show{ title = "Todo", items = rows, empty = "Nothing open" }
```

### Widget: `list` with forms

The + asks for a thing and its day; a long-press on a row offers Remove, with a confirmation.

```lua
-- @title Days
-- @widget list 4x2
-- @requires 0.5.33

local days = {} -- "2026-12-25 Holidays", one to a line
for line in (store.get("days") or ""):gmatch("[^\n]+") do days[#days + 1] = line end
local cmd, n, v = args[1], tonumber(args[2]), event and event.values
if cmd == "add" and v then
  days[#days + 1] = v.day .. " " .. v.what
elseif cmd == "rm" and days[n] then
  table.remove(days, n)
end
if cmd then store.set("days", table.concat(days, "\n")) end

local names, rows = {}, {}
for i, d in ipairs(days) do
  names[i] = d:sub(12)
  rows[i] = { title = names[i], trailing = d:sub(1, 10), menu = {
    { label = "Remove", args = "rm " .. i, danger = true,
      form = { title = "Remove " .. names[i] .. "?", button = "Remove" } },
  } }
end
local add = { args = "add", label = "Add a day", form = { button = "Add", fields = {
  { name = "what", kind = "text", label = "What", max = 40, notIn = names },
  { name = "day", kind = "date", label = "Day", value = "today", min = "today" },
} } }
widget.show{ title = "Days", icon = "calendar", items = rows, empty = "Nothing yet. Tap + to add one", button = { icon = "add", tap = add } }
```

### Widget: `chart`

```lua
-- @title Unlocks
-- @widget chart 2x2
-- @every 1h

local days = device.unlocks(7)
local first = os.date("%a", os.time() - 6 * 86400)
widget.show{
  points = days,
  style = "bars",
  value = tostring(days[#days]),
  label = "unlocks today",
  labels = { first, "today" },
  summary = "Unlocks a day for the last 7 days",
}
```

### Widget: `countdown`

```lua
-- @title New year
-- @widget countdown 2x1
-- @option label "New year" What it counts to

local at = os.time{ year = tonumber(os.date("%Y")) + 1, month = 1, day = 1, hour = 0 }
widget.show{
  to = at,
  label = options.label,
  style = "days",
  reached = "Happy new year",
  staleAfter = 604800,
}
```

### Widget: `buttons`

```lua
-- @title Mood
-- @widget buttons 4x1

local key = os.date("%Y-%m-%d")
if event and event.name == "action" then store.set(key, args[1]) end
local today = store.get(key)
local items = {}
for _, m in ipairs({ "good", "fine", "low" }) do
  items[#items + 1] = { label = m, icon = m == today and "check" or nil, tap = { args = m } }
end
widget.show{ items = items }
```

### Widget: `toggles`

```lua
-- @title Quiet
-- @widget toggles 2x1
-- @uses dnd

if event and event.name == "action" and args[1] == "dnd" then
  device.setDnd(device.dnd() == "off" and "on" or "off")
end
widget.show{
  items = { { label = "Do not disturb", icon = "dnd", on = device.dnd() ~= "off", tap = { args = "dnd" } } },
}
```

### Widget: `clock`

```lua
-- @title Two clocks
-- @widget clock 2x1
-- @option zone Europe/London The second place

widget.show{
  zones = { { zone = "Europe/Berlin", label = "Home" }, { zone = options.zone } },
  staleAfter = 604800,
}
```

### Widget: `agenda`

```lua
-- @title Next days
-- @widget agenda 4x2
-- @uses calendar
-- @every 1h

widget.show{ events = calendar.events(3), days = 3, empty = "Nothing planned" }
```

### Widget: `image` (JavaScript)

```js
// @title Comic
// @uses internet
// @connects xkcd.com imgs.xkcd.com
// @widget image 2x2
// @every 6h

const r = await http.get("https://xkcd.com/info.0.json");
if (!r.ok) throw new Error(`xkcd answered HTTP ${r.status}`);
const c = JSON.parse(r.body);
widget.show({
  image: c.img,
  alt: c.alt.slice(0, 200),
  caption: c.safe_title,
  fit: "fit",
  tap: { url: `https://xkcd.com/${c.num}/` },
});
```

### Widget: `versus`

```lua
-- @command
-- @desc Table tennis score: tt left, tt right, tt reset
-- @widget versus 4x1

local a = tonumber(store.get("a")) or 0
local b = tonumber(store.get("b")) or 0
if args[1] == "left" then a = a + 1 elseif args[1] == "right" then b = b + 1
elseif args[1] == "reset" then a, b = 0, 0 end
store.set("a", tostring(a))
store.set("b", tostring(b))
widget.show{
  sides = { { name = "Me", value = a }, { name = "Asha", value = b } },
  score = a .. " – " .. b,
  tap = { args = "reset", label = "new game" },
}
```

### Widget: `sky` (JavaScript)

```js
// @title Sun
// @uses internet
// @connects api.sunrise-sunset.org
// @widget sky 2x2
// @every 6h
// @option lat 35.68 Latitude
// @option lng 139.69 Longitude

const r = await http.cached(`https://api.sunrise-sunset.org/json?lat=${options.lat}&lng=${options.lng}&formatted=0`, 21600);
if (!r.ok) throw new Error(`HTTP ${r.status}`);
const d = JSON.parse(r.body).results;
widget.show({ rises: Date.parse(d.sunrise) / 1000, sets: Date.parse(d.sunset) / 1000 });
```

### Widget: `tiles`

```lua
-- @title Phone today
-- @widget tiles 4x2
-- @requires 1.12.0
-- @uses usage
-- @every 1h

local use, b = usage.today(1), device.battery()
widget.show{
  items = {
    { label = "Screen", value = use and fmt.duration(use.total) or "?", icon = "phone" },
    { label = "Unlocks", value = device.unlocks() or "?", icon = "unlock" },
    { label = "Battery", value = b.level or "?", unit = "%", icon = "battery" },
  },
}
```

### Widget: `columns`

```lua
-- @title Unlocks by day
-- @widget columns 4x2
-- @requires 1.12.0
-- @every 1h

local days, items, most = device.unlocks(7), {}, 1
for _, n in ipairs(days) do most = math.max(most, n) end
for i, n in ipairs(days) do
  local at = os.time() - (#days - i) * 86400
  items[i] = { top = os.date("%a", at), value = n, level = n / most, now = i == #days }
end
widget.show{ items = items }
```

### Widget: `table`

```lua
-- @title Top apps
-- @widget table 4x2
-- @requires 1.12.0
-- @uses usage
-- @every 1h

local use = usage.today(8)
local rows = { { "App", "Time" } }
for _, a in ipairs(use and use.apps or {}) do rows[#rows + 1] = { a.app, fmt.duration(a.seconds) } end
widget.show{ rows = rows, header = true, align = "lr", strong = 2 }
```

### Widget: `code`

```lua
-- @title Guest Wi-Fi
-- @widget code 2x2
-- @requires 1.12.0
-- @option name Guest The network's name
-- @option password "morning-tea" Its password

widget.show{
  value = "WIFI:T:WPA;S:" .. options.name .. ";P:" .. options.password .. ";;",
  label = "Scan to join",
  staleAfter = 604800,
}
```

### Widget: `terminal`

```lua
-- @title Server log
-- @widget terminal 4x2
-- @requires 1.12.0
-- @uses termux

local r = termux.run("tail -n 40 ~/server.log")
local lines = {}
for l in r.stdout:gmatch("[^\n]+") do
  lines[#lines + 1] = l:find("error") and fmt.color("bad", l) or l
end
widget.show{ lines = lines, staleAfter = 300 }
```

### Widget: `choice`

```lua
-- @title Do not disturb
-- @widget choice 4x1
-- @requires 1.12.0
-- @uses dnd

if event and event.name == "action" then device.setDnd(args[1]) end
local modes = { off = 1, priority = 2, alarms = 3 }
widget.show{
  selected = modes[device.dnd()],
  items = {
    { label = "Off", tap = { args = "off" } },
    { label = "Priority", tap = { args = "on" } },
    { label = "Alarms", tap = { args = "alarms" } },
  },
}
```

### Widget: `counter`

```lua
-- @title Coffee
-- @widget counter 2x2
-- @requires 1.12.0
-- @at 00:01

local key = os.date("%Y-%m-%d")
if args[1] == "set" then store.set(key, args[2]) end
widget.show{
  value = tonumber(store.get(key)) or 0,
  min = 0,
  goal = 3,
  unit = "cups",
  tap = { args = "set" },
}
```

### Widget: `share`

```lua
-- @title Data this month
-- @widget share 4x2
-- @requires 1.12.0
-- @uses usage
-- @every 6h

local d = usage.data("month")
if not d then return widget.clear() end
local function gb(n) return string.format("%.1f GB", n / 1e9) end
widget.show{
  label = gb(d.mobile + d.wifi),
  items = {
    { label = "Mobile", value = d.mobile, text = gb(d.mobile) },
    { label = "Wi-Fi", value = d.wifi, text = gb(d.wifi) },
  },
}
```

### Widget: `trip`

```lua
-- @title Next train
-- @widget trip 4x2
-- @requires 1.12.0
-- @option leaves 08:10 When it leaves, HH:MM
-- @option minutes 95 How long it takes

local h, m = options.leaves:match("(%d+):(%d+)")
local t = os.date("*t")
local leaves = os.time{ year = t.year, month = t.month, day = t.day, hour = tonumber(h), min = tonumber(m) }
widget.show{
  icon = "train",
  from = { name = "Home", at = leaves },
  to = { name = "Office", at = leaves + tonumber(options.minutes) * 60 },
}
```

### Widget: `deck`

```lua
-- @title To do next
-- @widget deck 4x1
-- @requires 1.12.0
-- @uses todos
-- @every 1h

if event and event.name == "action" and args[1] == "done" then todos.setDone(args[2], true) end
local items = {}
for _, t in ipairs(todos.list()) do
  if not t.done and #items < 10 then
    items[#items + 1] = { title = t.text, button = { icon = "check", tap = { args = "done " .. t.id, label = "Mark as done" } } }
  end
end
if #items == 0 then items[1] = { title = "Nothing open" } end
widget.show{ items = items }
```

### Widget: `shader`

```lua
-- @title Pond
-- @widget shader 4x4
-- @requires 1.15.0
-- @uses todos
-- @every 1h

local open = 0
for _, t in ipairs(todos.list()) do if not t.done then open = open + 1 end end
local params = { birds = math.min(open, 7) }
widget.show{ shader = "pond", params = params, alt = "A pond with a bird for each open todo", value = open, label = "Open todos" }
```
