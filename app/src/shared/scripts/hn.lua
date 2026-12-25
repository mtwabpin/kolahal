-- hn.lua — Hacker News front page, only stories you have not seen yet.
-- @desc Hacker News front page: new stories since the last run, and a page of the whole front page
-- @title Hacker News
-- @icon news
-- @author Kolahal
-- @version 1.10
-- @requires 1.18.0
-- @widget list 4x2
-- @page front
-- @every 1h
-- @notify
-- @option points 50 [number 0.. points] Only stories with at least this many points; 0: every story
-- @option lines 10 [number 1.. stories] Maximum stories logged per run
-- @uses internet
-- @connects hnrss.org
-- @service Hacker News (through hnrss.org)
-- @content people
--
-- Runs well on a timer (every 30-60 min). Each run logs the new front-page stories, each followed
-- by its points and a link to its comments (tap the line to open the story). It notifies about the
-- top new one. It pins no line at the top of home: a list of stories has nothing to pin there.
-- Its widget, once you placed it on the widgets page, lists the front page as it is now: a tap on a
-- story opens it, and a tap elsewhere on the card opens its page.
--
-- Its page (gui hn, or a tap on the card) shows the whole front page, about 20 stories, each with
-- its points, the site it links to, its comments and how old it is: a tap opens the story, and
-- Comments in its menu (a long-press) the discussion. Refresh, or a drag down, reads the front page again. It reads the
-- same feed as the card, once, and doesn't count the stories as seen: the log's new stories stay as
-- they are. Run by hand (plugin run hn front), or where no page opens, the front page goes in the
-- log as the stories go on a run.

local POINTS = math.floor(tonumber(options.points) or 50)
local FEED = "https://hnrss.org/frontpage" .. (POINTS > 0 and ("?points=" .. POINTS) or "")
local MAX_LINES = math.max(1, math.floor(tonumber(options.lines) or 10))

-- What started this run: the widgets page ("widget"), a tap or a menu ("action"), a page's button
-- ("page"), its timer ("every"), or you (nil).
local started = event and event.name
-- The widgets page asked for this run: it fills the widget and logs nothing.
local quiet = started == "widget"

local function plural(n, one) return n .. " " .. one .. (n == 1 and "" or "s") end

-- hnrss puts the points, the comment count and the discussion's address in each item's summary.
local function about(item)
  local text = item.summary or ""
  return tonumber(text:match("Points:%s*(%d+)")), tonumber(text:match("# Comments:%s*(%d+)")),
    text:match("Comments URL:%s*(https://news%.ycombinator%.com/item%?id=%d+)")
end

-- A story as a line in the log: the title first; after it, muted, the points, then the comments as
-- a link of their own. A tap anywhere else on the line opens the story. A small space above each
-- story (gap) keeps the stories apart when their titles wrap.
local function logStory(item)
  local points, comments, discussion = about(item)
  local title = item.title or "(untitled)"
  if points then title = title .. fmt.color("muted", " · " .. plural(points, "point")) end
  if discussion and discussion ~= item.link then
    local said = comments and plural(comments, "comment") or "comments"
    title = title .. fmt.color("muted", " · ") .. fmt.link(said, discussion)
  end
  log(title, { url = item.link, gap = true })
end

-- The site a story links to, as HN shows it beside the title: "github.com" for
-- https://www.github.com/…; nil for a story on HN itself (Ask HN).
local function site(link)
  local host = (link or ""):match("^https?://([^/:?#]+)")
  if not host or host == "news.ycombinator.com" then return nil end
  return (host:lower():gsub("^www%.", ""))
end

-- front (gui hn): the page of the whole front page, about 20 stories, in one list. Each row has the
-- story's points at its end, as on the card, and its site, comments and age under its title; a tap
-- opens the story, and its menu the discussion. It reads the feed once, with rss.fetch, so no story
-- counts as seen. Run by hand (plugin run hn front), or where no page opens, the stories go in the log as a
-- run logs new ones.
if ((args or {})[1] or ""):lower() == "front" and (started == nil or started == "action" or started == "page") then
  local read, front = pcall(rss.fetch, FEED)
  if not read then return log(fmt.color("bad", "Couldn't fetch Hacker News"), tostring(front)) end
  local items = front.items or {}
  local rows = {}
  for i, item in ipairs(items) do
    local points, comments, discussion = about(item)
    local link = (item.link or ""):match("^https?://%S+$")
    local detail = {}
    detail[#detail + 1] = site(link)
    if comments then detail[#detail + 1] = plural(comments, "comment") end
    if item.time then detail[#detail + 1] = fmt.ago(item.time) end
    rows[i] = {
      title = item.title or "(untitled)",
      detail = #detail > 0 and table.concat(detail, " · ") or nil,
      trailing = points and tostring(points) or nil,
      tap = link and { url = link } or (discussion and { url = discussion }) or nil,
      menu = discussion and discussion ~= link and { { label = "Comments", url = discussion } } or nil,
    }
  end
  -- Refresh and a drag down read the front page again; after an hour the page says its age.
  local shown = page.show{
    title = "Hacker News",
    subtitle = (#items == 1 and "1 story" or (#items .. " stories")) .. (POINTS > 0 and (", " .. POINTS .. " points or more") or ""),
    cards = { { kind = "list", items = rows, empty = "No stories" } },
    refresh = { args = "front" },
    staleAfter = 3600,
  }
  if shown then return end
  if #items == 0 then return log(fmt.color("muted", "No stories on the front page")) end
  for i, item in ipairs(items) do
    if i > MAX_LINES then
      log(fmt.color("muted", "+" .. (#items - MAX_LINES) .. " more"))
      break
    end
    logStory(item)
  end
  return
end

-- Its widget: the first 8 stories of the front page, new or not, each with its points. A tap on a
-- row opens the story, and a tap elsewhere on the card opens the page. Only a placed widget is
-- filled, because this reads the feed once more.
if widget and (quiet or allowed("widget")) then
  local read, front = pcall(rss.fetch, FEED)
  if read then
    local rows = {}
    for i, item in ipairs(front.items or {}) do
      if i > 8 then break end
      local link = (item.link or ""):match("^https?://%S+$")
      rows[i] = {
        title = item.title or "(untitled)",
        trailing = (item.summary or ""):match("Points:%s*(%d+)"),
        tap = link and { url = link } or nil,
      }
    end
    -- It runs every hour: content counts as old only after two, so the card shows no age between runs.
    widget.show{
      title = "Hacker News", icon = "news", items = rows, empty = "No stories",
      tap = { args = "front", page = "plugin", label = "Open the front page" },
      staleAfter = 2 * 3600,
    }
  elseif quiet then
    error("Couldn't fetch Hacker News: " .. tostring(front), 0)
  end
end
-- A run for the widget stops here. It must not read the new stories: they would count as seen
-- without ever being logged.
if quiet then return end

-- rss.fresh raises an error on HTTP failure; catch it so a flaky network
-- produces one short line instead of a stack trace. On the timer the line comes once, until a run
-- works again: hnrss.org can be down for hours.
local ok, feed = pcall(rss.fresh, FEED)
if not ok then
  if started == "every" then
    if store.get("failed") then return end
    store.set("failed", "1")
  end
  log(fmt.color("bad", "Couldn't fetch Hacker News"), tostring(feed))
  return
end

store.set("failed", nil)

local items = feed.items or {}
local count = #items

if count == 0 then return end

for i, item in ipairs(items) do
  if i > MAX_LINES then
    log(fmt.color("muted", "+" .. (count - MAX_LINES) .. " more"))
    break
  end
  logStory(item)
end

notify("Hacker News", items[1].title or "New story", { url = items[1].link })
