-- @title Public holidays
-- @icon calendar
-- @desc The next public holidays of a country: holidays [code], without one its country option. Its page counts down to the next one and lists the year ahead
-- @author Kolahal
-- @version 1.8
-- @command
-- @usage [<country code>]
-- @page
-- @at 07:00
-- @tags holidays, calendar
-- @requires 0.5.38
-- @option country "" The two-letter country code when you type none: US, GB, DE, FR…
-- @uses internet
-- @connects date.nager.at
-- @service Nager.Date
-- @terms https://nagerholidays.com/legal/termsofservice
-- @content data
--
-- Talks to: date.nager.at (free, no key). A country is its two-letter code: US, GB, DE, FR… Not
-- every country has its holidays there: India doesn't. `holidays GB` lists the next ones, lined up
-- with how far off each is. With its country option set (`plugin set holidays country GB`),
-- `holidays` alone is enough, and on a timer it pins the next holiday in the header.
-- `gui holidays` opens its page, under the country's name: a countdown to the next holiday, with
-- its name and day, and a row for each holiday of the year ahead with its day, and the regions that
-- have it when not all do (BW, BY). Its Country button shows another country's, and keeps it while the
-- country option is empty; a drag down at the top looks again.
-- It asks the site twice a day at most, and without internet shows the days it had last.

local function trim(s) return (s:gsub("^%s+", ""):gsub("%s+$", "")) end

local started = event and event.name
-- The country picked with the page's Country button, nil in other runs.
local picked = event and event.values and event.values.country

-- A failure: what didn't work, in the theme's bad colour, and why under it. From the Country
-- button, the sheet stays open and says why, under the field when the country is at fault.
local function fail(what, why, field)
  if picked then return form.error(why, field) end
  log(fmt.color("bad", what), why)
end

local line = trim(argline or "")

-- The default country was saved with --default before it was an option.
local saved = line:match("^%-%-default%s+(%S+)$")
if saved then
  return log(fmt.color("muted", "The default country is an option now: plugin set holidays country " .. saved:upper()))
end

-- The Country button runs with "country", and the picked country takes its place.
if line == "country" then line = trim(picked or "") end
local code = line
if code == "" then code = trim(options.country or "") end
-- A country saved with --default still counts until the option is set.
if code == "" then code = store.get("country") or "" end
code = code:upper()

-- The page's Country button: a form of one field, the country's two letters.
local function countryButton(current)
  return {
    label = "Country", icon = "globe", args = "country",
    form = { title = "Country", fields = { { name = "country", kind = "text", label = "Country code", hint = "GB, US, DE, FR", max = 2, value = current } } },
  }
end

-- Where a page can open: a run you start (gui holidays; a typed command gets none) or a tap on it.
local paging = started == nil or started == "page"

if not code:match("^%a%a$") then
  if picked then return form.error("Two letters, as in US, GB, DE or FR", "country") end
  -- Its daily run has nothing to look up yet, and doesn't say so each morning.
  if started == "at" then return end
  if paging and page.show{
    title = "Holidays",
    cards = { { kind = "list", items = {}, empty = "No country yet. Tap Country to pick one" } },
    buttons = { countryButton(nil) },
  } then return end
  return log(fmt.color("muted", "Usage: holidays <country code>, or plugin set holidays country <code> to keep one"), "Two letters, as in US, GB, DE or FR")
end

-- The answer is kept for 12 hours: holidays don't move. Refresh asks again. Without internet, or when
-- the site has a problem, the last answer that was kept shows, however old: its past days are left out below.
local address = "https://date.nager.at/api/v3/NextPublicHolidays/" .. code
local again = started == "page" and event.label == "Refresh"
local ok, r = pcall(http.cached, address, again and 0 or 12 * 3600)
if not ok or r.status >= 500 then
  local okKept, kept = pcall(http.cached, address, 400 * 86400)
  if okKept and kept.ok then ok, r = true, kept end
end
if not ok then return fail("No holidays", "Network error: " .. tostring(r)) end
if r.status == 404 then return fail("No holidays", "date.nager.at doesn't know the country " .. code, "country") end
-- A country it doesn't have holidays for (India, for one) comes back empty.
if r.status == 204 or (r.ok and (r.body or "") == "") then return fail("No holidays", "date.nager.at has no holidays for " .. code, "country") end
if not r.ok then return fail("No holidays", "date.nager.at answered HTTP " .. tostring(r.status)) end

local okJson, list = pcall(json.decode, r.body or "")
if not okJson or type(list) ~= "table" then return fail("No holidays", "date.nager.at sent something unexpected") end
if #list == 0 then
  if picked then return form.error("No holidays ahead for " .. code, "country") end
  return log(fmt.color("muted", "No holidays ahead for " .. code))
end

local DAY = 86400
-- Local noon: a date compared at noon isn't moved by a daylight-saving change.
local function noon(y, m, d) return os.time({ year = y, month = m, day = d, hour = 12 }) end
local now = os.date("*t")
local today = noon(now.year, now.month, now.day)

-- The regions that have a holiday when not the whole country does, from their codes ("DE-BW"):
-- "only BW, BY, ST", or "only 10 regions" from seven on. Nil for the whole country.
local function regionsOf(h)
  if h.global ~= false or type(h.counties) ~= "table" or #h.counties == 0 then return nil end
  if #h.counties > 6 then return "only " .. #h.counties .. " regions" end
  local names = {}
  for i, c in ipairs(h.counties) do names[i] = (tostring(c):gsub("^%a+%-", "")) end
  return "only " .. table.concat(names, ", ")
end

-- Every holiday of the year ahead, as rows: the date at noon and at its midnight, the holiday's
-- own name and its English one, and how far off it is.
local rows = {}
for _, h in ipairs(list) do
  local y, m, d = (h.date or ""):match("^(%d+)-(%d+)-(%d+)$")
  if y then
    y, m, d = tonumber(y), tonumber(m), tonumber(d)
    local t = noon(y, m, d)
    local name = h.localName or h.name or "?"
    -- The site's day is UTC's: early in the day in Asia and Australia it still sends yesterday's holiday.
    if t >= today then rows[#rows + 1] = {
      regions = regionsOf(h),
      t = t, starts = os.time({ year = y, month = m, day = d, hour = 0 }),
      on = os.date("%a %d %b", t), own = name, english = (h.name and h.name ~= name) and h.name or nil,
      days = math.floor(os.difftime(t, today) / DAY + 0.5),
      dayMonth = d .. " " .. os.date("%b", t), weekday = os.date("%A", t),
    } end
  end
end
if #rows == 0 then return fail("No holidays", "No holidays ahead for " .. code) end
-- A country picked on the page is kept while the option is empty, so the page opens on it again.
if picked and trim(options.country or "") == "" then store.set("country", code) end
-- The name with its English one when it differs: "Fête nationale (National Day)".
local function fullName(row) return row.english and (row.own .. " (" .. row.english .. ")") or row.own end
-- With the regions that have it, when not all do: "Heilige Drei Könige (Epiphany), only BW, BY, ST".
local function withRegions(text, row) return row.regions and (text .. ", " .. row.regions) or text end

-- The country's name, "Germany", from date.nager.at, kept for a month; its code where that fails.
local function countryName()
  local okInfo, info = pcall(http.cached, "https://date.nager.at/api/v3/CountryInfo/" .. code, 30 * DAY)
  if not okInfo or not info.ok then return code end
  local okName, data = pcall(json.decode, info.body or "")
  return okName and type(data) == "table" and type(data.commonName) == "string" and data.commonName or code
end

-- The page: a countdown to the next holiday, with its name and day, and a row for each holiday of
-- the year ahead, its English name under its own and its day at the end.
if paging then
  local first = rows[1]
  local items = {}
  for i, row in ipairs(rows) do items[i] = { title = row.own, detail = row.english and withRegions(row.english, row) or (row.regions and (row.regions:gsub("^o", "O"))) or nil, trailing = fmt.day(row.t) } end
  if page.show{
    title = "Holidays",
    subtitle = countryName(),
    refresh = { args = code },
    -- Holidays don't move: the page is old after a day.
    staleAfter = DAY,
    cards = {
      { kind = "countdown", size = "4x1", icon = "calendar", label = withRegions(first.days > 0 and (first.own .. ", " .. fmt.day(first.t)) or first.own, first),
        style = "days", reached = "Today", to = first.starts },
      { kind = "list", title = "The year ahead", badge = tostring(#rows), items = items },
    },
    buttons = { countryButton(code) },
  } then return end
end

local function inDays(days)
  if days == 0 then return "today" end
  if days == 1 then return "tomorrow" end
  return "in " .. days .. " days"
end

-- One line: the next holiday in big numbers (the days to it large, coloured when it's this week,
-- with its name under them, then its date and weekday), and the next few in a table.
local MAX = 8
local first = rows[1]
local function soon(days, text) return days <= 7 and fmt.color("warn", text) or text end
local count, under
if first.days == 0 then
  count, under = "Today", withRegions(fullName(first), first)
else
  count, under = tostring(first.days), (first.days == 1 and "day to " or "days to ") .. withRegions(fullName(first), first)
end
local body = { fmt.stats({ { soon(first.days, count), under }, { first.dayMonth, first.weekday } }) }
if rows[2] then
  local rest = {}
  for i = 2, math.min(MAX, #rows) do rest[#rest + 1] = { rows[i].on, soon(rows[i].days, withRegions(fullName(rows[i]), rows[i])), soon(rows[i].days, inDays(rows[i].days)) } end
  body[#body + 1] = fmt.table(rest, { align = "llr" })
end
log("Holidays in " .. code, table.concat(body, "\n"))

-- The next holiday in the header, for the country you typed or the timer's.
status(withRegions(fullName(first) .. " " .. inDays(first.days), first))
