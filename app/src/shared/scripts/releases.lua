-- releases.lua — watch GitHub repositories for new releases (Atom feeds, no API key).
-- @command
-- @desc GitHub release watcher: releases [add|rm owner/repo | list | repo owner/repo], and a page of the repositories
-- @usage [add <owner/repo>|rm <owner/repo>|list|repo <owner/repo>|check]
-- @title GitHub releases
-- @icon new_releases
-- @author Kolahal
-- @version 1.10
-- @requires 0.5.38
-- @widget list 4x2
-- @page list
-- @every 3h
-- @notify
-- @uses internet
-- @connects github.com avatars.githubusercontent.com
-- @service GitHub
-- @terms https://docs.github.com/en/site-policy/github-terms/github-terms-of-service
-- @content data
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
-- each row with the picture of the repo's owner, its tag and how old it is. A tap on a row opens
-- the release, and a tap elsewhere on the card opens its page.
--
-- Its page lists the watched repos, the newest release first, each with that release as the last
-- check or the card found it (kept for the page, which asks nothing for it). A tap on one opens the
-- page of its releases over it, read from its release feed on github.com once a tap, with Open on
-- GitHub; Back returns to the repos. Open on GitHub and Stop watching are in a row's menu (a long-press). Add
-- watches another repo, and Refresh, or a drag down, checks them all as releases does. The page
-- opens with gui releases. A typed command writes to the log, as releases does where no page
-- opens: releases list and releases repo write the same there.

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

-- When a feed's date was ("2026-11-01T12:34:56Z", or with an offset such as "+05:30"), in seconds,
-- or nil when it isn't such a date. The days since 1970 come from the date by the calendar's rules,
-- so the phone's own time zone plays no part.
local function timeOf(date)
  local y, m, d, h, mi, sec, rest = (date or ""):match("^(%d%d%d%d)-(%d%d)-(%d%d)T(%d%d):(%d%d):(%d%d)(.*)$")
  if not y then return nil end
  y, m, d = tonumber(y), tonumber(m), tonumber(d)
  if m <= 2 then y = y - 1 end
  local era = y // 400
  local yoe = y - era * 400
  local doy = (153 * (m + (m > 2 and -3 or 9)) + 2) // 5 + d - 1
  local days = era * 146097 + yoe * 365 + yoe // 4 - yoe // 100 + doy - 719468
  local sign, oh, om = rest:match("([+-])(%d%d):?(%d%d)$")
  local offset = sign and (tonumber(oh) * 3600 + tonumber(om) * 60) * (sign == "-" and -1 or 1) or 0
  return days * 86400 + tonumber(h) * 3600 + tonumber(mi) * 60 + tonumber(sec) - offset
end

-- How long ago a feed's date was, as Kolahal says it ("3 d"), or nil when it isn't such a date.
local function age(date)
  local t = timeOf(date)
  return t and fmt.ago(t) or nil
end

-- How long ago a feed's item came out: its time where the feed's date could be read, else its date.
local function itemAge(item)
  return item.time and fmt.ago(item.time) or age(item.date)
end

-- The picture of a repo's owner, a user's or an organization's, at a row's size. Nil when it isn't owner/repo.
local function ownerPicture(repo)
  local owner = repo:match("^([%w%-]+)/[^/]+$")
  return owner and ("https://github.com/" .. owner .. ".png?size=96") or nil
end

-- The tag of a release, the end of its link (…/releases/tag/v1.2.0), else its title. The link writes
-- some characters as %XX: %40scope%2Fname%401.2.0 is @scope/name@1.2.0.
local function tagOf(item)
  local link = (item.link or ""):match("^https?://%S+$")
  local tag = link and link:match("/releases/tag/([^/?#]+)$")
  if not tag then return item.title or "?" end
  local plain = tag:gsub("%%(%x%x)", function(h) return string.char(tonumber(h, 16)) end)
  return utf8.len(plain) and not plain:find("%c") and plain or tag
end

-- A repo's newest release, as the last check, the card or its page found it: { tag, date, link },
-- or nil before the first. The page of repos shows it without asking GitHub.
-- The tag is read from the link again: up to 1.9 it was kept with its %XX.
local function newestOf(repo)
  local tag, date, link = (store.get("newest:" .. repo) or ""):match("^([^\t]*)\t([^\t]*)\t(.*)$")
  if tag then return { tag = tagOf{ link = link, title = tag }, date = date, link = link } end
end

-- Keeps a repo's newest release from its feed's first item.
local function keepNewest(repo, item)
  if not item then return end
  local link = (item.link or ""):match("^https?://%S+$") or ""
  store.set("newest:" .. repo, tagOf(item) .. "\t" .. (item.date or "") .. "\t" .. link)
end

local function plural(n, one, many) return n .. " " .. (n == 1 and one or many) end

-- A row of a repo's newest release, on the card and the page: the repo's name and its owner's
-- picture, the release's tag as a chip, and how old it is at the row's end. [newest] is { tag, date }.
local function repoRow(repo, newest)
  return {
    title = repo,
    image = ownerPicture(repo),
    detail = newest.tag ~= "" and fmt.tag(newest.tag) or nil,
    trailing = age(newest.date),
  }
end

-- The rows of [entries] ({ row, time }) in order of their release, the newest first; rows without
-- one keep their order after them.
local function newestFirst(entries)
  for i, e in ipairs(entries) do e.at = i end
  table.sort(entries, function(a, b)
    if (a.time ~= nil) ~= (b.time ~= nil) then return a.time ~= nil end
    if a.time and a.time ~= b.time then return a.time > b.time end
    return a.at < b.at
  end)
  local rows = {}
  for i, e in ipairs(entries) do rows[i] = e.row end
  return rows
end

-- The page's button: Add, a form of the repo's owner/name.
local ADD = {
  label = "Add", icon = "add", args = "add",
  form = {
    title = "Add a repository",
    fields = { { name = "repo", kind = "text", label = "Repository", hint = "owner/name", max = 100 } },
  },
}

-- The page of watched repos: each with its owner's picture, its newest release and how old it is,
-- the newest release first. A tap opens the page of its releases over this one; its menu has Open on GitHub and Stop
-- watching. Refresh, and a drag down, check every repo; after 6 hours the page says its age, as the
-- card does. Returns false where no page opens.
local function showList(repos)
  local entries = {}
  for i, repo in ipairs(repos) do
    local newest = newestOf(repo)
    local row = newest and repoRow(repo, newest) or { title = repo, image = ownerPicture(repo), detail = "Not checked yet" }
    if newest and newest.tag == "" then row.detail = "No releases yet" end
    row.tap = { args = "repo " .. repo, page = "plugin", label = "Show its releases" }
    row.menu = {
      { label = "Open on GitHub", url = "https://github.com/" .. repo .. "/releases" },
      {
        label = "Stop watching", args = "rm " .. repo, danger = true,
        form = { title = "Stop watching " .. (repo:match("/(.+)$") or repo) .. "?", button = "Stop" },
      },
    }
    entries[i] = { row = row, time = newest and timeOf(newest.date) }
  end
  local rows = newestFirst(entries)
  return page.show{
    title = "GitHub releases",
    subtitle = plural(#repos, "repository", "repositories"),
    cards = { { kind = "list", avatars = true, items = rows, empty = "No repositories yet. Tap Add to watch one" } },
    buttons = { ADD },
    refresh = { args = "check" },
    staleAfter = 6 * 3600,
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

-- releases repo owner/repo: the page of its releases, as many as its feed gives, read with rss.fetch
-- (none counts as seen), or its last 12 as lines in the log where no page opens. A row has the
-- release's name, its tag as a chip where the name isn't the tag, and how old it is.
if cmd == "repo" then
  if not arg:match("^[%w%.%-_]+/[%w%.%-_]+$") then return hint("Usage: releases repo owner/repo") end
  local read, feed = pcall(rss.fetch, "https://github.com/" .. arg .. "/releases.atom")
  if not read then return log(arg, fmt.color("bad", "Couldn't fetch its releases") .. ": " .. tostring(feed)) end
  local items = feed.items or {}
  if indexOf(repos, arg) then keepNewest(arg, items[1]) end
  local rows = {}
  for i, item in ipairs(items) do
    local link = (item.link or ""):match("^https?://%S+$")
    local tag = tagOf(item)
    local title = item.title or tag
    rows[i] = {
      title = title,
      detail = tag ~= title and fmt.tag(tag) or nil,
      trailing = itemAge(item),
      tap = link and { url = link } or nil,
    }
  end
  if mayShow and page.show{
    title = "GitHub releases",
    subtitle = arg,
    cards = { { kind = "list", items = rows, empty = "No releases yet" } },
    buttons = { { label = "Open on GitHub", url = "https://github.com/" .. arg .. "/releases" } },
    refresh = { args = "repo " .. arg },
    staleAfter = 3600,
  } then return end
  if #items == 0 then return log(arg, "No releases yet", { url = "https://github.com/" .. arg .. "/releases" }) end
  for i, item in ipairs(items) do
    if i > 12 then break end
    local when = itemAge(item)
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
    return log("Watching " .. arg, plural(#repos, "repo", "repos"), { url = "https://github.com/" .. arg .. "/releases" })
  else
    if not i then return hint(arg .. " isn't watched") end
    -- As it was added: its capitals may differ from the typed ones. Added again later, its first
    -- check is a first one again, and announces no release that came out meanwhile.
    arg = table.remove(repos, i)
    saveRepos(repos)
    for _, key in ipairs({ "newest:", "init:", "failed:" }) do store.set(key .. arg, nil) end
    if started == "page" and showList(repos) then return end
    return log("Stopped watching " .. arg, plural(#repos, "repo", "repos") .. " left")
  end
end

-- releases check is releases: the page's Refresh, which then shows the page again.
local fromPage = cmd == "check" and mayShow and started ~= nil
if cmd == "check" then cmd = "" end

if cmd ~= "" then
  return hint("Usage: releases [add|rm owner/repo | list | repo owner/repo]")
end

-- ---------------------------------------------------------------- widget

-- Its widget: a row for each watched repo, with its newest release and how old that is, the newest
-- release first, as on the page. A tap on
-- a row opens the release, and a tap elsewhere on the card opens the page. Only a placed widget is
-- filled, because this reads each feed once more.
-- It reads with rss.fetch: the releases it shows must not count as seen for the check below.
if widget and (quiet or allowed("widget")) then
  local rows, times, failed, why = {}, {}, 0, nil
  for i, repo in ipairs(repos) do
    if i > 12 then break end -- a list keeps 12 rows
    local read, feed = pcall(rss.fetch, "https://github.com/" .. repo .. "/releases.atom")
    local newest = read and (feed.items or {})[1]
    keepNewest(repo, newest)
    if newest then
      local link = (newest.link or ""):match("^https?://%S+$")
      rows[i] = repoRow(repo, { tag = tagOf(newest), date = newest.date })
      rows[i].tap = link and { url = link } or nil
      times[i] = timeOf(newest.date)
    elseif read then
      store.set("newest:" .. repo, "\t\t")
      rows[i] = { title = repo, image = ownerPicture(repo), detail = "No releases yet" }
    else
      -- One repo that can't be read (renamed, removed) doesn't hide the others.
      rows[i] = { title = repo, image = ownerPicture(repo), detail = "Couldn't read its releases", color = "bad" }
      failed, why = failed + 1, why or tostring(feed)
    end
  end
  local entries = {}
  for i, row in ipairs(rows) do entries[i] = { row = row, time = times[i] } end
  rows = newestFirst(entries)
  if #rows > 0 and failed == #rows then
    -- Nothing could be read, so the card keeps what it has. In a run for the widget this is an
    -- error, so the run counts as failed.
    if quiet then error("Couldn't read the releases: " .. why, 0) end
  else
    -- It runs every 3 hours: content counts as old only after 6, so the card shows no age between runs.
    -- Owners' pictures are round, as people's are.
    widget.show{
      icon = "code", items = rows, avatars = true, empty = "No repos: releases add owner/repo",
      tap = { args = "list", page = "plugin", label = "Show the repositories" },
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
  local failedKey = "failed:" .. repo
  if not ok then
    -- On the timer, once for a repo until it can be read again: one that was deleted or made private
    -- would add a line every 3 hours.
    if started ~= "every" or store.get(failedKey) == nil then
      log(repo, fmt.color("bad", "Couldn't fetch its releases") .. ": " .. tostring(feed))
    end
    if started == "every" then store.set(failedKey, "1") end
  else
    store.set(failedKey, nil)
    local items = feed.items or {}
    local firstKey = "init:" .. repo
    -- Its newest, for the page. rss.fresh gives only new releases: none on a later check says nothing.
    keepNewest(repo, items[1])
    if #items == 0 and newestOf(repo) == nil then
      -- A repo without releases, or one whose releases were all seen before (it was watched once, then
      -- not, and added again): rss.fresh gives nothing for either, so its feed is read once with
      -- rss.fetch, which counts nothing as seen.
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
