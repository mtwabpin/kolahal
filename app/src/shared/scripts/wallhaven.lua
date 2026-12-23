-- wallhaven.lua: a wallpaper from wallhaven.cc, a new one each day.
-- @command
-- @desc Sets a wallpaper from wallhaven.cc once a day, or now with wallhaven: from the top list or at random, for the words you choose. No account needed, and only pictures marked safe
-- @title Wallhaven
-- @icon wallpaper
-- @author Kolahal
-- @version 1.1
-- @requires 1.13.0
-- @every 1d
-- @on wifi
-- @uses internet, wallpaper, files
-- @option search "" What to look for, such as mountains or "night city"; empty: anything
-- @option pick top|random From the top list, or any picture at random
-- @option screen lock|home|both Which screen gets it: the lock screen, the home screen or both
-- @option keep off|on Keep a copy: also saves each picture in the plugin's folder
-- @option wifi_only on|off Wi-Fi only: does nothing on mobile data
-- @connects wallhaven.cc w.wallhaven.cc
-- @service Wallhaven
-- @terms https://wallhaven.cc/terms
-- @content people
-- @tags wallpaper, wallhaven, pictures, lock screen
--
-- Usage:
--   wallhaven          a new wallpaper now
--
-- It asks wallhaven.cc for tall pictures, and sets one that it hasn't set lately. The log says which,
-- and a tap on that line opens the picture's page on Wallhaven. Android can't give back the
-- wallpaper you had before.
--
-- The top list is the last month's, or the last year's when you set words to look for. It asks only
-- for pictures that Wallhaven marks as safe (SFW) in its General and Anime categories, of at least
-- 1440 by 2560 pixels, and takes none over 20 MB. Your words are sent to Wallhaven, and nothing else
-- about you.
--
-- To keep each picture, set the keep option to on, and switch on A folder for its files on this
-- plugin's sheet, which asks for the folder. Copies have names such as wallhaven-abc123.jpg. Without
-- a copy the plugin doesn't need that switch, and with it off the wallpaper is set all the same.
--
-- With Wi-Fi only on, a daily run without Wi-Fi waits: the plugin catches up when the phone next
-- connects to Wi-Fi. At other times that event does nothing.

local API = "https://wallhaven.cc/api/v1/search"
-- At most 20 MB a picture, and 50 megapixels, which take a lot of memory to show.
local MAX_BYTES = 20 * 1000 * 1000
local MAX_PIXELS = 50 * 1000 * 1000
-- How many of the last pictures it doesn't set again while there are others.
local REMEMBERED = 20

-- Started by you (nil, or "action" from a button), not by a timer.
local byHand = event == nil or event.name == "action"

-- The phone has just connected to Wi-Fi: only a daily run that was skipped is made up for.
if event and event.name == "wifi" and not store.get("skipped") then return end

-- A failure in the log: [hints] go under the first line, one to a line; Copy gives [copy].
local function fail(what, hints, copy)
  log(fmt.color("bad", what), table.concat(hints, "\n"), copy and { copy = copy } or nil)
end

-- The first line of an error, without the place in this file that it may start with.
local function why(e)
  return (tostring(e):gsub("^[%w_-]+:%d+: ", ""):match("^[^\n]*"))
end

-- [n] bytes as people read them: 34 KB, 1.4 MB. The space keeps the number and its unit on one line.
local function size(n)
  if n < 1000 * 1000 then return string.format("%d\u{A0}KB", math.floor(n / 1000 + 0.5)) end
  return string.format("%.1f\u{A0}MB", n / (1000 * 1000))
end

-- A part of an address: letters, digits and - . _ ~ as they are, the rest %XX.
local function encoded(part)
  return (part:gsub("[^%w%-%._~]", function(c) return string.format("%%%02X", c:byte()) end))
end

-- Says what went wrong with an answer that isn't ok.
local function refused(r)
  if r.status == 429 then
    return fail("Wallhaven has had too many requests", { "Wait a minute, then try again" })
  end
  fail("HTTP " .. r.status .. " from Wallhaven", { "Try again later" })
end

if argline and argline:match("%S") then
  return log(fmt.color("muted", "Usage: wallhaven"),
    "Sets a new wallpaper now\nWords to look for go in its search option: plugin set wallhaven search mountains")
end

-- ---------------------------------------------------------------- before any request

-- Both are needed whatever the options say, so nothing is downloaded without them.
for _, need in ipairs{ { "internet", "Internet" }, { "wallpaper", "Change your wallpaper" } } do
  if not allowed(need[1]) then
    local allow = "plugin allow wallhaven " .. need[1]
    return fail(need[2] .. " is off for this plugin", { "To allow it: " .. allow }, allow)
  end
end

local network = device.network()
if network == "offline" then
  return fail("No network", { "The wallpaper stays as it is" })
end
if options.wifi_only ~= "off" and network ~= "wifi" and network ~= "eth" then
  if byHand then
    local set = "plugin set wallhaven wifi_only off"
    log("Skipped: not on Wi-Fi", "To use mobile data too: " .. set, { copy = set })
  else
    store.set("skipped", "1")
  end
  return
end

-- ---------------------------------------------------------------- the search

local words = (options.search or ""):match("^%s*(.-)%s*$")
local top = options.pick ~= "random"

-- purity=100 is safe pictures only; categories=110 is General and Anime.
local url = API .. "?purity=100&categories=110&ratios=9x16,10x16,9x18,9x20&atleast=1440x2560"
if top then
  url = url .. "&sorting=toplist&topRange=" .. (words == "" and "1M" or "1y")
else
  url = url .. "&sorting=random"
end
if words ~= "" then url = url .. "&q=" .. encoded(words) end

local sent, r = pcall(http.request, { url = url })
if not sent then return fail("Couldn't reach Wallhaven", { why(r) }) end
if not r.ok then return refused(r) end
local read, answer = pcall(json.decode, r.body)
if not read or type(answer) ~= "table" or type(answer.data) ~= "table" then
  return fail("Wallhaven's answer couldn't be read", { "Try again later" })
end

-- The pictures it set last, the newest first.
local recent, isRecent = {}, {}
for id in (store.get("recent") or ""):gmatch("%S+") do
  recent[#recent + 1] = id
  isRecent[id] = true
end

-- Those of the right size: the ones not set lately, and all but the last one.
local found, fresh, others = 0, {}, {}
for _, p in ipairs(answer.data) do
  local bytes, pixels = tonumber(p.file_size) or 0, (tonumber(p.dimension_x) or 0) * (tonumber(p.dimension_y) or 0)
  if p.id and bytes <= MAX_BYTES and pixels <= MAX_PIXELS and tostring(p.path):match("^https://w%.wallhaven%.cc/") then
    found = found + 1
    if not isRecent[p.id] then fresh[#fresh + 1] = p end
    if p.id ~= recent[1] then others[#others + 1] = p end
  end
end

if found == 0 then
  local hints = {}
  if words ~= "" then hints[1] = "Try other words, or fewer: plugin set wallhaven search mountains" end
  if top then hints[#hints + 1] = "Or look beyond the top list: plugin set wallhaven pick random" end
  if #hints == 0 then hints[1] = "Try again later" end
  return fail(words == "" and "No picture found" or "No picture found for " .. words, hints)
end
if #others == 0 then
  if byHand then log(words == "" and "No other picture found" or "No other picture found for " .. words, "The wallpaper stays as it is") end
  return
end
local choice = #fresh > 0 and fresh or others
local picture = choice[math.random(#choice)]

-- ---------------------------------------------------------------- the picture

-- Its name on Wallhaven, such as wallhaven-abc123.jpg.
local name = picture.path:match("[^/]+$")

-- Downloads the picture: [save] is a name in the plugin's folder, or true for a file of this run only.
local function download(save)
  return pcall(http.request, { url = picture.path, save = save, timeout = 60 })
end

-- A copy needs the folder. Listing it first tells whether it can be used, before anything is downloaded.
local notKept
local got, file
if options.keep == "on" then
  local open, e = pcall(files.list)
  if open then
    got, file = download(name)
    if not got then notKept = why(file) end
  else
    notKept = why(e)
  end
end
-- Without a copy, or when it couldn't be saved.
if not got then got, file = download(true) end
if not got then return fail("Couldn't download the picture", { why(file) }) end
if not file.ok then return refused(file) end

-- An error here ends the run with Kolahal's own words, which say what to do.
local screen = (options.screen == "home" or options.screen == "both") and options.screen or "lock"
wallpaper.set(file.file, { where = screen })

table.insert(recent, 1, picture.id)
store.set("recent", table.concat(recent, " ", 1, math.min(#recent, REMEMBERED)))
store.set("skipped", nil)

local WHERE = { lock = "New lock screen wallpaper", home = "New home screen wallpaper", both = "New wallpaper on both screens" }
local page = "https://wallhaven.cc/w/" .. picture.id
local shape = string.format("%.0f × %.0f", picture.dimension_x, picture.dimension_y)
local lines = { "wallhaven.cc/w/" .. picture.id .. ", " .. shape .. ", " .. size(file.size or picture.file_size) }
if notKept then
  lines[#lines + 1] = fmt.color("warn", "The copy wasn't kept: " .. notKept)
  lines[#lines + 1] = "Check A folder for its files: Plugins → wallhaven"
elseif options.keep == "on" then
  lines[#lines + 1] = "Kept as " .. name
end
log(WHERE[screen], table.concat(lines, "\n"), { url = page, copy = page })
