-- @title RSS digest
-- @icon feed
-- @desc New items from several feeds in one run, each line named after its feed
-- @author Kolahal
-- @version 1.10
-- @requires 1.18.0
-- @every 1h
-- @notify
-- @tags feeds, rss, news
-- @option feeds "https://lobste.rs/rss https://lwn.net/headlines/rss https://feeds.arstechnica.com/arstechnica/index" Feed addresses, separated by spaces
-- @option per_feed 5 [number 1.. items] The most new items it logs from one feed
-- @uses internet
-- @connects *
--
-- Talks to: the feeds in its feeds option (Lobsters, LWN and Ars Technica to start with).
--
-- Kolahal has a feed reader built in (`feed add <url>`, or the Feeds screen), with read and unread
-- items and OPML. This plugin is for doing your own thing with feeds: set its feeds in the plugin's
-- sheet (Options) or with `plugin set rss-digest feeds <addresses>`, or edit it to filter the
-- items and mix them with other data. Each run logs only items it hasn't seen, at most per_feed per
-- feed, and pins "Feeds: N new" in the header.

-- A feed's name in the log: its site, without www. or feeds.
local function site(url)
  local host = url:match("^%a+://([^/:]+)") or url
  return (host:gsub("^www%.", ""):gsub("^feeds%.", ""))
end

local FEEDS = {}
for url in (options.feeds or ""):gmatch("%S+") do
  FEEDS[#FEEDS + 1] = { name = site(url), url = url }
end

local PER_FEED = math.max(1, math.floor(tonumber(options.per_feed) or 5))

if #FEEDS == 0 then
  return log(fmt.color("muted", "No feeds: plugin set rss-digest feeds <addresses>"))
end

local total, first = 0, nil
-- Run by hand, not by its timer.
local byHand = event == nil
-- The feeds that failed in the last run. On its timer a feed that keeps failing is said once, not
-- each hour; run by hand, always.
local failing, failedBefore = {}, {}
for url in (store.get("failing") or ""):gmatch("%S+") do failedBefore[url] = true end

-- The feed's name starts each line, in the accent colour and padded to the longest, so the titles
-- line up; mono keeps the terminal font for that. A title is web text: fmt needs no escaping for it.
local widest = 0
for _, f in ipairs(FEEDS) do widest = math.max(widest, #f.name) end
local function name(f) return fmt.color("accent", f.name .. string.rep(" ", widest - #f.name)) end

for _, f in ipairs(FEEDS) do
  local ok, feed = pcall(rss.fresh, f.url)
  if not ok then
    failing[#failing + 1] = f.url
    if byHand or not failedBefore[f.url] then log(name(f) .. "  " .. fmt.color("bad", "Fetch failed"), tostring(feed), { mono = "1" }) end
  else
    local items = feed.items or {}
    for i, item in ipairs(items) do
      if i > PER_FEED then
        log(name(f) .. "  " .. fmt.color("muted", "+" .. (#items - PER_FEED) .. " more"), nil, { mono = "1" })
        break
      end
      -- A small space above each item (gap, from Kolahal 0.5.0; older ones ignore it) keeps the
      -- items apart when a title wraps.
      log(name(f) .. "  " .. (item.title or "(untitled)"), nil, { url = item.link, mono = "1", gap = true })
    end
    if #items > 0 and first == nil then
      first = { feed = f.name, item = items[1] }
    end
    total = total + #items
  end
end

store.set("failing", #failing > 0 and table.concat(failing, " ") or nil)

if total == 0 then
  status(nil)
  if byHand and #failing == 0 then log(fmt.color("muted", "Nothing new in " .. (#FEEDS == 1 and "the feed" or "the " .. #FEEDS .. " feeds"))) end
  return
end

status("Feeds: " .. total .. " new")
notify("Feeds: " .. total .. " new", "[" .. first.feed .. "] " .. (first.item.title or ""),
  { url = first.item.link })
