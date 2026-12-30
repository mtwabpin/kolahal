-- app-time.lua — today's time in one app, its daily average this week, and a line of the week, and a page of any app. No network.
-- @title App time
-- @icon timer
-- @desc Today's time in one app, beside its daily average this week, over a line of the week: a widget. Its page shows an app over Android's weeks and months
-- @author Kolahal
-- @version 1.12
-- @widget stat 2x1
-- @page app
-- @every 1h
-- @uses usage
-- @option app "" [app] The app its card shows, such as YouTube
-- @tags screen time, usage, app
-- @requires 1.25.0
--
-- Usage:
--   plugin set app-time app YouTube     the app the first card follows
--   plugin run app-time                 that app's time today and on the days kept
--   gui app-time                        the page of the first card's app
--   gui app-time app <package>          the page of any app, such as com.google.android.youtube
--
-- Its widget, once you placed it on the widgets page, shows today's time in one app large, the
-- app's daily average, and how far today is over it once it is, over a line of the app's
-- time on each of the last 7 days. Set the app in the app option: on a further card, on its
-- settings page under This card, so each card can follow another app. Until an app is set, the
-- card says how to set it, and a tap opens the page, which says it too. A tap on the card opens the
-- app's page.
--
-- The page shows the app's time today with its week's average, a line of its time on each day
-- kept (up to 30), each day named, a bar for each of Android's months (its time a day), and a
-- table of Android's weeks. Pick an app opens another app's page over it: any app, picked from
-- your apps; the card's app stays as it is, and Back goes back to it. Only an app a card follows
-- has a day-by-day line. A drag down at the top shows it again. With its page switched
-- off on its sheet, a tap logs the app's days and turns home to the log, as a run by hand does. A
-- typed command writes to the log; gui app-time opens the page.
--
-- The name is matched, ignoring case, to the 30 apps used most today (a minute or more), then
-- to the 5 used most over the weeks Android keeps, by the names the usage command shows. A name
-- found once is remembered, so the card works on a day the app isn't used. A package name, such
-- as com.google.android.youtube, is taken as it is.
--
-- The daily average is Android's, over its current week (its weeks don't start on a Monday);
-- until that week has run a day, over the weeks Android keeps. Plugins get no day-by-day time
-- for one app, so the line is the plugin's own: it runs each hour and keeps the time of each
-- app a card follows, for 30 days (the card draws the last 7). The line starts on the day a card
-- first shows the app.
-- It needs usage access for Kolahal (allow usage) and its own "Your app usage" switch. Without
-- them the card says so, and a tap opens the page, which says what to do.

-- What started this run: its hourly timer ("every"), the widgets page ("widget"), a tap
-- ("action"), a page's button or form ("page"), or you (nil).
local started = event and event.name

-- The days the card draws: today and the 6 before it. The days kept for the page: 30.
local DAYS, KEEP = 7, 30

-- The day that was `back` days before today, as "2026-12-04". Noon keeps clear of the hour that a
-- clock change adds or removes.
local now = os.date("*t")
local function noon(back)
  return os.time({ year = now.year, month = now.month, day = now.day - back, hour = 12 })
end
local function day(back) return os.date("%Y-%m-%d", noon(back)) end
local function dayMonth(t) return (os.date("%d %b", t):gsub("^0", "")) end
-- The same with the year after it when that isn't this year: "9 Dec 2025". Android keeps more
-- than 12 months, so two of its months can start on the same day of the same month.
local function dayMonthYear(t)
  if os.date("%Y", t) == os.date("%Y", noon(0)) then return dayMonth(t) end
  return dayMonth(t) .. os.date(" %Y", t)
end

-- The whole minutes of a time, for the charts' points: a screen reader says their numbers.
local function minutes(seconds) return math.floor(seconds / 60) end

-- The apps the cards follow, one a line: the package, the last day a card asked for it, and the
-- phone's name for it: "com.google.android.youtube<tab>2026-12-04<tab>YouTube". So a name found
-- once is found again on a day the app isn't used.
local follows = {}
local function saveFollows()
  local kept = {}
  for pkg, f in pairs(follows) do kept[#kept + 1] = pkg .. "\t" .. f.day .. "\t" .. f.name end
  table.sort(kept)
  store.set("follows", table.concat(kept, "\n"))
end
-- One no card asked for in the 30 days kept is dropped, with its days. A further card asks only when
-- the widgets page shows it, so a week away from that page must not cost its days.
local dropped = false
for pkg, d, name in (store.get("follows") or ""):gmatch("([^\t\n]+)\t(%d+%-%d+%-%d+)\t([^\n]*)") do
  if d >= day(KEEP - 1) then
    follows[pkg] = { day = d, name = name }
  else
    store.set("time:" .. pkg, nil)
    store.set("days:" .. pkg, nil)
    dropped = true
  end
end
if dropped then saveFollows() end

-- An app's seconds on each kept day: "2026-12-03=2124 2026-12-04=2831". Up to 1.11 they were minutes, kept
-- as "days:" and the package: an app without seconds yet has those, until its days are saved again.
local function daysOf(pkg)
  local days = {}
  local kept, unit = store.get("time:" .. pkg), 1
  if not kept then kept, unit = store.get("days:" .. pkg) or "", 60 end
  for d, n in kept:gmatch("(%d+%-%d+%-%d+)=(%d+)") do
    if d >= day(KEEP - 1) then days[d] = tonumber(n) * unit end
  end
  return days
end
local function saveDays(pkg, days)
  local kept = {}
  for back = KEEP - 1, 0, -1 do
    if days[day(back)] then kept[#kept + 1] = day(back) .. "=" .. math.floor(days[day(back)]) end
  end
  store.set("time:" .. pkg, table.concat(kept, " "))
  store.set("days:" .. pkg, nil)
end

-- Its hourly timer with no app followed and no card placed has nothing to keep or fill: it stops
-- before it reads the day's usage.
if started == "every" and next(follows) == nil and not (widget and allowed("widget")) then return end

-- Today's time in each app used a minute or more, the 30 used most. Nil without usage access.
local today = usage.today(30)
local function secondsOf(pkg)
  for _, a in ipairs(today.apps) do
    if a.pkg == pkg then return math.floor(a.seconds) end
  end
  -- Not among them: under a minute today.
  return 0
end

-- Its hourly timer: keep today's time in each app a card follows. Only the first card is
-- filled by it; with none placed, that is all.
if started == "every" then
  if today == nil then return end
  for pkg in pairs(follows) do
    local days = daysOf(pkg)
    days[day(0)] = secondsOf(pkg)
    saveDays(pkg, days)
  end
  if not (widget and allowed("widget")) then return end
end

local word = (args or {})[1]
-- The page: gui app-time, a tap on the card, or the page's Pick an app.
local paging = (started == nil or started == "action" or started == "page") and word == "app"
-- A tap on a card drawn before 1.2 ("days"), or a run by hand, logs what the card shows.
local logging = (started == nil and not paging) or (started == "action" and word == "days")

-- Nil without usage access or the switch: the card says so, and a tap opens the page, which says
-- what to do; where no page opens, the log does. The page is old after a minute, so it looks again
-- once you come back with access on.
if today == nil then
  if widget then
    widget.show{ title = "App time", icon = "timer", value = "–", label = "Needs usage access",
      tap = { args = "app", page = "plugin", label = "Show what to do" } }
  end
  local shown = paging and page.show{
    title = "App time",
    subtitle = "Needs usage access",
    refresh = { args = table.concat(args or {}, " ") },
    staleAfter = 60,
    cards = { { kind = "text", text = "Run " .. fmt.bold("allow usage") .. ", and turn on \"Your app usage\" on this plugin's sheet",
      caption = "Then pull down here to look again" } },
  }
  if not shown and (logging or paging) then
    log("App time needs usage access", "Run allow usage, and turn on \"Your app usage\" on this plugin's sheet")
  end
  return
end

-- The app named `wanted` (a name or a package): from today's apps, the apps followed before, or the
-- week's top apps, and with `wide` (for an app picked from the list) the months' too. Its package and
-- its name, or nil and the name when no app by that name has been used.
local function find(wanted, wide)
  local lower = wanted:lower()
  for _, a in ipairs(today.apps) do
    if a.app:lower() == lower or a.pkg == wanted then return a.pkg, a.app end
  end
  for pkg, f in pairs(follows) do
    if f.name:lower() == lower or pkg == wanted then return pkg, f.name end
  end
  for _, period in ipairs(wide and { "week", "month" } or { "week" }) do
    local s = usage.summary(period)
    for _, a in ipairs((s and s.top) or {}) do
      if a.app:lower() == lower or a.pkg == wanted then return a.pkg, a.app end
    end
  end
  -- A package name: words of letters and digits joined by dots, no spaces.
  if wanted:match("^[%a_][%w_]*%.[%w_.]*[%w_]$") then return wanted, wanted end
  return nil, wanted
end

-- The daily average of an app: Android's current week once it has run a day, else the weeks
-- Android keeps. Its words, and the week's summary.
local function averageOf(pkg)
  local average, averageLabel = nil, "Week average"
  local summary = usage.summary("week", pkg)
  if summary then
    for _, row in ipairs(summary.rows or {}) do
      if row.current then average = row.perDay end
    end
    if average == nil and summary.perDay then average, averageLabel = summary.perDay, "Daily average" end
  end
  return average, averageLabel, summary
end

-- How far today is over the average: "+12m". Under it there is nothing to say yet: the day isn't
-- over, and every morning would read as a good day.
local function over(seconds, average)
  if not average then return nil, nil end
  -- By whole minutes, as both are shown.
  local d = minutes(seconds) - minutes(average)
  if d > 0 then return "+" .. fmt.duration(d * 60), "up" end
  return nil, nil
end

-- The app's days in the log, with a bar for each of the last 7 days kept: where no page opens, a tap
-- on a card drawn before 1.2, and a run by hand.
local function logApp(pkg, name)
  local seconds = secondsOf(pkg)
  local average, averageLabel = averageOf(pkg)
  local days, rows = daysOf(pkg), {}
  for back = DAYS - 1, 0, -1 do
    local s = days[day(back)]
    if s then rows[#rows + 1] = { back == 0 and "Today" or os.date("%a", noon(back)), s, fmt.duration(s) } end
  end
  local body = average and (averageLabel .. ": " .. fmt.duration(average) .. " a day") or "No average from Android yet"
  if #rows > 1 then body = body .. "\n" .. fmt.bars(rows) end
  log(name .. " today: " .. fmt.duration(seconds), body)
end

-- Pick an app: a form of one app, from your apps. The picked app's page opens over this one, and
-- Back returns to it.
local pick = {
  label = "Pick an app", icon = "apps", args = "app", page = "plugin",
  form = { title = "Pick an app", fields = { { name = "app", kind = "app", label = "App" } } },
}

-- The page of the app `pkg` (named `name`): today's time with the week's average, a line of the
-- days kept (for an app a card follows), each named, a bar for each of Android's months and a
-- table of its weeks. A line and bars need two points: with fewer, their card is left out. Without
-- an app, a line that says how to pick one; with the name of an app not used today, a line that
-- says how the name is matched. Returns false where no page can open.
local function showPage(pkg, name)
  if not pkg and name then
    return page.show{
      title = name, subtitle = "Not used today",
      cards = { { kind = "text",
        text = "The name is matched to the apps used a minute or more today. A package name works too, such as com.google.android.youtube",
        caption = "Tap Pick an app to see its time, or change the card's app in its settings" } },
      buttons = { pick },
    }
  end
  if not pkg then
    return page.show{
      title = "App time", subtitle = "No app chosen",
      cards = { { kind = "list", items = {},
        empty = "Tap Pick an app to see its time, or set the card's app in its settings" } },
      buttons = { pick },
    }
  end
  local seconds = secondsOf(pkg)
  local average, averageLabel, weeks = averageOf(pkg)
  local delta, trend = over(seconds, average)
  local months = usage.summary("month", pkg)
  local more = {}
  if average then more[#more + 1] = { value = fmt.duration(average), label = averageLabel:lower() } end
  if months and months.perDay then more[#more + 1] = { value = "≈" .. fmt.duration(months.perDay), label = "month average" } end
  local cards = {
    {
      kind = "stat", size = "4x1", color = "info", value = fmt.duration(seconds), label = "Today",
      delta = delta, trend = trend, more = #more > 0 and more or nil,
    },
  }
  -- The days kept, for an app a card follows, each with its day's name and its time.
  if follows[pkg] then
    local days = daysOf(pkg)
    local points, names, words = {}, {}, {}
    for back = KEEP - 1, 0, -1 do
      local s = days[day(back)]
      if s then
        points[#points + 1] = minutes(s)
        names[#names + 1] = fmt.day(noon(back))
        words[#words + 1] = fmt.duration(s)
      end
    end
    if #points > 1 then
      cards[#cards + 1] = {
        kind = "chart", size = "4x2", style = "line", color = "info", points = points, min = 0,
        title = "Each day", labels = names, texts = words,
      }
    end
  end
  if months and #months.rows > 1 then
    local bars, names, words = {}, {}, {}
    for i, r in ipairs(months.rows) do
      bars[i] = minutes(r.perDay)
      names[i] = r.current and "Now" or dayMonthYear(r.from)
      words[i] = fmt.duration(r.perDay)
    end
    cards[#cards + 1] = {
      kind = "chart", size = "4x2", style = "bars", color = "info", points = bars, min = 0,
      title = "Months", label = "A day, by Android's months",
      labels = names, texts = words,
    }
  end
  if weeks and #weeks.rows > 0 then
    local n = #weeks.rows
    local rows = { { "Week", "Total", "A day" } }
    for i, r in ipairs(weeks.rows) do
      rows[n - i + 2] = {
        dayMonth(r.from) .. " – " .. (r.current and "now" or dayMonth(r.to)),
        fmt.duration(r.seconds), fmt.duration(r.perDay),
      }
    end
    cards[#cards + 1] = { kind = "table", title = "Weeks", rows = rows, header = true, align = "lrr" }
  end
  return page.show{
    title = name,
    subtitle = "Today, " .. os.date("%a ", noon(0)) .. dayMonth(noon(0)),
    refresh = { args = "app " .. pkg },
    -- Usage moves all the time: the page is old after 15 minutes, as the card is.
    staleAfter = 15 * 60,
    cards = cards,
    buttons = { pick },
  }
end

-- The card: the app its option names, its time today kept for the line, the app followed for the
-- hourly timer, and the widget. Returns the app's package and name; nil when the card has none, and
-- nil and the name when no app by that name was used today.
local function fillCard()
  -- The app the card follows: its own option on a further card, the plugin's on the first one.
  local wanted = (options.app or ""):gsub("^%s+", ""):gsub("%s+$", "")

  if wanted == "" then
    if widget then
      widget.show{ title = "App time", icon = "timer", value = "–", label = "Choose the app in the card's settings",
        tap = { args = "app", page = "plugin", label = "Show how to set the app" } }
    end
    if logging then
      log("No app chosen", "Set it in the card's settings, under This card\nOr run plugin set app-time app YouTube",
        { copy = "plugin set app-time app YouTube" })
    end
    return nil
  end

  local pkg, name = find(wanted, true)

  if not pkg then
    if widget then
      widget.show{ title = name, icon = "timer", value = "–", label = name .. " not used today",
        tap = { args = "app", page = "plugin", label = "Show what to do" } }
    end
    if logging then
      log("No app named " .. name .. " used today",
        "The name is matched to the apps used a minute or more today\n" ..
        "A package name works too, such as com.google.android.youtube")
    end
    return nil, name
  end

  -- Today's time, kept for the line, and the app followed for the hourly timer.
  local seconds = secondsOf(pkg)
  local days = daysOf(pkg)
  days[day(0)] = seconds
  saveDays(pkg, days)
  if not follows[pkg] or follows[pkg].day ~= day(0) or follows[pkg].name ~= name then
    follows[pkg] = { day = day(0), name = name:gsub("[\t\n]", " ") }
    saveFollows()
  end

  local average, averageLabel = averageOf(pkg)

  -- The line behind the value: the last 7 days kept, the oldest first. Two days at least make a line.
  local points = {}
  for back = DAYS - 1, 0, -1 do
    if days[day(back)] then points[#points + 1] = minutes(days[day(back)]) end
  end

  local delta, trend = over(seconds, average)

  if widget then
    widget.show{
      title = name, icon = "timer", color = "info",
      value = fmt.duration(seconds),
      label = name .. " today",
      delta = delta, trend = trend,
      more = average and { { value = fmt.duration(average), label = averageLabel } } or nil,
      points = #points > 1 and points or nil,
      -- The page of this app opens at once; where no page opens, the tap logs the app's days.
      tap = { args = "app " .. pkg, page = "plugin", label = "Show the app's time" },
      -- Usage moves all the time: a new look when the card shows after 15 minutes.
      staleAfter = 15 * 60,
    }
  end
  return pkg, name
end

-- The page: of the app picked on it, of the app in the words (a card's tap), or of the card's app
-- (gui app-time: the first card's). A tap fills its card too; a tap on the page doesn't, and finds
-- the card's app by its option. An app picked on the page isn't followed, and the card keeps its app.
if paging then
  local cardPkg, cardName
  if started ~= "page" then
    cardPkg, cardName = fillCard()
  else
    local wanted = (options.app or ""):gsub("^%s+", ""):gsub("%s+$", "")
    if wanted ~= "" then cardPkg, cardName = find(wanted) end
  end
  local picked = (event and event.values and event.values.app) or (args or {})[2]
  local pkg, name = cardPkg, cardName
  if picked then
    local found, foundName = find(picked, true)
    pkg, name = found or picked, foundName
  end
  if showPage(pkg, name) then return end
  if pkg then return logApp(pkg, name) end
  if name then
    return log("No app named " .. name .. " used today",
      "The name is matched to the apps used a minute or more today\n" ..
      "A package name works too, such as com.google.android.youtube")
  end
  return log("No app chosen", "Set it in the card's settings, under This card\nOr run plugin set app-time app YouTube",
    { copy = "plugin set app-time app YouTube" })
end

local pkg, name = fillCard()
if logging and pkg then logApp(pkg, name) end
