-- molecules.lua: well-known molecules as models to turn with a finger. No network, no permissions.
-- @command
-- @desc Twelve well-known molecules, from water to DNA, each a 3D model you turn and zoom, with its formula and a fact
-- @usage [water|carbon dioxide|methane|ammonia|ethanol|benzene|caffeine|aspirin|glucose|vitamin c|buckminsterfullerene|dna]
-- @title Molecules
-- @icon hub
-- @author Kolahal
-- @version 1.1
-- @page
-- @web molecules.html, shapes.js, dna.js, draw.js
-- @tags molecule, chemistry, science, learning, 3d, atom, formula, school, dna, caffeine
-- @requires 1.15.0
--
-- Usage:
--   gui molecules             the molecules on their page
--   gui molecules caffeine    one molecule, to turn with a finger
--   molecules                 the molecules and their formulas in the log
--   molecules caffeine        one molecule in the log: its formula and a fact
--
-- A molecule can be named by its formula or a short name too: h2o, co2, c60, alcohol.
--
-- The model is a web card, which needs Android 11: web/molecules.html, with the shapes in web/shapes.js and web/dna.js and
-- the drawing in web/draw.js. A drag turns it, a tap on an atom names it, and a double tap shows that atom from
-- closer, or the whole molecule again. From Kolahal 1.28.0 two fingers zoom and move it: before that, a web card got one
-- finger only. It turns by itself for the first ten seconds, and draws nothing while it stands still. README.md says
-- where the shapes come from.
--
-- To add one, put its shape in web/shapes.js and an entry with the same id here.

local MOLECULES = {
  { id = "water", name = "Water", formula = "H₂O",
    fact = "Its two bonds meet at an angle of 104.5°, so one side of it is slightly negative and the other slightly positive." },
  { id = "carbon-dioxide", name = "Carbon dioxide", formula = "CO₂",
    fact = "Its three atoms are in a straight line, with a double bond on each side of the carbon." },
  { id = "methane", name = "Methane", formula = "CH₄",
    fact = "It is the main part of natural gas, and its four hydrogens are as far from each other as they can be." },
  { id = "ammonia", name = "Ammonia", formula = "NH₃",
    fact = "Most of the ammonia that factories make becomes fertilizer." },
  { id = "ethanol", name = "Ethanol", formula = "C₂H₆O", also = "alcohol",
    fact = "It is the alcohol in beer and wine, where yeast makes it from sugar." },
  { id = "benzene", name = "Benzene", formula = "C₆H₆",
    fact = "The six bonds of its ring are all equally long, though they are drawn as three single and three double ones." },
  { id = "caffeine", name = "Caffeine", formula = "C₈H₁₀N₄O₂",
    fact = "It keeps you awake by blocking adenosine, a substance in the brain that makes you sleepy." },
  { id = "aspirin", name = "Aspirin", formula = "C₉H₈O₄",
    fact = "It eases pain and lowers a fever, and it makes blood slower to clot." },
  { id = "glucose", name = "Glucose", formula = "C₆H₁₂O₆", also = "dextrose",
    fact = "It is the sugar in your blood, which your cells break down for energy." },
  { id = "vitamin-c", name = "Vitamin C", formula = "C₆H₈O₆", also = "ascorbic acid",
    fact = "The body needs it to make collagen, and people can't make it themselves, so it has to come from food." },
  { id = "buckminsterfullerene", name = "Buckminsterfullerene", formula = "C₆₀", also = "buckyball",
    fact = "Its 60 atoms are the corners of 12 pentagons and 20 hexagons, the pattern of a classic soccer ball." },
  { id = "dna", name = "DNA", formula = "12 base pairs", more = ": CGCGAATTCGCG",
    fact = "Its two strands wind around each other to the right, with about ten pairs of bases to a turn." },
}

-- A name as it is compared: small letters and digits alone, and the small digits of a formula as normal ones.
local SMALL = { ["₀"] = "0", ["₁"] = "1", ["₂"] = "2", ["₃"] = "3", ["₄"] = "4", ["₅"] = "5", ["₆"] = "6", ["₇"] = "7", ["₈"] = "8", ["₉"] = "9" }
local function plain(text)
  return (text:gsub("\226\130[\128-\137]", SMALL):lower():gsub("[^%w]", ""))
end

local asked = table.concat(args or {}, " ")

-- Without a name: all of them.
if plain(asked) == "" then
  local items, rows = {}, {}
  for i, m in ipairs(MOLECULES) do
    items[i] = { title = m.name, detail = m.formula, tap = { args = m.id, page = "plugin", label = "Open " .. m.name } }
    rows[i] = { m.name, m.formula }
  end
  local shown = page.show{
    title = "Molecules",
    subtitle = #MOLECULES .. " molecules",
    cards = { { kind = "list", items = items } },
    staleAfter = 604800, -- a molecule doesn't get old
  }
  if not shown then log("Molecules: " .. #MOLECULES, fmt.table(rows)) end
  return
end

-- The one asked for, by its name, its short name or its formula, or the only one that starts with these letters.
local word, at, starts = plain(asked), nil, {}
for i, m in ipairs(MOLECULES) do
  if word == plain(m.name) or word == plain(m.formula) or word == plain(m.also or "") then at = i end
  if plain(m.name):sub(1, #word) == word then starts[#starts + 1] = i end
end
if not at and #starts == 1 then at = starts[1] end
if not at then
  local names = {}
  for i, m in ipairs(MOLECULES) do names[i] = m.name end
  return log("There is no molecule called " .. asked, "Molecules: " .. table.concat(names, ", "))
end

local m = MOLECULES[at]
local formula = m.formula .. (m.more or "")
local function turn(other) return other and { label = other.name, args = other.id } or nil end
local shown = page.show{
  title = "Molecules",
  subtitle = m.name .. ", " .. at .. " of " .. #MOLECULES,
  cards = { {
    kind = "web", file = "molecules.html",
    data = { id = m.id, name = m.name, formula = formula, fact = m.fact },
    alt = m.name .. ", " .. formula .. ". " .. m.fact,
  } },
  previous = turn(MOLECULES[at - 1]),
  next = turn(MOLECULES[at + 1]),
  staleAfter = 604800,
}
if not shown then log(m.name .. ", " .. formula, m.fact) end
