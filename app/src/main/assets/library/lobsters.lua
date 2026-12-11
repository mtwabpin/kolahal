-- lobsters.lua — Lobsters' front page, only stories you have not seen yet.
-- @desc Lobsters front page: new stories since the last run, each with a link to its comments, and a page of the whole front page
-- @connects lobste.rs
-- @title Lobsters
-- @icon news
-- @author Kolahal
-- @version 1.4
-- @requires 0.5.38
-- @every 1h
-- @page front
-- @notify
-- @option score 5 Only stories with at least this score; 0: every story
-- @option lines 10 Maximum stories logged per run
--
-- Talks to: lobste.rs (its front page as JSON, hottest.json).
--
-- Runs well on a timer (every 30-60 min). Each run logs the front-page stories it hasn't shown
-- before: the title (tap the line to open the story, or the discussion for a text post), its tags,
-- its score and a link to its comments. It notifies about the top new one, and pins no line at
-- the top of home: a list of stories has nothing to pin there. A story under the score option
-- shows once it gets there.
--
-- Its page (gui lobsters) shows the whole front page, 25 stories, each with its tags, score and
-- comments: a tap opens the story (or the discussion for a text post), and Comments in its menu (a
-- long-press) the discussion. Refresh reads the front page again. It makes the same one request,
-- and doesn't count the stories as seen: the log's new stories stay as they are. Pages are in Lab
-- (Plugin pages on Settings' Lab page). Run by hand (plugin run lobsters front), or where no page
-- opens, the front page goes in the log as the stories go on a run.

local MIN_SCORE = math.floor(tonumber(options.score) or 5)
local MAX_LINES = math.max(1, math.floor(tonumber(options.lines) or 10))
-- How many shown stories it remembers: a few front pages' worth.
local KEEP = 200

-- What started this run: a page's button ("page"), its timer ("every"), or you (nil, gui lobsters).
local started = event and event.name
-- gui lobsters runs it with "front": the page.
local front = ((args or {})[1] or ""):lower() == "front" and (started == nil or started == "page")

local function failed(why) log(fmt.color("bad", "Couldn't fetch Lobsters"), why) end

local ok, r = pcall(http.get, "https://lobste.rs/hottest.json")
if not ok then return failed(tostring(r)) end
if not r.ok then return failed("lobste.rs answered HTTP " .. tostring(r.status)) end
local parsed, stories = pcall(json.decode, r.body)
if not parsed or type(stories) ~= "table" then return failed("lobste.rs sent something unexpected") end

local function plural(n, word) return n .. " " .. word .. (n == 1 and "" or "s") end

-- A story's own address; a text post has none, so its discussion stands in.
local function linkOf(s)
  if type(s.url) == "string" and s.url ~= "" then return s.url end
  return s.comments_url or s.short_id_url
end

-- A story as a line in the log: the title, then up to two of its tags; after them, muted, the score
-- and the comments. The comments are a link of their own, unless the line itself opens the
-- discussion (a text post). A small space above each story (gap) keeps the stories apart when
-- their titles wrap.
local function logStory(s)
  local link = linkOf(s)
  local discussion = s.comments_url or s.short_id_url
  local title = s.title or "(untitled)"
  local tags = {}
  for t = 1, math.min(2, #(s.tags or {})) do tags[#tags + 1] = fmt.tag("muted", tostring(s.tags[t])) end
  if #tags > 0 then title = title .. " " .. table.concat(tags, " ") end
  title = title .. fmt.color("muted", " · " .. plural(math.floor(tonumber(s.score) or 0), "point") .. " · ")
  local comments = plural(math.floor(tonumber(s.comment_count) or 0), "comment")
  if discussion and discussion ~= link then
    title = title .. fmt.link(comments, discussion)
  else
    title = title .. fmt.color("muted", comments)
  end
  log(title, { url = link, gap = true })
end

-- The page: every story of the front page (25), 12 to a list, each with its tags, score and comments.
-- A tap opens the story, and Comments in its menu the discussion. Nothing counts as seen. Run by hand
-- (plugin run lobsters front), or where no page opens, the stories go in the log as a run logs new
-- ones.
if front then
  local all = {}
  for _, s in ipairs(stories) do
    if type(s) == "table" and type(s.short_id) == "string" then all[#all + 1] = s end
  end
  local lists = {}
  for i, s in ipairs(all) do
    if i > 36 then break end
    local link = linkOf(s)
    local discussion = s.comments_url or s.short_id_url
    local tags = {}
    for t = 1, #(s.tags or {}) do tags[#tags + 1] = tostring(s.tags[t]) end
    local counts = plural(math.floor(tonumber(s.score) or 0), "point") .. ", "
      .. plural(math.floor(tonumber(s.comment_count) or 0), "comment")
    local n = (i - 1) // 12 + 1
    lists[n] = lists[n] or { kind = "list", size = "4x4", items = {} }
    table.insert(lists[n].items, {
      title = s.title or "(untitled)",
      detail = (#tags > 0 and (table.concat(tags, ", ") .. " · ") or "") .. counts,
      tap = type(link) == "string" and { url = link } or nil,
      menu = discussion and discussion ~= link and { { label = "Comments", url = discussion } } or nil,
    })
  end
  if #lists == 0 then lists[1] = { kind = "list", size = "4x4", items = {}, empty = "No stories" } end
  local shown = page.show{
    title = "Lobsters",
    subtitle = #all == 1 and "1 story" or (#all .. " stories"),
    cards = lists,
    buttons = { { label = "Refresh", icon = "refresh", args = "front" } },
  }
  if shown then return end
  if #all == 0 then return log(fmt.color("muted", "No stories on the front page")) end
  for i, s in ipairs(all) do
    if i > MAX_LINES then
      log(fmt.color("muted", "+" .. (#all - MAX_LINES) .. " more"))
      break
    end
    logStory(s)
  end
  return
end

-- The stories shown before, newest first, and as a set.
local seenList = {}
for id in (store.get("seen") or ""):gmatch("%S+") do seenList[#seenList + 1] = id end
local seen = {}
for _, id in ipairs(seenList) do seen[id] = true end

local new = {}
for _, s in ipairs(stories) do
  if type(s) == "table" and type(s.short_id) == "string" and not seen[s.short_id] and (tonumber(s.score) or 0) >= MIN_SCORE then
    new[#new + 1] = s
  end
end
if #new == 0 then return end

for i, s in ipairs(new) do
  if i > MAX_LINES then
    log(fmt.color("muted", "+" .. (#new - MAX_LINES) .. " more"))
    break
  end
  logStory(s)
end

-- Remember what was shown (the ones past the line limit too), newest first.
local keep = {}
for _, s in ipairs(new) do keep[#keep + 1] = s.short_id end
for _, id in ipairs(seenList) do
  if #keep >= KEEP then break end
  keep[#keep + 1] = id
end
store.set("seen", table.concat(keep, " "))

notify("Lobsters", new[1].title or "New story", { url = linkOf(new[1]) })
