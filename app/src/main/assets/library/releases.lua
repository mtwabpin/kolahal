-- releases.lua — watch GitHub repositories for new releases (Atom feeds, no API key).
-- @command
-- @desc GitHub release watcher: releases [add|rm owner/repo | list | repo owner/repo], and a page of the repositories
-- @connects github.com
-- @usage [add <owner/repo>|rm <owner/repo>|list|repo <owner/repo>|check]
-- @title GitHub releases
-- @icon new_releases
-- @author Kolahal
-- @version 1.5
-- @requires 0.5.38
-- @widget list 4x2
-- @page list
-- @every 3h
-- @notify
--
-- Usage:
--   releases                    check every watched repo now (releases check too)
--   releases add neovim/neovim  start watching a repo
--   releases rm neovim/neovim   stop watching a repo
--   releases list               the watched repos in the log; gui releases opens their page
--   releases repo neovim/neovim a repo's releases in the log; gui releases repo neovim/neovim
--                               opens their page
--
-- On a timer it checks every repo and notifies about each new release.
-- The first check of a repo only records what exists, so you are not
-- flooded with old releases.
-- Its widget, once you placed it on the widgets page, lists the newest release of each repo,
-- each row with the picture of the repo's owner. Repositories in its menu opens its page.
--
-- Its page lists the watched repos, each with its newest release as the last check or the card
-- found it (kept for the page, which asks nothing for it). A tap on one shows its last 12 releases,
-- read from its release feed on github.com once a tap; Open on GitHub and Stop watching are in a
-- row's menu (a long-press). Add a repository watches another, and Check now checks them all as
-- releases does. Pages are in Lab (Plugin pages on Settings' Lab page): gui releases opens it. A
-- typed command writes to the log, as releases does without pages: releases list and releases repo
-- write the same there.

local DEFAULT_REPOS = { "mtwabpin/kolahal", "neovim/neovim", "termux/termux-app" }

-- What started this run: the widgets page ("widget"), a tap or a menu ("action"), a page's button,
-- row or form ("page"), its timer ("every"), or you (nil).
local started = event and event.name
-- The widgets page asked for this run: it fills the widget and logs nothing.
local quiet = started == "widget"
-- A run that may open the page: one you started. A typed one gets no page and writes to the log.
local mayShow = started == nil or started == "action" or started == "page"

-- ---------------------------------------------------------------- helpers

local function loadRepos()
  local raw = store.get("repos")
  if raw == nil then return DEFAULT_REPOS end
  local list = {}
  for repo in raw:gmatch("%S+") do list[#list + 1] = repo end
  return list
end

local function saveRepos(list)
  store.set("repos", table.concat(list, "\n"))
end

local function hint(text) log(fmt.color("muted", text)) end

local function indexOf(list, value)
  for i, v in ipairs(list) do
    if v:lower() == value:lower() then return i end
  end
  return nil
end

-- How long ago a feed's date was ("2026-11-01T12:34:56Z"): "Today", "3 days ago", "2 months ago".
-- Nil when it isn't such a date. It counts whole days, and noon keeps clear of a clock change.
local function age(date)
  local y, m, d = (date or ""):match("^(%d%d%d%d)-(%d%d)-(%d%d)")
  if not y then return nil end
  local now = os.date("*t")
  local today = os.time({ year = now.year, month = now.month, day = now.day, hour = 12 })
  local that = os.time({ year = tonumber(y), month = tonumber(m), day = tonumber(d), hour = 12 })
  local days = math.floor(os.difftime(today, that) / 86400 + 0.5)
  if days <= 0 then return "Today" end
  if days == 1 then return "Yesterday" end
  if days < 60 then return days .. " days ago" end
  if days < 730 then return math.floor(days / 30) .. " months ago" end
  return math.floor(days / 365) .. " years ago"
end

-- The picture of a repo's owner, a user's or an organization's, at a row's size. Nil when it isn't owner/repo.
local function ownerPicture(repo)
  local owner = repo:match("^([%w%-]+)/[^/]+$")
  return owner and ("https://github.com/" .. owner .. ".png?size=96") or nil
end

-- A repo's newest release, as the last check, the card or its page found it: { tag, date, link },
-- or nil before the first. The page of repos shows it without asking GitHub.
local function newestOf(repo)
  local tag, date, link = (store.get("newest:" .. repo) or ""):match("^([^\t]*)\t([^\t]*)\t(.*)$")
  if tag then return { tag = tag, date = date, link = link } end
end

-- The tag of a release, the end of its link (…/releases/tag/v1.2.0), else its title.
local function tagOf(item)
  local link = (item.link or ""):match("^https?://%S+$")
  return link and link:match("/releases/tag/([^/?#]+)$") or item.title or "?"
end

-- Keeps a repo's newest release from its feed's first item.
local function keepNewest(repo, item)
  if not item then return end
  local link = (item.link or ""):match("^https?://%S+$") or ""
  store.set("newest:" .. repo, tagOf(item) .. "\t" .. (item.date or "") .. "\t" .. link)
end

local function plural(n, one, many) return n .. " " .. (n == 1 and one or many) end

-- The buttons of the page: Add a repository (a form of its owner/name) and Check now.
local ADD = {
  label = "Add a repository", icon = "add", args = "add",
  form = {
    title = "Add a repository",
    fields = { { name = "repo", kind = "text", label = "Repository", hint = "owner/name", max = 100 } },
  },
}
local CHECK = { label = "Check now", icon = "refresh", args = "check" }

-- The page of watched repos: each with its owner's picture, its newest release and how old it is.
-- A tap shows its releases; its menu has Open on GitHub and Stop watching. Returns false where no
-- page opens.
local function showList(repos)
  local cards = {}
  for i, repo in ipairs(repos) do
    if i > 24 then break end
    local n = (i - 1) // 12 + 1
    cards[n] = cards[n] or { kind = "list", size = "4x4", avatars = true, items = {} }
    local newest = newestOf(repo)
    table.insert(cards[n].items, {
      title = repo,
      image = ownerPicture(repo),
      trailing = newest and newest.tag ~= "" and newest.tag or nil,
      detail = newest and (newest.tag == "" and "No releases yet" or age(newest.date)) or "Not checked yet",
      tap = { args = "repo " .. repo, label = "Show its releases" },
      menu = {
        { label = "Open on GitHub", url = "https://github.com/" .. repo .. "/releases" },
        { label = "Stop watching", args = "rm " .. repo, danger = true },
      },
    })
  end
  if #cards == 0 then cards[1] = { kind = "list", size = "4x2", items = {}, empty = "No repositories: add one" } end
  return page.show{
    title = "GitHub releases",
    subtitle = plural(#repos, "repository", "repositories"),
    cards = cards,
    buttons = { ADD, CHECK },
  }
end

-- ---------------------------------------------------------------- commands

local cmd, arg = (argline or ""):match("^%s*(%S*)%s*(.-)%s*$")
local repos = loadRepos()

-- releases list: the page, or a line per repo where none opens.
if cmd == "list" then
  if mayShow and showList(repos) then return end
  if #repos == 0 then return hint("No repos watched: releases add owner/repo") end
  -- A line per repo, each alike; tapping one opens its releases.
  for _, repo in ipairs(repos) do
    log(repo, nil, { url = "https://github.com/" .. repo .. "/releases" })
  end
  return
end

-- releases repo owner/repo: the page of its last 12 releases, read from its feed with rss.fetch
-- (none counts as seen), or lines in the log where no page opens.
if cmd == "repo" then
  if not arg:match("^[%w%.%-_]+/[%w%.%-_]+$") then return hint("Usage: releases repo owner/repo") end
  local read, feed = pcall(rss.fetch, "https://github.com/" .. arg .. "/releases.atom")
  if not read then return log(arg, fmt.color("bad", "Couldn't fetch its releases") .. ": " .. tostring(feed)) end
  local items = feed.items or {}
  if indexOf(repos, arg) then keepNewest(arg, items[1]) end
  local rows = {}
  for i, item in ipairs(items) do
    if i > 12 then break end
    local link = (item.link or ""):match("^https?://%S+$")
    local tag = tagOf(item)
    local title = item.title or tag
    rows[i] = {
      title = title,
      trailing = tag ~= title and #tag <= 24 and tag or nil,
      detail = age(item.date),
      tap = link and { url = link } or nil,
    }
  end
  if mayShow and page.show{
    title = "GitHub releases",
    subtitle = arg,
    cards = { { kind = "list", size = "4x4", items = rows, empty = "No releases yet" } },
    buttons = { { label = "All", icon = "chevron_left", args = "list" }, ADD, CHECK },
  } then return end
  if #items == 0 then return log(arg, "No releases yet", { url = "https://github.com/" .. arg .. "/releases" }) end
  for i, item in ipairs(items) do
    if i > 12 then break end
    local when = age(item.date)
    log((item.title or tagOf(item)) .. (when and fmt.color("muted", ", " .. when) or ""), { url = item.link, gap = true })
  end
  return
end

if cmd == "add" or cmd == "rm" then
  -- The page's form gives the repo in its values: a mistake shows in the form.
  local values = event and event.values
  if values and values.repo then arg = tostring(values.repo):gsub("^%s+", ""):gsub("%s+$", "") end
  local function wrong(text)
    if values then return form.error(text, "repo") end
    return hint(text)
  end
  if not arg:match("^[%w%.%-_]+/[%w%.%-_]+$") then
    if values then return wrong("Such as neovim/neovim") end
    return hint("Usage: releases " .. cmd .. " owner/repo")
  end
  local i = indexOf(repos, arg)
  if cmd == "add" then
    if i then return wrong(arg .. " is watched already") end
    repos[#repos + 1] = arg
    saveRepos(repos)
    -- From the page, the page shows it; typed, a line says so.
    if started == "page" and showList(repos) then return end
    return log("Watching " .. arg, #repos .. " repos", { url = "https://github.com/" .. arg .. "/releases" })
  else
    if not i then return hint(arg .. " isn't watched") end
    table.remove(repos, i)
    saveRepos(repos)
    store.set("newest:" .. arg, nil)
    if started == "page" and showList(repos) then return end
    return log("Stopped watching " .. arg, #repos .. " repos left")
  end
end

-- releases check is releases: the page's Check now, which then shows the page again.
local fromPage = cmd == "check" and mayShow and started ~= nil
if cmd == "check" then cmd = "" end

if cmd ~= "" then
  return hint("Usage: releases [add|rm owner/repo | list | repo owner/repo]")
end

-- ---------------------------------------------------------------- widget

-- Its widget: a row for each watched repo, with its newest release and how old that is. A tap on
-- a row opens the release; Repositories in the card's menu opens the page. Only a placed widget is
-- filled, because this reads each feed once more.
-- It reads with rss.fetch: the releases it shows must not count as seen for the check below.
if widget and (quiet or allowed("widget")) then
  local rows, failed, why = {}, 0, nil
  for i, repo in ipairs(repos) do
    if i > 12 then break end -- a list keeps 12 rows
    local read, feed = pcall(rss.fetch, "https://github.com/" .. repo .. "/releases.atom")
    local newest = read and (feed.items or {})[1]
    keepNewest(repo, newest)
    if newest then
      local link = (newest.link or ""):match("^https?://%S+$")
      rows[i] = {
        title = repo,
        image = ownerPicture(repo),
        -- The tag is the end of the release's link (…/releases/tag/v1.2.0). It is shorter than the title.
        trailing = link and link:match("/releases/tag/([^/?#]+)$") or newest.title,
        detail = age(newest.date),
        tap = link and { url = link } or nil,
      }
    elseif read then
      store.set("newest:" .. repo, "\t\t")
      rows[i] = { title = repo, image = ownerPicture(repo), detail = "No releases yet" }
    else
      -- One repo that can't be read (renamed, removed) doesn't hide the others.
      rows[i] = { title = repo, image = ownerPicture(repo), detail = "Couldn't read its releases", color = "bad" }
      failed, why = failed + 1, why or tostring(feed)
    end
  end
  if #rows > 0 and failed == #rows then
    -- Nothing could be read, so the card keeps what it has. In a run for the widget this is an
    -- error, so the run counts as failed.
    if quiet then error("Couldn't read the releases: " .. why, 0) end
  else
    -- It runs every 3 hours: content counts as old only after 6, so the card shows no age between runs.
    -- Owners' pictures are round, as people's are.
    widget.show{
      icon = "code", items = rows, avatars = true, empty = "No repos: releases add owner/repo",
      menu = { { label = "Repositories", args = "list" } },
      staleAfter = 6 * 3600,
    }
  end
end
-- A run for the widget stops here. It must not check for new releases: they would count as seen
-- without ever being logged.
if quiet then return end

-- ---------------------------------------------------------------- check

if #repos == 0 then
  if fromPage and showList(repos) then return end
  return hint("No repos watched: releases add owner/repo")
end

-- Repos checked for the first time, noted once the run has got through them all: rss.fresh keeps
-- what it has seen only when the run ends well, so one cut short checks them for the first time again.
local firstChecked = {}
for _, repo in ipairs(repos) do
  local url = "https://github.com/" .. repo .. "/releases.atom"
  local ok, feed = pcall(rss.fresh, url)
  if not ok then
    log(repo, fmt.color("bad", "Couldn't fetch its releases") .. ": " .. tostring(feed))
  else
    local items = feed.items or {}
    local firstKey = "init:" .. repo
    -- Its newest, for the page. rss.fresh gives only new releases: none on a later check says nothing.
    keepNewest(repo, items[1])
    if #items == 0 and store.get(firstKey) == nil then
      store.set("newest:" .. repo, "\t\t")
    elseif #items == 0 and newestOf(repo) == nil then
      -- A repo checked before its newest release was kept: rss.fresh gives nothing until its next
      -- release, so its feed is read once with rss.fetch, which counts nothing as seen.
      local read, all = pcall(rss.fetch, url)
      if read then
        local first = (all.items or {})[1]
        if first then keepNewest(repo, first) else store.set("newest:" .. repo, "\t\t") end
      end
    end
    if store.get(firstKey) == nil then
      -- First check: show the latest release, but don't notify.
      firstChecked[#firstChecked + 1] = firstKey
      if #items > 0 then
        log(repo .. " " .. fmt.tag("muted", "latest") .. " " .. (items[1].title or "?"), { url = items[1].link, gap = true })
      end
    else
      for i, item in ipairs(items) do
        if i > 3 then break end -- a repo rarely has more than a few releases between runs
        local title = item.title or "New release"
        -- A small space above each release (gap) keeps them apart when a title wraps.
        log(repo .. " " .. fmt.tag("good", "new") .. " " .. title, { url = item.link, gap = true })
        notify(repo, title, { url = item.link })
      end
    end
  end
end

for _, key in ipairs(firstChecked) do store.set(key, "1") end

-- After Check now, the page shows what the check found.
if fromPage then showList(repos) end
