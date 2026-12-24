-- 2048.lua: push equal tiles together until one says 2048. No network, no permissions.
-- @command
-- @desc 2048: swipe, and two equal tiles become one of twice the number. With Undo and your best score, and it goes on where you left it
-- @usage []
-- @title 2048
-- @icon grid_view
-- @author Kolahal
-- @version 1.0
-- @widget stat 2x1
-- @page
-- @web game.css, game.js, rules.js, 2048.html
-- @tags 2048, game, puzzle, numbers, tiles
-- @requires 1.16.0
--
-- Usage:
--   gui 2048               the game on its page
--   2048                   how the game stands, in the log
--
-- Its widget, once you placed it on the widgets page, shows the score and the largest tile. A tap opens the game.
--
-- The game is web/2048.html, and its rules are web/rules.js. The page has no storage, so it runs this plugin after a
-- move or a few quick ones: "save <number of the save> <score> <board> [<score> <board> before the last move]".

local words = args or {}
local started = event and event.name
local function number(text) return math.tointeger(tonumber(text or "")) end
local function board(text) return text and #text == 16 and text:match("^[0-9a-h]+$") or nil end

-- Two saves can end in another order than they began: the newest counts.
if words[1] == "save" and started == "page" then
  local n, score, game = number(words[2]), number(words[3]), board(words[4])
  if n and score and game and n > (number(store.get("n")) or 0) then
    store.set("n", tostring(n))
    store.set("score", tostring(score))
    store.set("game", game)
    store.set("scoreBefore", number(words[5]) and words[5] or nil)
    store.set("before", board(words[6]))
    if score > (number(store.get("best")) or 0) then store.set("best", tostring(score)) end
  end
elseif #words > 0 and not started then
  return log(fmt.color("muted", "Usage: 2048"), "'gui 2048' opens the game")
end

local game, score, best = store.get("game"), number(store.get("score")) or 0, number(store.get("best")) or 0
local top = 0
for sign in (game or ""):gmatch(".") do top = math.max(top, tonumber(sign, 36)) end
local largest = math.tointeger(2 ^ top)

-- 12345 as "12,345".
local function said(n)
  local text, k = tostring(n), nil
  repeat text, k = text:gsub("^(%d+)(%d%d%d)", "%1,%2") until k == 0
  return text
end

if widget then
  widget.show{
    title = "2048", icon = "grid_view", staleAfter = 604800,
    value = game and said(score) or "New",
    label = game and "Score in 2048" or "Game of 2048",
    more = game and { { value = said(largest), label = "Largest" }, { value = said(best), label = "Best" } } or nil,
    tap = { args = "open", page = "plugin", label = game and "Go on" or "New game" },
  }
end
if started == "widget" then return end

local shown = page.show{
  title = "2048",
  cards = { {
    kind = "web", file = "2048.html",
    data = {
      n = number(store.get("n")) or 0, game = game, score = score, best = best,
      before = store.get("before"), scoreBefore = number(store.get("scoreBefore")),
    },
    alt = "The game 2048. It needs Android 11 or newer, and an up to date Android System WebView.",
  } },
  staleAfter = 604800, -- a game doesn't get old
}
if not shown and not started then
  if game then
    log("2048: " .. said(score) .. " points, largest tile " .. said(largest), "Best: " .. said(best) .. "\n'gui 2048' opens the game")
  else
    log("2048: no game yet", "'gui 2048' opens the game")
  end
end
