-- unread-feeds.lua — each feed with its unread count and its oldest unread title, the fullest first. It fetches nothing; a title opens in the browser.
-- @command
-- @desc Each feed with its unread count and its oldest unread title: a widget, and a page of a feed's unread titles that open in the browser. unread-feeds [<feed>]
-- @usage [<feed>|feeds [<feed>]]
-- @title Unread by feed
-- @icon feed
-- @author Kolahal
-- @version 1.9
-- @widget list 4x2
-- @page feeds
-- @uses internet, feeds
-- @tags feeds, unread, news, list
-- @requires 0.5.38
--
-- Usage:
--   unread-feeds                each feed with its unread count, the fullest first
--   unread-feeds Space news     that feed's unread titles, the newest first
--   unread-feeds feeds          the same as unread-feeds
--   gui unread-feeds            the page of every feed
--   gui unread-feeds feeds Space news   the page of that feed's unread titles; a tap opens one
--
-- Its widget, once you placed it on the widgets page, shows the unread items in all large, over a
-- row for each feed: its name, its oldest unread title, and its unread count, the fullest feed
-- first. A tap on a row opens the page of that feed's unread titles; a tap elsewhere the page of
-- every feed. Nothing is marked read: 'feed read' and gui feeds do that. It counts the newest
-- 50 unread items, which is what Kolahal gives a plugin. With more, the total reads "50+" and says
-- it counts the newest 50; a row's count is the feed's share of them, "12+", the feed with the most
-- of them first, and its title is the feed's newest unread, as its oldest may be further back. A
-- feed whose unread items are all older than those 50 has no row then.
-- It reads only what Kolahal has fetched, so it makes no request. It needs its "Your feeds"
-- switch, on this plugin's sheet: without it the card says so, and a tap opens the page, which
-- says what to do. Its sheet lists internet access too, though it fetches nothing:
-- a title on a feed's page is a link, and a link needs it.
--
-- The page of every feed is the card at the page's width: the unread in all large, over a row for
-- each feed. A tap on a row opens that feed's page over it, its unread titles, the newest first,
-- each with how old it is, and Back returns to the feeds. A tap on a title opens its article in
-- the browser, and marks nothing read. With its internet switch off, or for an item with no web
-- link, the title opens nothing. Refresh, or a drag down, counts again. With its
-- page switched off on its sheet, the taps write the counts or the feed's titles in the log as
-- unread-feeds does. A typed command writes to the log; gui unread-feeds opens the page.

-- What started this run: a tap ("action"), a page's button or row ("page"), the widgets page
-- ("widget"), or you (nil).
local started = event and event.name

-- The most unread items Kolahal gives a plugin.
local MAX = 50

-- [s] cut to [n] characters, never in the middle of a letter, with "…" when it was longer. Text
-- that isn't valid UTF-8, such as a title cut in the middle of an emoji, is measured in bytes, so
-- it is cut in bytes too: Lua can't find its letters.
local function cut(s, n)
  if (utf8.len(s) or #s) <= n then return s end
  local at = utf8.offset(s, n)
  if not utf8.len(s) or not at then at = n end
  return s:sub(1, at - 1) .. "…"
end

local function plural(n, one) return n .. " " .. one .. (n == 1 and "" or "s") end

-- Without the "Your feeds" switch the list is empty, as with nothing unread: the card says which,
-- and a tap opens the page, which says what to do; where no page opens, and typed, the log does.
-- The page is old after a minute, so it looks again once you come back with the switch on.
if not allowed("feeds") then
  if widget then
    widget.show{
      title = "Unread", icon = "feed", color = "link",
      items = {},
      empty = "Needs access to your feeds",
      tap = { args = "feeds", page = "plugin", label = "Show what to do" },
    }
  end
  if started == "widget" then return end
  local forPage = (started == nil or started == "action" or started == "page")
    and ((argline or ""):match("^%s*(%S+)") or ""):lower() == "feeds"
  local shown = forPage and page.show{
    title = "Unread",
    subtitle = "Needs access to your feeds",
    refresh = { args = "feeds" },
    staleAfter = 60,
    cards = { { kind = "text", text = "Turn on \"Your feeds\" on this plugin's sheet",
      caption = "Then pull down here to look again" } },
  }
  if not shown then
    log("Unread by feed needs your feeds", "Turn on \"Your feeds\" on this plugin's sheet")
  end
  return
end

-- The unread items, the newest first, put together by feed. A feed's oldest is its last.
local items = feeds.unread(MAX)
local byName, feedsList = {}, {}
for _, item in ipairs(items) do
  local name = item.feed ~= "" and item.feed or "A feed"
  local f = byName[name]
  if not f then
    f = { name = name, items = {} }
    byName[name] = f
    feedsList[#feedsList + 1] = f
  end
  f.items[#f.items + 1] = item
end
-- The oldest unread: the one with the earliest time, or the last when the feed gives no times.
for _, f in ipairs(feedsList) do
  f.oldest = f.items[#f.items]
  for _, item in ipairs(f.items) do
    if item.time and f.oldest.time and item.time < f.oldest.time then f.oldest = item end
  end
end
-- The fullest feed first; the same count by name.
table.sort(feedsList, function(a, b)
  if #a.items ~= #b.items then return #a.items > #b.items end
  return a.name < b.name
end)

-- With the most Kolahal gives, there may be more: "50+". Then each feed's count is only its share
-- of the newest 50, "12+", and its oldest unread may be further back than they reach.
local total = #items
local capped = total >= MAX
local totalText = capped and (MAX .. "+") or tostring(total)
local function countText(n) return capped and (n .. "+") or tostring(n) end

-- A row's tap gives the feed's name as its words, so a tap shows that feed. A tap's words are at
-- most 200 characters: a longer name is cut, and found again by its start.
local function tapWords(name) return (cut(name, 150):gsub("…$", "")) end

-- A name as a tap's words come back: spaces run together, no case.
local function same(name) return (name:gsub("%s+", " "):gsub("^ ", ""):gsub(" $", ""):lower()) end

-- A feed's row, on the card and on the page of every feed: its name, its oldest unread title (with
-- 50 or more, its newest: a feed's newest is always among the newest 50), and its count. A tap
-- shows that feed's titles.
local function feedRow(f)
  local shown = capped and f.items[1] or f.oldest
  return {
    title = cut(f.name, 80),
    detail = (capped and "Newest: " or "Oldest: ") .. cut(shown.title ~= "" and shown.title or "(no title)", 100),
    trailing = countText(#f.items),
    tap = { args = "feeds " .. tapWords(f.name), label = "Show its unread" },
  }
end

-- The unread in all, large over the rows: "12 unread, in 3 feeds".
local function lead()
  local label = "in your feeds"
  if capped then
    label = "the newest " .. MAX .. " in " .. plural(#feedsList, "feed")
  elseif total > 0 then
    label = "in " .. plural(#feedsList, "feed")
  end
  return { value = totalText, unit = "unread", label = label }
end

-- Its widget: the total large, over a row for each feed, the fullest first. With nothing unread,
-- the total reads 0 and the card says how to follow a feed. A tap on a row opens that feed's page,
-- a tap elsewhere the page of every feed; where no page opens, they log as typed. The content is
-- old after 15 minutes: feeds are fetched on their own timers.
if widget then
  local rows = {}
  for i, f in ipairs(feedsList) do
    rows[i] = feedRow(f)
    rows[i].tap.page = "plugin"
  end
  widget.show{
    title = "Unread", icon = "feed", color = "link",
    lead = lead(),
    items = rows,
    empty = "Nothing unread. To follow a feed: feed add",
    tap = { args = "feeds", page = "plugin", label = "Show the counts" },
    staleAfter = 15 * 60,
  }
end

-- A run the widgets page asked for logs nothing.
if started == "widget" then return end

-- The feed named [asked], or nil.
local function feedNamed(asked)
  for _, f in ipairs(feedsList) do
    if same(f.name) == same(asked) or same(tapWords(f.name)) == same(asked) then return f end
  end
end

-- The link a row's tap may open: a web link of at most 2000 characters, while the plugin's internet
-- switch is on. A link that breaks a rule is an error, so a row without one has no tap.
local online = allowed("internet")
local function webLink(link)
  link = (link or ""):gsub("^%s+", ""):gsub("%s+$", "")
  if online and #link <= 2000 and link:lower():match("^https?://%S+$") then return link end
end

-- An unread item's row on a feed's page: its title, and how old it is at its end ("2 h"), or its
-- date as the feed wrote it when it has no time. A tap opens the article in the browser; it isn't
-- marked read.
local function itemRow(item)
  local date = (item.date or ""):gsub("^%s+", ""):gsub("%s+$", "")
  local link = webLink(item.link)
  return {
    title = cut(item.title ~= "" and item.title or "(no title)", 80),
    trailing = item.time and fmt.ago(item.time) or nil,
    detail = not item.time and date ~= "" and cut(date, 60) or nil,
    tap = link and { url = link, label = "Open the article" } or nil,
  }
end

-- The page: every feed, as the card shows them, or one feed's unread titles, the newest first. A
-- feed's row opens its page over the page of every feed, and Back returns to it. Refresh, and a drag
-- down, count again; after 15 minutes the page says its age, as the card does. Returns false where
-- no page opens.
local function showPage(asked)
  if asked == "" then
    local rows = {}
    for i, f in ipairs(feedsList) do
      rows[i] = feedRow(f)
      rows[i].tap.page = "plugin"
    end
    return page.show{
      title = "Unread", subtitle = "All feeds",
      cards = { { kind = "list", lead = lead(), items = rows, empty = "Nothing unread. To follow a feed: feed add" } },
      refresh = { args = "feeds" }, staleAfter = 15 * 60,
    }
  end
  local f = feedNamed(asked)
  local rows = {}
  for i, item in ipairs(f and f.items or {}) do rows[i] = itemRow(item) end
  return page.show{
    title = "Unread",
    subtitle = f and (cut(f.name, 60) .. ", " .. countText(#f.items) .. " unread") or cut(asked, 80),
    cards = { { kind = "list", items = rows, empty = capped and ("None of the newest " .. MAX .. " unread is in it") or "Nothing unread in it" } },
    refresh = { args = "feeds " .. (f and tapWords(f.name) or asked) }, staleAfter = 15 * 60,
  }
end

-- unread-feeds feeds [<feed>]: the page, from gui unread-feeds, a tap or the page's own rows and
-- button. Where no page opens, the counts or the feed's titles go in the log below, as typed.
local asked = argline or ""
if (asked:match("^%s*(%S+)") or ""):lower() == "feeds" then
  asked = asked:match("^%s*%S+%s*(.-)%s*$")
  if (started == nil or started == "action" or started == "page") and showPage(asked) then return end
end

-- A feed named: its unread titles, the newest first.
if asked ~= "" then
  local found = feedNamed(asked)
  if not found then
    -- With 50 or more, the feed's unread items may all be older than the newest 50.
    local none = capped and ("None of the newest " .. MAX .. " unread is in ") or "Nothing unread in "
    return log(none .. cut(asked, 30), "'unread-feeds' lists the feeds with unread", { copy = "unread-feeds" })
  end
  local titles = {}
  for i, item in ipairs(found.items) do titles[i] = item.title ~= "" and item.title or "(no title)" end
  return log(cut(found.name, 30) .. ": " .. countText(#found.items) .. " unread",
    fmt.list(titles) .. "\n'gui feeds' opens them", { copy = "gui feeds" })
end

-- No words: each feed with its count.
if total == 0 then
  return log("Nothing unread in your feeds", "'gui feeds' opens your feeds", { copy = "gui feeds" })
end
local rows = {}
for i, f in ipairs(feedsList) do rows[i] = { cut(f.name, 40), #f.items, countText(#f.items) } end
log(totalText .. " unread" .. (capped and (", the newest " .. MAX) or "") .. " in " .. plural(#feedsList, "feed"),
  fmt.bars(rows) .. (capped and ("\nOnly the newest " .. MAX .. " are counted\nA feed may have more, and one with only older unread items is left out") or ""))
