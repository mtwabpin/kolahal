-- element.lua — one chemical element a day: its symbol, name, number and a short fact. No network.
-- @command
-- @desc One chemical element a day, with its symbol, number and a short fact: a widget and a page
-- @title Element of the day
-- @icon science
-- @author Kolahal
-- @version 1.1
-- @widget stat 2x2
-- @page
-- @tags element, chemistry, science, learning
-- @requires 0.5.38
--
-- Usage:
--   element                     today's element in the log
--   gui element                 today's element on a page
--
-- Its widget, once you placed it on the widgets page, shows today's element: its symbol large,
-- its name and a short fact under it, and its atomic number. A tap on it opens its page: the
-- symbol large with the name under it, the atomic number, the period and the group (or the
-- series, for a lanthanide or an actinide), and the fact. Each day brings the next element of a
-- fixed shuffled order, so every one of the 118 comes round before any of them comes again. The
-- card's content is old at midnight, so the widgets page runs it for the new day's element when it
-- next shows the card. With its page switched off on its sheet, a tap writes the element to the
-- log, as a typed command does.
--
-- The table of elements is in the script. It needs no access.

-- What started this run: the widgets page ("widget"), a tap ("action"), or you (nil).
local started = event and event.name

-- Every element by atomic number: its symbol, its name and a fact. A fact is short, so that the
-- name, " · " and the fact fit the card's label of 60 characters.
local ELEMENTS = {
  { "H", "Hydrogen", "The most common element in the universe" },
  { "He", "Helium", "Lighter than air; fills party balloons" },
  { "Li", "Lithium", "Used in rechargeable phone batteries" },
  { "Be", "Beryllium", "Used in the mirrors of space telescopes" },
  { "B", "Boron", "Used in heat-resistant borosilicate glass" },
  { "C", "Carbon", "Diamond and graphite are both pure carbon" },
  { "N", "Nitrogen", "Makes up about 78% of the air" },
  { "O", "Oxygen", "About 21% of the air; needed for breathing" },
  { "F", "Fluorine", "Added to toothpaste as fluoride" },
  { "Ne", "Neon", "Glows red-orange in neon signs" },
  { "Na", "Sodium", "Part of table salt, sodium chloride" },
  { "Mg", "Magnesium", "Burns with a bright white light" },
  { "Al", "Aluminum", "The most common metal in the Earth's crust" },
  { "Si", "Silicon", "Found in sand; computer chips are made of it" },
  { "P", "Phosphorus", "Used in fertilizers and on matchboxes" },
  { "S", "Sulfur", "A yellow solid found near volcanoes" },
  { "Cl", "Chlorine", "Used to disinfect drinking and pool water" },
  { "Ar", "Argon", "Almost 1% of the air; fills light bulbs" },
  { "K", "Potassium", "Found in bananas; plants and nerves need it" },
  { "Ca", "Calcium", "Builds bones and teeth" },
  { "Sc", "Scandium", "Added to aluminum for light sports gear" },
  { "Ti", "Titanium", "Used in aircraft and medical implants" },
  { "V", "Vanadium", "Added to steel to make tools stronger" },
  { "Cr", "Chromium", "Makes stainless steel resist rust" },
  { "Mn", "Manganese", "Used in steel and in alkaline batteries" },
  { "Fe", "Iron", "Found in blood and the Earth's core" },
  { "Co", "Cobalt", "Gives glass and paint a deep blue" },
  { "Ni", "Nickel", "Used in stainless steel and coins" },
  { "Cu", "Copper", "Carries electricity in most wires" },
  { "Zn", "Zinc", "Coats steel to stop it from rusting" },
  { "Ga", "Gallium", "Melts in the hand; used in LEDs" },
  { "Ge", "Germanium", "Used in fiber optics and infrared lenses" },
  { "As", "Arsenic", "Poisonous; used in some semiconductors" },
  { "Se", "Selenium", "Needed in small amounts; found in Brazil nuts" },
  { "Br", "Bromine", "A red-brown liquid at room temperature" },
  { "Kr", "Krypton", "A noble gas used in photo flash lamps" },
  { "Rb", "Rubidium", "Used in atomic clocks" },
  { "Sr", "Strontium", "Gives fireworks their red color" },
  { "Y", "Yttrium", "Used in white LEDs and lasers" },
  { "Zr", "Zirconium", "Used to make cubic zirconia gems" },
  { "Nb", "Niobium", "Used in the magnets of MRI scanners" },
  { "Mo", "Molybdenum", "Added to steel to make it hard and strong" },
  { "Tc", "Technetium", "Radioactive; used in medical imaging" },
  { "Ru", "Ruthenium", "A rare metal used in hard drives" },
  { "Rh", "Rhodium", "Used in car catalytic converters" },
  { "Pd", "Palladium", "Used in catalytic converters and dentistry" },
  { "Ag", "Silver", "Conducts electricity better than any metal" },
  { "Cd", "Cadmium", "Used in nickel-cadmium batteries" },
  { "In", "Indium", "Used in touch screens as indium tin oxide" },
  { "Sn", "Tin", "Coats steel food cans; used in solder" },
  { "Sb", "Antimony", "Used in flame retardants and lead batteries" },
  { "Te", "Tellurium", "Used in some solar panels" },
  { "I", "Iodine", "Added to table salt for a healthy thyroid" },
  { "Xe", "Xenon", "A noble gas used in bright car headlights" },
  { "Cs", "Cesium", "Atomic clocks use it to define the second" },
  { "Ba", "Barium", "Gives fireworks a green color" },
  { "La", "Lanthanum", "Used in camera lenses and hybrid car batteries" },
  { "Ce", "Cerium", "Used in lighter flints and to polish glass" },
  { "Pr", "Praseodymium", "Colors glass and ceramics yellow" },
  { "Nd", "Neodymium", "Makes the strongest permanent magnets" },
  { "Pm", "Promethium", "Radioactive; once used in luminous paint" },
  { "Sm", "Samarium", "Used in strong samarium-cobalt magnets" },
  { "Eu", "Europium", "Gives the red glow in old TV screens" },
  { "Gd", "Gadolinium", "Used in contrast agents for MRI scans" },
  { "Tb", "Terbium", "Gives green light in screens and lamps" },
  { "Dy", "Dysprosium", "Helps magnets in electric car motors" },
  { "Ho", "Holmium", "Used in lasers for kidney stone surgery" },
  { "Er", "Erbium", "Amplifies light signals in fiber optic cables" },
  { "Tm", "Thulium", "A rare earth metal used in some lasers" },
  { "Yb", "Ytterbium", "Used in some of the most precise clocks" },
  { "Lu", "Lutetium", "Used in the detectors of PET scanners" },
  { "Hf", "Hafnium", "Used in nuclear reactor control rods" },
  { "Ta", "Tantalum", "Used in capacitors in phones and laptops" },
  { "W", "Tungsten", "Has the highest melting point of all metals" },
  { "Re", "Rhenium", "Used in jet engine turbine blades" },
  { "Os", "Osmium", "With iridium, the densest of all elements" },
  { "Ir", "Iridium", "Used in long-life spark plugs" },
  { "Pt", "Platinum", "Used in jewelry and catalytic converters" },
  { "Au", "Gold", "Does not tarnish; used in jewelry and electronics" },
  { "Hg", "Mercury", "The only metal liquid at room temperature" },
  { "Tl", "Thallium", "Highly toxic; once used in rat poison" },
  { "Pb", "Lead", "Dense and soft; used in car batteries" },
  { "Bi", "Bismuth", "Used in some stomach remedies" },
  { "Po", "Polonium", "Discovered by Marie and Pierre Curie" },
  { "At", "Astatine", "The rarest natural element in the Earth's crust" },
  { "Rn", "Radon", "A radioactive gas that seeps from the ground" },
  { "Fr", "Francium", "Radioactive and extremely rare in nature" },
  { "Ra", "Radium", "Once used in glowing watch dials" },
  { "Ac", "Actinium", "Radioactive; studied for cancer treatment" },
  { "Th", "Thorium", "Radioactive; once used in gas lamp mantles" },
  { "Pa", "Protactinium", "A rare, radioactive solid metal" },
  { "U", "Uranium", "Fuel for nuclear power plants" },
  { "Np", "Neptunium", "The first element found beyond uranium" },
  { "Pu", "Plutonium", "Powers space probes such as Voyager" },
  { "Am", "Americium", "Used in household smoke detectors" },
  { "Cm", "Curium", "Named after Marie and Pierre Curie" },
  { "Bk", "Berkelium", "Named after Berkeley, California" },
  { "Cf", "Californium", "Used to start up nuclear reactors" },
  { "Es", "Einsteinium", "Named after Albert Einstein" },
  { "Fm", "Fermium", "Named after physicist Enrico Fermi" },
  { "Md", "Mendelevium", "Named after Dmitri Mendeleev" },
  { "No", "Nobelium", "Named after Alfred Nobel" },
  { "Lr", "Lawrencium", "Named after Ernest Lawrence" },
  { "Rf", "Rutherfordium", "Named after Ernest Rutherford" },
  { "Db", "Dubnium", "Named after Dubna, a Russian research town" },
  { "Sg", "Seaborgium", "Named after chemist Glenn Seaborg" },
  { "Bh", "Bohrium", "Named after physicist Niels Bohr" },
  { "Hs", "Hassium", "Named after the German state of Hesse" },
  { "Mt", "Meitnerium", "Named after physicist Lise Meitner" },
  { "Ds", "Darmstadtium", "Named after Darmstadt in Germany" },
  { "Rg", "Roentgenium", "Named after X-ray pioneer Wilhelm Röntgen" },
  { "Cn", "Copernicium", "Named after astronomer Copernicus" },
  { "Nh", "Nihonium", "The first element found in Japan" },
  { "Fl", "Flerovium", "Named after a Russian nuclear research lab" },
  { "Mc", "Moscovium", "Named after the Moscow region" },
  { "Lv", "Livermorium", "Named after Livermore lab in California" },
  { "Ts", "Tennessine", "Named after the US state of Tennessee" },
  { "Og", "Oganesson", "The heaviest element known" },
}

-- The order the elements come in: 1 to 118, shuffled once by a fixed sequence of numbers, so it is
-- the same on every phone and every day. A small generator of its own (a linear congruential one)
-- makes the sequence; math.random would give another order on each run.
local function order()
  local list, n, state = {}, #ELEMENTS, 20261204
  for i = 1, n do list[i] = i end
  for i = n, 2, -1 do
    state = (state * 1103515245 + 12345) % 2147483648
    local j = state % i + 1
    list[i], list[j] = list[j], list[i]
  end
  return list
end

-- The day's number since 1 January 1970 by the calendar, whatever the time zone: the date counts,
-- not the clock. The way of counting is Howard Hinnant's days_from_civil.
local function dayNumber(t)
  local y, m, d = t.year, t.month, t.day
  if m <= 2 then y = y - 1 end
  local era = (y >= 0 and y or y - 399) // 400
  local yoe = y - era * 400
  local doy = (153 * (m > 2 and m - 3 or m + 9) + 2) // 5 + d - 1
  local doe = yoe * 365 + yoe // 4 - yoe // 100 + doy
  return era * 146097 + doe - 719468
end

-- Today's element: the day's place in the shuffled order, which starts again every 118 days. Any
-- 118 days in a row hold each element once.
local now = os.date("*t")
local shuffled = order()
local number = shuffled[dayNumber(now) % #shuffled + 1]
local symbol, name, fact = table.unpack(ELEMENTS[number])

-- The element's place in the periodic table, from its atomic number: its period (row) and its
-- group (column, 1 to 18). Lanthanum to lutetium and actinium to lawrencium, the two rows under
-- the table, have no group: their series instead ("Lanthanide", "Actinide").
local function place(z)
  local starts = { 1, 3, 11, 19, 37, 55, 87, 119 }
  local period = 1
  while z >= starts[period + 1] do period = period + 1 end
  local i = z - starts[period] -- its place in the row, from 0
  if period == 1 then return period, z == 1 and 1 or 18 end
  if period <= 3 then return period, i < 2 and i + 1 or i + 11 end
  if period <= 5 then return period, i + 1 end
  if i < 2 then return period, i + 1 end
  if i <= 16 then return period, nil, period == 6 and "Lanthanide" or "Actinide" end
  return period, i - 13
end

-- Its widget: the symbol large, the name and the fact as its label, and the atomic number beside.
-- A tap opens its page. The content is old at midnight, so the widgets page runs it again for the
-- new day as soon as it is seen.
if widget then
  local midnight = os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 })
  widget.show{
    title = "Element of the day", icon = "science",
    color = "warn",
    value = symbol,
    label = name .. " · " .. fact,
    more = { { value = tostring(number), label = "Number" } },
    tap = { args = "", page = "plugin", label = "Show the element" },
    staleAfter = math.max(60, midnight - os.time()),
  }
end

-- A tap, or gui element: its page. The symbol large with the name under it, and its number, its
-- period and its group (or its series) beside; the fact under them. The page's title is the
-- plugin's, so the line under it is empty and the name is said once.
if started == nil or started == "action" or started == "page" then
  local period, group, series = place(number)
  local shown = page.show{
    title = "Element of the day",
    cards = {
      { kind = "stat", size = "4x2", icon = "science", color = "warn", value = symbol, label = name,
        more = {
          { value = tostring(number), label = "atomic number" },
          { value = tostring(period), label = "period" },
          group and { value = tostring(group), label = "group" } or { value = series, label = "series" },
        } },
      { kind = "text", text = fact },
    },
  }
  if shown then return end
end

-- Typed, or a tap with its page switched off: the element in the log, with its fact under it. A
-- run for the widgets page logs nothing.
if started == nil or started == "action" then
  log(name .. " (" .. symbol .. "), element " .. number, fact)
end
