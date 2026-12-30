-- wallhaven.lua: a wallpaper from wallhaven.cc, a new one each day.
-- @command
-- @desc Sets a wallpaper from wallhaven.cc once a day, or now with wallhaven: from the top list or at random, for the words you choose. No account needed, and only pictures marked safe. Its page shows a picture before you set it
-- @title Wallhaven
-- @icon wallpaper
-- @author Kolahal
-- @version 1.2
-- @requires 1.13.0
-- @page browse
-- @every 1d
-- @on wifi
-- @uses internet, wallpaper, files
-- @option search "" What to look for, such as mountains or "night city"; empty: anything
-- @option pick top|random From the top list, or any picture at random
-- @option screen lock|home|both Which screen gets it: the lock screen, the home screen or both
-- @option keep off|on Keep a copy: also saves each picture in the plugin's folder
-- @option wifi_only on|off Wi-Fi only: does nothing on mobile data
-- @connects wallhaven.cc w.wallhaven.cc th.wallhaven.cc
-- @service Wallhaven
-- @terms https://wallhaven.cc/terms
-- @content people
-- @tags wallpaper, wallhaven, pictures, lock screen
--
-- Usage:
--   wallhaven              a new wallpaper now
--   gui wallhaven          a page of the pictures it finds, to see one before you set it
--   gui wallhaven recent   the last 20 it set
--
-- It asks wallhaven.cc for tall pictures, and sets one that it hasn't set lately. The log says which,
-- and a tap on that line opens the picture's page on Wallhaven. Android can't give back the
-- wallpaper you had before.
--
-- The page shows one picture of the same search at a time, whole, with its size. Set asks for the
-- lock screen, the home screen or both. The arrows go through the pictures found, which are kept for
-- a day: only after the last one does Next ask Wallhaven for more. Refresh searches again. Recent
-- lists the wallpapers it set; a long-press on one has Set again and Open on Wallhaven. The page
-- loads each picture in full, up to 10 MB, and a small preview of a larger one.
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
-- With Wi-Fi only on, the page loads no pictures on mobile data, and a daily run without Wi-Fi waits:
-- the plugin catches up when the phone next connects to Wi-Fi. At other times that event does nothing.

local API = "https://wallhaven.cc/api/v1/search"
-- At most 20 MB a picture, and 50 megapixels, which take a lot of memory to show.
local MAX_BYTES = 20 * 1000 * 1000
local MAX_PIXELS = 50 * 1000 * 1000
-- How many of the last pictures it doesn't set again while there are others.
local REMEMBERED = 20
-- The largest picture file that Kolahal shows on a page: 10 MB, of 1024 by 1024 bytes.
local MAX_SHOWN = 10 * 1024 * 1024
-- How long the page keeps the pictures of a search, in seconds.
local KEPT = 86400

-- Started by you (nil, "page" from its page, or "action" from a button), not by a timer.
local byHand = event == nil or event.name == "page" or event.name == "action"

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

-- "2304 × 4096", in pixels.
local function shape(p) return string.format("%.0f × %.0f", p.w, p.h) end

local function pageOf(id) return "https://wallhaven.cc/w/" .. id end

-- What to do: nil sets a new wallpaper, and the rest is for the page.
--   browse [new|more|<id>]   the picture seen last; after a new search; the first of more; that one
--   recent                   the wallpapers it set
--   set <id>                 sets that one, on the screen that the form gives
local cmd, which = args[1], args[2]
local where = event and event.values and event.values.where
if cmd and cmd ~= "browse" and cmd ~= "recent" and not (cmd == "set" and which and where) then
  return log(fmt.color("muted", "Usage: wallhaven"),
    "Sets a new wallpaper now\nWords to look for go in its search option: plugin set wallhaven search mountains")
end

local network = device.network()
local notOnWifi = options.wifi_only ~= "off" and network ~= "wifi" and network ~= "eth"

-- ---------------------------------------------------------------- the pictures it set

-- The newest first: { id, path, thumb, w, h, bytes, at }. Up to 1.1 only their ids were kept, with
-- spaces between, and such a picture has only its id here too.
local recent, isRecent = {}, {}
local kept = store.get("recent") or ""
if kept:match("^%[") then
  recent = json.decode(kept)
else
  for id in kept:gmatch("%S+") do recent[#recent + 1] = { id = id } end
end
for _, p in ipairs(recent) do isRecent[p.id] = true end

-- ---------------------------------------------------------------- the page

-- The form that asks for the screen, starting at the option's. A tap on a screen sets the picture.
local screen = (options.screen == "home" or options.screen == "both") and options.screen or "lock"
local function setForm(title)
  return { title = title, fields = { {
    name = "where", kind = "choice", label = "Screen", value = screen,
    choices = {
      { value = "lock", label = "Lock screen" },
      { value = "home", label = "Home screen" },
      { value = "both", label = "Both" },
    },
  } } }
end

-- Shows [p], a page, with its two views, or writes it to the log where no page opens.
local function show(p)
  p.title = "Wallhaven"
  p.views = {
    { label = "Browse", args = "browse", on = cmd ~= "recent" },
    { label = "Recent", args = "recent", on = cmd == "recent" },
  }
  if not page.show(p) then page.log(p) end
end

if cmd == "recent" then
  local rows = {}
  for i, p in ipairs(recent) do
    local open = { label = "Open on Wallhaven", url = pageOf(p.id) }
    rows[i] = { title = p.id, detail = "Set before version 1.2", tap = open, menu = { open } }
    if p.path then
      rows[i].detail = shape(p) .. ", " .. size(p.bytes)
      rows[i].trailing = fmt.ago(p.at)
      rows[i].image = not notOnWifi and p.thumb or nil
      rows[i].menu = { { label = "Set again", args = "set " .. p.id, form = setForm("Set again") }, open }
    end
  end
  return show{
    subtitle = #rows > 0 and "Recently set" or nil,
    cards = { { kind = "list", items = rows, empty = "No wallpapers yet. Set one in Browse" } },
    refresh = { args = "recent" },
  }
end

-- ---------------------------------------------------------------- before any request

-- Both are needed whatever the options say, so nothing is downloaded without them. The page only
-- looks, until you set a picture.
for _, need in ipairs{ { "internet", "Internet" }, { "wallpaper", "Change your wallpaper" } } do
  if not allowed(need[1]) and not (cmd == "browse" and need[1] == "wallpaper") then
    local allow = "plugin allow wallhaven " .. need[1]
    return fail(need[2] .. " is off for this plugin", { "To allow it: " .. allow }, allow)
  end
end

if network == "offline" then
  return fail("No network", { cmd == "browse" and "Connect to the internet, then try again" or "The wallpaper stays as it is" })
end
if notOnWifi then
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

-- Asks Wallhaven for the search's pictures; [more] is what to add to its address. Returns those of
-- the right size, and the answer's meta: its page, the last page, and the seed of a random order.
-- Returns nil when it failed, which is then in the log.
local function search(more)
  local sent, r = pcall(http.request, { url = url .. (more or "") })
  if not sent then return fail("Couldn't reach Wallhaven", { why(r) }) end
  if not r.ok then return refused(r) end
  local read, answer = pcall(json.decode, r.body)
  if not read or type(answer) ~= "table" or type(answer.data) ~= "table" then
    return fail("Wallhaven's answer couldn't be read", { "Try again later" })
  end
  local found = {}
  for _, p in ipairs(answer.data) do
    local bytes, w, h = tonumber(p.file_size) or 0, tonumber(p.dimension_x) or 0, tonumber(p.dimension_y) or 0
    if p.id and bytes <= MAX_BYTES and w * h <= MAX_PIXELS and tostring(p.path):match("^https://w%.wallhaven%.cc/") then
      local thumbs = type(p.thumbs) == "table" and p.thumbs or {}
      found[#found + 1] = { id = p.id, path = p.path, thumb = thumbs.small, preview = thumbs.original, w = w, h = h, bytes = bytes }
    end
  end
  return found, type(answer.meta) == "table" and answer.meta or {}
end

local function nothingFound()
  local hints = {}
  if words ~= "" then hints[1] = "Try other words, or fewer: plugin set wallhaven search mountains" end
  if top then hints[#hints + 1] = "Or look beyond the top list: plugin set wallhaven pick random" end
  if #hints == 0 then hints[1] = "Try again later" end
  return fail(words == "" and "No picture found" or "No picture found for " .. words, hints)
end

-- ---------------------------------------------------------------- one picture on the page

-- The last search: { url, at, page, last, seed, pictures }. Another search has another address.
local answer = json.decode(store.get("answer") or "{}")

if cmd == "browse" then
  local old = answer.url ~= url or (not which and os.time() - answer.at > KEPT)
  local id = which or store.get("seen")
  if old or which == "new" then
    local found, meta = search()
    if not found then return end
    if #found == 0 then return nothingFound() end
    answer = { url = url, at = os.time(), page = 1, last = tonumber(meta.last_page) or 1, seed = meta.seed, pictures = found }
    id = nil
  elseif which == "more" then
    local has, from = {}, #answer.pictures
    for _, p in ipairs(answer.pictures) do has[p.id] = true end
    -- The list may have moved on since: a page with nothing new is passed over.
    while #answer.pictures == from and answer.page < answer.last do
      -- The seed keeps a random order the same from page to page.
      local seed = answer.seed and "&seed=" .. answer.seed or ""
      local found = search(string.format("&page=%.0f%s", answer.page + 1, seed))
      if not found then return end
      answer.page = answer.page + 1
      for _, p in ipairs(found) do
        if not has[p.id] then answer.pictures[#answer.pictures + 1] = p end
      end
    end
    id = answer.pictures[math.min(from + 1, #answer.pictures)].id
  end
  if old or which == "new" or which == "more" then store.set("answer", json.encode(answer)) end

  local n = 1
  for i, p in ipairs(answer.pictures) do if p.id == id then n = i end end
  local p, before, after = answer.pictures[n], answer.pictures[n - 1], answer.pictures[n + 1]
  store.set("seen", p.id)
  local function to(i, what) return { label = "Picture " .. i, args = "browse " .. what } end
  local large = p.bytes > MAX_SHOWN and p.preview
  return show{
    subtitle = "Picture " .. n .. ", " .. (top and "top list" or "random") .. (words ~= "" and " for " .. words or ""),
    cards = { {
      kind = "image", size = "4x4", fit = "fit", image = large or p.path,
      alt = "Wallpaper " .. p.id .. " on Wallhaven",
      caption = shape(p) .. " pixels, " .. size(p.bytes) .. (large and ", small preview" or ""),
      tap = { label = "Open on Wallhaven", url = pageOf(p.id) },
    } },
    buttons = { { label = "Set", icon = "wallpaper", args = "set " .. p.id, form = setForm("Set as wallpaper") } },
    previous = before and to(n - 1, before.id) or nil,
    next = after and to(n + 1, after.id) or answer.page < answer.last and to(n + 1, "more") or nil,
    refresh = { args = "browse new" }, staleAfter = KEPT,
  }
end

-- ---------------------------------------------------------------- which picture to set

local picture
if cmd == "set" then
  screen = where
  for _, list in ipairs{ recent, answer.pictures or {} } do
    for _, p in ipairs(list) do if p.id == which and p.path then picture = p end end
  end
  if not picture then return fail("That picture is no longer kept", { "Refresh the page, then set one" }) end
else
  local found = search()
  if not found then return end
  if #found == 0 then return nothingFound() end
  -- The ones not set lately, and all but the last one.
  local fresh, others = {}, {}
  for _, p in ipairs(found) do
    if not isRecent[p.id] then fresh[#fresh + 1] = p end
    if not recent[1] or p.id ~= recent[1].id then others[#others + 1] = p end
  end
  if #others == 0 then
    if byHand then log(words == "" and "No other picture found" or "No other picture found for " .. words, "The wallpaper stays as it is") end
    return
  end
  local choice = #fresh > 0 and fresh or others
  picture = choice[math.random(#choice)]
end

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
wallpaper.set(file.file, { where = screen })

-- First among those it set, and only once.
local now = { {
  id = picture.id, path = picture.path, thumb = picture.thumb,
  w = picture.w, h = picture.h, bytes = picture.bytes, at = os.time(),
} }
for _, p in ipairs(recent) do
  if p.id ~= picture.id and #now < REMEMBERED then now[#now + 1] = p end
end
store.set("recent", json.encode(now))
store.set("skipped", nil)

-- On the page, which stays as it is, the first line shows as a message.
local WHERE = { lock = "New lock screen wallpaper", home = "New home screen wallpaper", both = "New wallpaper on both screens" }
local link = pageOf(picture.id)
local lines = { "wallhaven.cc/w/" .. picture.id .. ", " .. shape(picture) .. ", " .. size(file.size or picture.bytes) }
if notKept then
  lines[#lines + 1] = fmt.color("warn", "The copy wasn't kept: " .. notKept)
  lines[#lines + 1] = "Check A folder for its files: Plugins → wallhaven"
elseif options.keep == "on" then
  lines[#lines + 1] = "Kept as " .. name
end
log(WHERE[screen], table.concat(lines, "\n"), { url = link, copy = link })
