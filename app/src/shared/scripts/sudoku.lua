-- sudoku.lua: sudoku in three levels, made on the phone, each with one solution. No network, no permissions.
-- @command
-- @desc Sudoku in three levels, made on your phone, each with exactly one solution and no guessing. With notes and Undo, and it goes on where you left it
-- @usage []
-- @title Sudoku
-- @icon grid_on
-- @author Kolahal
-- @version 1.0
-- @widget progress 2x1
-- @page
-- @web game.css, game.js, rules.js, sudoku.html
-- @tags sudoku, game, puzzle, numbers, logic
-- @requires 1.16.0
--
-- Usage:
--   gui sudoku             the game on its page
--   sudoku                 how the game stands, in the log
--
-- Its widget, once you placed it on the widgets page, shows how much of the sudoku is filled in. A tap opens it.
--
-- The game is web/sudoku.html, and its rules and the making of a new one are web/rules.js. The page has no storage, so
-- it runs this plugin after a move: "save <number of the save> <level> <on|won> <the 81 fields>" (toText in rules.js).

local LEVELS = { e = "Easy", m = "Medium", h = "Hard" }

local words = args or {}
local started = event and event.name

-- Two saves can end in another order than they began: the newest counts.
if words[1] == "save" and started == "page" then
  local n, level, result, game = math.tointeger(tonumber(words[2])), words[3], words[4], words[5]
  if n and LEVELS[level] and game and #game <= 162 and n > (tonumber(store.get("n") or "") or 0) then
    if result == "won" and store.get("result") ~= "won" then
      store.set("wins-" .. level, tostring((math.tointeger(tonumber(store.get("wins-" .. level) or "")) or 0) + 1))
    end
    store.set("n", tostring(n))
    store.set("level", level)
    store.set("result", result)
    store.set("game", game)
  end
elseif #words > 0 and not started then
  return log(fmt.color("muted", "Usage: sudoku"), "'gui sudoku' opens the game")
end

local game, level, won = store.get("game"), store.get("level") or "m", store.get("result") == "won"
local wins, solved = {}, 0
for id in pairs(LEVELS) do
  wins[id] = math.tointeger(tonumber(store.get("wins-" .. id) or "")) or 0
  solved = solved + wins[id]
end

-- How many of the fields to fill in are empty: a capital letter with the sign after it is an empty one with notes, and
-- a small letter is a number of the sudoku itself.
local left, all = 0, 1
if game then
  local fields = game:gsub("%u.", ".")
  left = select(2, fields:gsub("%.", ""))
  all = math.max(1, 81 - select(2, fields:gsub("%l", "")))
end

if widget then
  local open = { args = "open", page = "plugin", label = game and not won and "Go on" or "New sudoku" }
  if game then
    widget.show{
      title = "Sudoku", icon = "grid_on", tap = open, staleAfter = 604800,
      value = all - left, max = all,
      text = won and "Solved" or left .. " left",
      label = LEVELS[level],
      color = won and "good" or nil,
    }
  else
    widget.show{ title = "Sudoku", icon = "grid_on", tap = open, staleAfter = 604800, value = 0, text = "New", label = "Sudoku" }
  end
end
if started == "widget" then return end

local shown = page.show{
  title = "Sudoku",
  subtitle = game and LEVELS[level] or nil,
  cards = { {
    kind = "web", file = "sudoku.html",
    data = { n = tonumber(store.get("n") or "") or 0, game = game, level = level, wins = wins },
    alt = "A sudoku to fill in. The game itself needs Android 11 or newer, and an up to date Android System WebView.",
  } },
  staleAfter = 604800, -- a game doesn't get old
}
if not shown and not started then
  local line = not game and "No sudoku yet" or won and LEVELS[level] .. " sudoku solved" or LEVELS[level] .. " sudoku, " .. left .. " left"
  log("Sudoku: " .. line, (solved > 0 and solved .. " solved so far\n" or "") .. "'gui sudoku' opens the game")
end
