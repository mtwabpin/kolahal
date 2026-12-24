-- mines.lua: find every mine by the numbers around it, with no guessing. No network, no permissions.
-- @command
-- @desc Minesweeper in three levels: the first tap is always safe, and no board needs a guess. Tap to open, hold to flag. It goes on where you left it
-- @usage []
-- @title Mines
-- @icon flag
-- @author Kolahal
-- @version 1.0
-- @widget stat 2x1
-- @page
-- @web game.css, game.js, rules.js, mines.html
-- @tags mines, minesweeper, game, puzzle, logic
-- @requires 1.16.0
--
-- Usage:
--   gui mines              the game on its page
--   mines                  how the game stands, in the log
--
-- Its widget, once you placed it on the widgets page, shows how many mines are left to find, or your best time. A tap
-- opens the game.
--
-- The game is web/mines.html, and its rules and the laying of the mines are web/rules.js. The page has no storage, so it
-- runs this plugin after a move or a few quick ones: "save <number of the save> <level> <on|won|lost> <seconds>
-- <fields across> <the fields>" (toText in rules.js).

local LEVELS = { e = "Easy", m = "Medium", h = "Hard" }
local ORDER = { "h", "m", "e" }

local words = args or {}
local started = event and event.name
local function number(text) return math.tointeger(tonumber(text or "")) end

-- Two saves can end in another order than they began: the newest counts.
if words[1] == "save" and started == "page" then
  local n, level, result, seconds, wide, game = number(words[2]), words[3], words[4], number(words[5]), number(words[6]), words[7]
  if n and LEVELS[level] and seconds and wide and game and #game <= 120 and n > (number(store.get("n")) or 0) then
    local best = number(store.get("best-" .. level))
    if result == "won" and (not best or seconds < best) then store.set("best-" .. level, tostring(seconds)) end
    store.set("n", tostring(n))
    store.set("level", level)
    store.set("result", result)
    store.set("seconds", tostring(seconds))
    store.set("wide", tostring(wide))
    store.set("game", game)
  end
elseif #words > 0 and not started then
  return log(fmt.color("muted", "Usage: mines"), "'gui mines' opens the game")
end

local game, level, result = store.get("game"), store.get("level") or "e", store.get("result")
local best, bestText = {}, {}
local function clock(s) return string.format("%d:%02d", s // 60, s % 60) end
for _, id in ipairs(ORDER) do
  best[id] = number(store.get("best-" .. id))
  if best[id] then bestText[#bestText + 1] = { value = clock(best[id]), label = LEVELS[id] } end
end
local function count(signs) return select(2, (game or ""):gsub("[" .. signs .. "]", "")) end
local playing = game and result == "on"
local left = count("mF") - count("fF")

if widget then
  local shows = { title = "Mines", icon = "flag", staleAfter = 604800, tap = { args = "open", page = "plugin", label = playing and "Go on" or "New game" } }
  if playing then
    shows.value, shows.label = left, left == 1 and "Mine left" or "Mines left"
    if #bestText > 0 then shows.more = bestText end
  elseif #bestText > 0 then
    -- The best time of the level of the last game, or of the hardest one won.
    local id = best[level] and level or best.h and "h" or best.m and "m" or "e"
    shows.value, shows.label = clock(best[id]), "Best, " .. LEVELS[id]:lower()
  else
    shows.value, shows.label = "New", "Game of Mines"
  end
  widget.show(shows)
end
if started == "widget" then return end

local shown = page.show{
  title = "Mines",
  subtitle = game and LEVELS[level] or nil,
  cards = { {
    kind = "web", file = "mines.html",
    data = {
      n = number(store.get("n")) or 0, game = game, level = level, wide = number(store.get("wide")),
      seconds = number(store.get("seconds")), best = best,
    },
    alt = "Minesweeper: fields to open, with the number of mines around each. The game needs Android 11 or newer, and an up to date Android System WebView.",
  } },
  staleAfter = 604800, -- a game doesn't get old
}
if not shown and not started then
  local line = not game and "no game yet" or playing and LEVELS[level]:lower() .. ", " .. left .. (left == 1 and " mine" or " mines") .. " left"
    or result == "won" and LEVELS[level]:lower() .. ", all clear" or LEVELS[level]:lower() .. ", you hit a mine"
  local times = {}
  for _, b in ipairs(bestText) do times[#times + 1] = b.label .. " " .. b.value end
  log("Mines: " .. line, (#times > 0 and "Best: " .. table.concat(times, ", ") .. "\n" or "") .. "'gui mines' opens the game")
end
