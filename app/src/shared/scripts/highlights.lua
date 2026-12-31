-- highlights.lua: a quote from your books on the lock screen, another one each day. No network.
-- @command
-- @desc A quote from a book on your lock screen, another one each day: a short one under hills, a long one on a plain page. A page with each quote whole
-- @usage [<number>] | wallpaper [<number>] | daily on|off
-- @title Highlights
-- @icon format_quote
-- @author Kolahal
-- @version 1.1
-- @page
-- @shaders hills, page
-- @every 12h
-- @uses wallpaper, schedule
-- @tags quote, book, reading, highlight, lock screen, wallpaper
-- @requires 1.26.0
--
-- Usage:
--   highlights                 today's quote in the log
--   highlights 3               the third quote
--   highlights wallpaper       today's quote as the wallpaper
--   highlights wallpaper 3     one quote as the wallpaper
--   highlights daily on        each day's quote as the wallpaper, until highlights daily off
--   gui highlights             today's quote on its page
--
-- A short quote stands under hills, which look different from one quote to the next. A long one has a plain page to
-- itself, in letters as large as fit, and a very long one ends at a whole sentence there: its page here always has all
-- of it. The home screen gets the same picture without words.
--
-- The quotes are in QUOTES below, as JSON: a list of { "book", "author", "text" }. Put yours in their place. A long quote
-- may go on over several lines, which are joined with spaces. A line break to keep is \n. The daily order mixes the books,
-- and every quote comes before any comes again.
--
-- Set as wallpaper changes the lock screen and the home screen. Android can't give back the wallpaper you had before.
-- Change wallpaper daily is off until you switch it on. It then sets today's quote at once, and each new day's a little
-- after midnight. The picture has your theme's colors, dark or light, as they are when it is made.
--
-- A Pixel can show a large clock in the middle of its lock screen, over the quote. Choose the small clock for it, in
-- Wallpaper & style.
--
-- It needs Android 13 for the wallpaper. It uses wallpaper to set the picture, and schedule for the daily change. It asks
-- for each when you first use it.

local QUOTES = json.decode((([==[
[
  { "book": "Walden", "author": "Henry David Thoreau",
    "text": "Our life is frittered away by detail." },
  { "book": "Walden", "author": "Henry David Thoreau",
    "text": "I went to the woods because I wished to live deliberately, to front only the essential facts of life, and
      see if I could not learn what it had to teach, and not, when I came to die, discover that I had not lived." },
  { "book": "Walden", "author": "Henry David Thoreau",
    "text": "Rather than love, than money, than fame, give me truth." },
  { "book": "Meditations", "author": "Marcus Aurelius",
    "text": "Such as are thy habitual thoughts, such also will be the character of thy mind; for the soul is dyed by
      the thoughts." },
  { "book": "Meditations", "author": "Marcus Aurelius",
    "text": "Let not future things disturb thee, for thou wilt come to them, if it shall be necessary, having with
      thee the same reason which now thou usest for present things." },
  { "book": "Moby-Dick", "author": "Herman Melville",
    "text": "It is not down in any map; true places never are." },
  { "book": "Moby-Dick", "author": "Herman Melville",
    "text": "Call me Ishmael. Some years ago—never mind how long precisely—having little or no money in my purse, and
      nothing particular to interest me on shore, I thought I would sail about a little and see the watery part of the
      world. It is a way I have of driving off the spleen and regulating the circulation. Whenever I find myself
      growing grim about the mouth; whenever it is a damp, drizzly November in my soul; whenever I find myself
      involuntarily pausing before coffin warehouses, and bringing up the rear of every funeral I meet; and especially
      whenever my hypos get such an upper hand of me, that it requires a strong moral principle to prevent me from
      deliberately stepping into the street, and methodically knocking people's hats off—then, I account it high time
      to get to sea as soon as I can." },
  { "book": "A Tale of Two Cities", "author": "Charles Dickens",
    "text": "It was the best of times, it was the worst of times, it was the age of wisdom, it was the age of
      foolishness, it was the epoch of belief, it was the epoch of incredulity, it was the season of Light, it was the
      season of Darkness, it was the spring of hope, it was the winter of despair, we had everything before us, we had
      nothing before us, we were all going direct to Heaven, we were all going direct the other way—in short, the
      period was so far like the present period, that some of its noisiest authorities insisted on its being received,
      for good or for evil, in the superlative degree of comparison only." },
  { "book": "Jane Eyre", "author": "Charlotte Brontë",
    "text": "I am no bird; and no net ensnares me: I am a free human being with an independent will, which I now exert
      to leave you." },
  { "book": "Little Women", "author": "Louisa May Alcott",
    "text": "I'm not afraid of storms, for I'm learning how to sail my ship." },
  { "book": "Frankenstein", "author": "Mary Shelley",
    "text": "Beware; for I am fearless, and therefore powerful." },
  { "book": "Self-Reliance", "author": "Ralph Waldo Emerson",
    "text": "A foolish consistency is the hobgoblin of little minds, adored by little statesmen and philosophers and
      divines." }
]
]==]):gsub("\n%s*", " ")))

-- What started this run: a tap ("action"), its page ("page"), the daily change ("schedule"), or you (nil).
local started = event and event.name

-- Up to this many characters a quote stands under the hills: there it is still in letters larger than the book's name.
local SHORT = 140
-- How many views hills.agsl has.
local VIEWS = 12

local function letters(text) return utf8.len(text) or #text end

-- Today's quote. Each day goes on by a step near 0.6 of the list that shares no divisor with its length, so the order
-- mixes the books and every quote comes before any comes again.
local now = os.date("*t")
local day = math.floor(os.time({ year = now.year, month = now.month, day = now.day, hour = 12 }) / 86400)
local function divisor(a, b) while b > 0 do a, b = b, a % b end return a end
local step = math.max(1, math.floor(#QUOTES * 0.618 + 0.5))
while divisor(step, #QUOTES) > 1 do step = step + 1 end
local today = day * step % #QUOTES + 1

-- Sets quote n as the wallpaper: with its words on the lock screen, and the same picture without them on the home screen.
-- False where the phone can't draw it. When its switch is off, wallpaper.set ends the run with Kolahal's own words, which
-- say what to do.
local function setWallpaper(n)
  local q = QUOTES[n]
  local long = letters(q.text) > SHORT
  local scene = long and "page" or "hills"
  local params = not long and { view = n % VIEWS } or nil
  local home = shader.picture{ shader = scene, params = params }
  if not home then
    log("The wallpaper needs Android 13")
    return false
  end
  local lock = shader.picture{ shader = scene, params = params, text = q.text, tall = long, lines = { q.book, q.author } }
  if not lock then return false end
  wallpaper.set(lock.file, { home = home.file })
  return true
end

-- Plans the next daily change, just after midnight. At least 20 minutes from now, for a run that is late: a plugin can
-- change the wallpaper by itself once in 15 minutes.
local midnight = os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 })
local function plan()
  schedule.at(math.max(midnight + 5, os.time() + 1200), { id = "daily" })
end

local daily = store.get("daily") ~= nil and allowed("schedule")

-- The daily change. The next one is planned first, so a day that fails doesn't end it.
if started == "schedule" then
  if daily then
    plan()
    setWallpaper(today)
  end
  return
end
-- A restored backup, or this plugin switched off and on, has the choice but no planned run. The timer is there for that.
if daily and #schedule.list() == 0 then plan() end
if started == "every" then return end

-- The words it was started with: wallpaper or daily first, and a quote's number last.
local words = {}
for w in table.concat(args or {}, " "):lower():gmatch("%S+") do words[#words + 1] = w end
local act = (words[1] == "wallpaper" or words[1] == "daily") and table.remove(words, 1) or nil
local switch = act == "daily" and table.remove(words, 1) or nil
if act == "daily" and switch ~= "on" and switch ~= "off" then
  return log(fmt.color("muted", "Usage: highlights daily on|off"), "The daily wallpaper is " .. (daily and "on" or "off"))
end
local n = today
if #words > 0 then
  n = math.tointeger(tonumber(words[1]))
  if not n or not QUOTES[n] or #words > 1 then return log("There is no quote " .. table.concat(words, " ") .. ". They go from 1 to " .. #QUOTES) end
end
local q = QUOTES[n]

if act == "wallpaper" then
  if setWallpaper(n) then log("The quote from " .. q.book .. " is the wallpaper now") end
  return
end
if switch == "off" then
  schedule.cancel("daily")
  store.set("daily", nil)
  daily = false
elseif switch == "on" then
  -- Asks for schedule in the same run as wallpaper, so both can be allowed at once.
  schedule.cancel("daily")
  if not setWallpaper(today) then return end
  plan()
  store.set("daily", "on")
  daily = true
end

local function turn(to) return { label = QUOTES[to].book, args = tostring(to) } end
local cards = {
  { kind = "text", text = q.text, caption = q.book .. ", " .. q.author },
  { kind = "toggles", items = {
    { label = "Change wallpaper daily", icon = "wallpaper", on = daily, tap = { args = "daily " .. (daily and "off " or "on ") .. n } },
  } },
}
if n ~= today and switch == "on" then
  cards[#cards + 1] = { kind = "text", text = "The wallpaper is now today's quote, from " .. QUOTES[today].book .. "." }
end
local shown = page.show{
  title = "Highlights",
  subtitle = "Quote " .. n .. " of " .. #QUOTES,
  cards = cards,
  buttons = { { label = "Set as wallpaper", icon = "wallpaper", args = "wallpaper " .. n } },
  previous = QUOTES[n - 1] and turn(n - 1) or nil,
  next = QUOTES[n + 1] and turn(n + 1) or nil,
  staleAfter = #words == 0 and math.max(60, midnight - os.time()) or 604800,
}
if shown then return end

-- Typed, or a tap with its page switched off: in the log.
if switch == "on" then return log("The wallpaper changes each day now", "Today: " .. q.book .. ", " .. q.author) end
if switch == "off" then return log("The wallpaper no longer changes each day") end
log(q.text, q.book .. ", " .. q.author, { actions = { { label = "Set as wallpaper", args = "wallpaper " .. n } } })
