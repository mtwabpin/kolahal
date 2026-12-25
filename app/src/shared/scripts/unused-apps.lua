-- unused-apps.lua — the apps you haven't opened for 30 days or more, the longest unused first, and a page of them all. No network.
-- @title Unused apps
-- @icon apps
-- @desc The apps you haven't opened for a month, to tidy up: a widget. Its page lists every one
-- @author Kolahal
-- @version 1.6
-- @widget list 4x2
-- @page list
-- @uses usage
-- @option days 30 [number 7..365 days] How long an app is not opened to count
-- @tags apps, usage, storage, list
-- @requires 1.18.0
--
-- Usage:
--   gui unused-apps     its page: every app not opened for 30 days or more
--
-- Its widget, once you placed it on the widgets page, lists the apps you haven't opened for 30 days
-- or more, each with its icon, the days since and its size. An app Android has no use recorded
-- for says so. A tap on it opens its page: every such app, up to 50, the same way. A drag down at
-- the top looks again. With its page switched off on its sheet, a tap logs the whole list, as a run
-- by hand (plugin run unused-apps) does. The `storage` command lists them too: there a long-press
-- on one offers its info and uninstall.
-- It needs usage access for Kolahal (allow usage) and its own "Your app usage" switch. Without
-- them the card says so, and a tap opens the page, which says what to do.

-- What started this run: the widgets page ("widget"), a tap ("action"), a tap on its page ("page"),
-- or you (nil).
local started = event and event.name
-- A run that opens the page or logs the list: one you started, a tap, or a tap on the page.
local asked = started == nil or (args or {})[1] == "list"
local days = math.max(7, math.min(365, math.floor(tonumber(options.days) or 30)))
local apps = usage.unused(days)

-- Nil without usage access or the switch: the card says so, and a tap opens the page, which says
-- what to do; where no page opens, the log does. The page is old after a minute, so it looks again
-- once you come back with access on.
if apps == nil then
  if widget then
    widget.show{ icon = "moon", items = {}, empty = "Needs usage access", tap = { args = "list", page = "plugin", label = "Show what to do" } }
  end
  if asked then
    local shown = page.show{
      title = "Unused apps",
      subtitle = "Needs usage access",
      refresh = { args = "list" },
      staleAfter = 60,
      cards = { { kind = "text", text = "Run " .. fmt.bold("allow usage") .. ", and turn on \"Your app usage\" on this plugin's sheet",
        caption = "Then pull down here to look again" } },
    }
    if not shown then
      log("Unused apps needs usage access", "Run allow usage, and turn on \"Your app usage\" on this plugin's sheet")
    end
  end
  return
end

-- A size as Android's Settings write it, and as the storage command does: "<1 MB", "410 MB", "1.2 GB".
local function size(bytes)
  if not bytes then return nil end
  if bytes >= 1e9 then return string.format("%.1f GB", bytes / 1e9) end
  if bytes < 1e6 then return "<1 MB" end
  return string.format("%d MB", math.floor(bytes / 1e6))
end

-- The days since the app was opened, or "Never used" for one Android has no use recorded for.
local function since(a) return a.days and (math.floor(a.days) .. " days") or "Never used" end

-- A row for each app, on the card and the page alike: its icon and name, its size under it, and
-- the days since it was opened at its end.
local rows = {}
for i, a in ipairs(apps) do
  rows[i] = { title = a.app, app = a.pkg, detail = size(a.bytes), trailing = since(a) }
end
local empty = "Every app you can uninstall was opened in the last " .. days .. " days"

if widget then
  widget.show{
    icon = "moon",
    items = rows,
    empty = empty,
    -- The list changes slowly: a new look when the card shows after 6 hours.
    staleAfter = 6 * 3600,
    -- The page opens at once; where no page opens, the tap logs the whole list.
    tap = { args = "list", page = "plugin", label = "Show the list" },
  }
end

-- A tap on the widget or gui unused-apps: the page. A run by hand, or where no page opens: the
-- whole list in the log.
if asked then
  local shown = page.show{
    title = "Unused apps",
    subtitle = (#apps > 0 and (#apps .. (#apps == 1 and " app" or " apps") .. " not opened") or "Not opened") .. " for " .. days .. " days or more",
    refresh = { args = "list" },
    -- The list changes slowly: the page is old after 6 hours, as the card is.
    staleAfter = 6 * 3600,
    cards = { { kind = "list", items = rows, empty = empty } },
  }
  if shown then return end
  if #apps == 0 then return log(empty) end
  local grid = { { "App", "Not opened", "Size" } }
  for _, a in ipairs(apps) do grid[#grid + 1] = { a.app, since(a), size(a.bytes) or "" } end
  log(#apps .. (#apps == 1 and " app" or " apps") .. " not opened for " .. days .. " days or more", fmt.table(grid, { header = true, align = "lrr" }))
end
