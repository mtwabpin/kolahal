-- elements.lua: the 118 chemical elements, one each day, with a moving picture of each and a wallpaper of it. No network.
-- @command
-- @desc All 118 chemical elements, one each day: its electron shells and its crystal lattice as moving pictures, its facts, a wallpaper of it, and the periodic table. A widget and a page
-- @usage [<element>] [shells|lattice|table] | wallpaper [<element>] | daily on|off
-- @title Elements
-- @icon science
-- @author Kolahal
-- @version 2.8
-- @widget stat 2x2
-- @page
-- @shaders shells, lattice
-- @web table.html
-- @every 12h
-- @uses wallpaper, schedule
-- @tags element, chemistry, science, learning, periodic table, atom, wallpaper
-- @requires 1.15.0
--
-- Usage:
--   elements                    today's element in the log
--   elements iron               one element, by its name, its symbol (fe) or its number (26)
--   elements iron lattice       the same, and its picture shows the lattice from now on
--   elements wallpaper          today's element as the wallpaper
--   elements wallpaper iron     one element as the wallpaper
--   elements daily on           each day's element as the wallpaper, until elements daily off
--   gui elements                today's element on its page
--   gui elements iron           one element on its page
--   gui elements table          the periodic table, to go to any element
--
-- Its widget, once you placed it on the widgets page, shows today's element: its symbol large,
-- its name and a short fact under it, and its atomic number. A tap on it opens its page. Each day
-- brings the next element of a fixed shuffled order, so every one of the 118 comes round before any
-- of them comes again. The card's content is old at midnight, so the widgets page runs it for the
-- new day's element when it next shows the card.
--
-- The page has a moving picture of the element in one of two views. Shells shows its electrons on
-- their shells, and Lattice how its atoms sit in its solid. Both are simplified: sizes and distances
-- are not to scale. A tap opens the picture over the whole screen, where a finger turns the lattice
-- (Kolahal 1.27.0). Under it are its facts. What is only predicted, or not known, says so. A swipe or
-- the buttons at the bottom go to the elements before and after, by atomic number. Table shows the whole
-- periodic table: a tap picks an element, and Open goes to it (web/table.html).
--
-- Set as wallpaper puts a still picture of the element in that view on the lock screen and the home
-- screen. Android can't give back the wallpaper you had before. Change wallpaper daily is off until
-- you switch it on. It then sets today's element at once, and each new day's a little after midnight,
-- in the view you used last.
--
-- The pictures need Android 13. On an older phone the page has the words alone, and no wallpaper.
--
-- It uses wallpaper to set the picture, and schedule for the daily change. It asks for each when you
-- first use it. A run is planned only while the daily change is on.

-- What started this run: the widgets page ("widget"), a tap ("action"), its page ("page"), the daily
-- change ("schedule"), or you (nil).
local started = event and event.name

-- Every element by atomic number: its symbol, name, mass, category, electron configuration, electrons
-- per shell and state at room temperature; its structure, that structure's number in lattice.agsl and
-- a fact for the widget, short enough that the name, " · " and the fact fit its label of 60
-- characters; and the fact for the page. Then, where there is one: axes, the shape of its cell;
-- guess, what is only predicted ("c" its configuration, "s" its structure); and a note on its structure.
-- The table, from here
local ELEMENTS = {
  { "H", "Hydrogen", "1.0080", "reactive nonmetal", "1s1", "1", "gas",
    "hcp", 12, "The most common element in the universe",
    "Hydrogen is the most common element in the universe.",
    axes = { 120, 74.1 },
    note = "Hydrogen is a gas here. It freezes only at -259 °C, into a solid of whole H₂ molecules." },
  { "He", "Helium", "4.0026", "noble gas", "1s2", "2", "gas",
    "hcp", 13, "Lighter than air; fills party balloons",
    "Helium is lighter than air, so it lifts balloons and airships.",
    axes = { 140 },
    note = "Helium is a gas here. At normal pressure it never freezes, however cold it gets." },
  { "Li", "Lithium", "6.94", "alkali metal", "[He] 2s1", "2, 1", "solid",
    "bcc", 1, "Used in rechargeable phone batteries",
    "Lithium is used in rechargeable batteries for phones and electric cars." },
  { "Be", "Beryllium", "9.0122", "alkaline earth metal", "[He] 2s2", "2, 2", "solid",
    "hcp", 3, "Used in the mirrors of space telescopes",
    "The mirrors of the James Webb Space Telescope are made of beryllium.",
    axes = { 1, 1, 1.568, 90, 90, 120 } },
  { "B", "Boron", "10.81", "metalloid", "[He] 2s2 2p1", "2, 3", "solid",
    "rhombohedral", 25, "Used in heat-resistant borosilicate glass",
    "Boron is used to make heat-resistant borosilicate glass.",
    note = "One cluster of twelve atoms. The solid is built mostly of these, with about 105 atoms in each cell." },
  { "C", "Carbon", "12.011", "reactive nonmetal", "[He] 2s2 2p2", "2, 4", "solid",
    "hexagonal", 19, "Diamond and graphite are both pure carbon",
    "Diamond and graphite are both pure carbon.",
    note = "This is graphite. In diamond, each atom has four neighbors instead of three." },
  { "N", "Nitrogen", "14.007", "reactive nonmetal", "[He] 2s2 2p3", "2, 5", "gas",
    "hcp", 12, "Makes up about 78% of the air",
    "Nitrogen makes up about 78% of the air.",
    axes = { 155, 109.8 },
    note = "Nitrogen is a gas here. It freezes at -210 °C, into a solid of whole N₂ molecules." },
  { "O", "Oxygen", "15.999", "reactive nonmetal", "[He] 2s2 2p4", "2, 6", "gas",
    "cubic", 12, "About 21% of the air; needed for breathing",
    "Oxygen makes up about 21% of the air.",
    axes = { 152, 121 },
    note = "Oxygen is a gas here. It freezes at -219 °C, into a solid of whole O₂ molecules." },
  { "F", "Fluorine", "18.998", "halogen", "[He] 2s2 2p5", "2, 7", "gas",
    "cubic", 12, "Added to toothpaste as fluoride",
    "Fluorine is added to toothpaste as fluoride, which helps prevent tooth decay.",
    axes = { 147, 141.8 },
    note = "Fluorine is a gas here. It freezes at -220 °C, into a solid of whole F₂ molecules." },
  { "Ne", "Neon", "20.180", "noble gas", "[He] 2s2 2p6", "2, 8", "gas",
    "fcc", 2, "Glows red-orange in neon signs",
    "Neon glows red-orange in neon signs.",
    note = "Neon is a gas here. This is how its atoms sit once frozen, below -249 °C." },
  { "Na", "Sodium", "22.990", "alkali metal", "[Ne] 3s1", "2, 8, 1", "solid",
    "bcc", 1, "Part of table salt, sodium chloride",
    "Sodium is part of table salt, which is sodium chloride." },
  { "Mg", "Magnesium", "24.305", "alkaline earth metal", "[Ne] 3s2", "2, 8, 2", "solid",
    "hcp", 3, "Burns with a bright white light",
    "Magnesium burns with a brilliant white light." },
  { "Al", "Aluminum", "26.982", "post-transition metal", "[Ne] 3s2 3p1", "2, 8, 3", "solid",
    "fcc", 2, "The most common metal in the Earth's crust",
    "Aluminum is the most common metal in the Earth's crust." },
  { "Si", "Silicon", "28.085", "metalloid", "[Ne] 3s2 3p2", "2, 8, 4", "solid",
    "diamond", 5, "Found in sand; computer chips are made of it",
    "Silicon is the material most computer chips are made of." },
  { "P", "Phosphorus", "30.974", "reactive nonmetal", "[Ne] 3s2 3p3", "2, 8, 5", "solid",
    "orthorhombic", 18, "Used in fertilizers and on matchboxes",
    "The striking strip on a box of safety matches contains red phosphorus.",
    note = "This is black phosphorus, the most stable form. White and red phosphorus are built differently." },
  { "S", "Sulfur", "32.06", "reactive nonmetal", "[Ne] 3s2 3p4", "2, 8, 6", "solid",
    "orthorhombic", 24, "A yellow solid found near volcanoes",
    "Sulfur is a yellow solid that is often found near volcanoes.",
    note = "One S₈ molecule, a ring of eight atoms. The solid holds 128 atoms in each cell." },
  { "Cl", "Chlorine", "35.45", "halogen", "[Ne] 3s2 3p5", "2, 8, 7", "gas",
    "orthorhombic", 9, "Used to disinfect drinking and pool water",
    "Chlorine is used to disinfect drinking water and swimming pools.",
    axes = { 1, 0.716, 1.3141, 90, 90, 90 },
    note = "Chlorine is a gas here. This is how its Cl₂ molecules sit once frozen, below -101 °C." },
  { "Ar", "Argon", "39.95", "noble gas", "[Ne] 3s2 3p6", "2, 8, 8", "gas",
    "fcc", 2, "Almost 1% of the air; fills light bulbs",
    "Argon makes up almost 1% of the air.",
    note = "Argon is a gas here. This is how its atoms sit once frozen, below -189 °C." },
  { "K", "Potassium", "39.098", "alkali metal", "[Ar] 4s1", "2, 8, 8, 1", "solid",
    "bcc", 1, "Plants need it, so it is added to fertilizers",
    "Plants need potassium, so it is added to fertilizers." },
  { "Ca", "Calcium", "40.078", "alkaline earth metal", "[Ar] 4s2", "2, 8, 8, 2", "solid",
    "fcc", 2, "Builds bones and teeth",
    "Bones and teeth are built from a mineral that contains calcium." },
  { "Sc", "Scandium", "44.956", "transition metal", "[Ar] 3d1 4s2", "2, 8, 9, 2", "solid",
    "hcp", 3, "Added to aluminum for light sports gear",
    "Scandium is added to aluminum to make light, strong sports gear.",
    axes = { 1, 1, 1.594, 90, 90, 120 } },
  { "Ti", "Titanium", "47.867", "transition metal", "[Ar] 3d2 4s2", "2, 8, 10, 2", "solid",
    "hcp", 3, "Used in aircraft and medical implants",
    "Titanium is used in aircraft and in medical implants.",
    axes = { 1, 1, 1.588, 90, 90, 120 } },
  { "V", "Vanadium", "50.942", "transition metal", "[Ar] 3d3 4s2", "2, 8, 11, 2", "solid",
    "bcc", 1, "Added to steel to make tools stronger",
    "Vanadium is added to steel to make hard tools." },
  { "Cr", "Chromium", "51.996", "transition metal", "[Ar] 3d5 4s1", "2, 8, 13, 1", "solid",
    "bcc", 1, "Makes stainless steel resist rust",
    "Chromium makes stainless steel resist rust." },
  { "Mn", "Manganese", "54.938", "transition metal", "[Ar] 3d5 4s2", "2, 8, 13, 2", "solid",
    "bcc", 23, "Used in steel and in alkaline batteries",
    "Manganese is used in steel, and its oxide in alkaline batteries.",
    note = "One whole cell, with all 58 of its atoms. They sit in four different kinds of place." },
  { "Fe", "Iron", "55.845", "transition metal", "[Ar] 3d6 4s2", "2, 8, 14, 2", "solid",
    "bcc", 1, "Found in blood and the Earth's core",
    "Iron is part of the hemoglobin in blood and makes up much of the Earth's core." },
  { "Co", "Cobalt", "58.933", "transition metal", "[Ar] 3d7 4s2", "2, 8, 15, 2", "solid",
    "hcp", 3, "Gives glass and paint a deep blue",
    "Cobalt compounds give glass and paint a deep blue color." },
  { "Ni", "Nickel", "58.693", "transition metal", "[Ar] 3d8 4s2", "2, 8, 16, 2", "solid",
    "fcc", 2, "Used in stainless steel and coins",
    "Nickel is used in stainless steel and in coins." },
  { "Cu", "Copper", "63.546", "transition metal", "[Ar] 3d10 4s1", "2, 8, 18, 1", "solid",
    "fcc", 2, "Carries electricity in most wires",
    "Copper is the metal in most electrical wiring." },
  { "Zn", "Zinc", "65.38", "transition metal", "[Ar] 3d10 4s2", "2, 8, 18, 2", "solid",
    "hcp", 3, "Coats steel to stop it from rusting",
    "Zinc is used to coat steel and stop it from rusting.",
    axes = { 1, 1, 1.856, 90, 90, 120 },
    note = "Stretched upward, so the six neighbors in the same layer are nearer than the six above and below." },
  { "Ga", "Gallium", "69.723", "post-transition metal", "[Ar] 3d10 4s2 4p1", "2, 8, 18, 3", "solid",
    "orthorhombic", 16, "Melts in the hand; used in LEDs",
    "Gallium is a metal that melts in the hand." },
  { "Ge", "Germanium", "72.630", "metalloid", "[Ar] 3d10 4s2 4p2", "2, 8, 18, 4", "solid",
    "diamond", 5, "Used in fiber optics and infrared lenses",
    "Germanium is used in fiber optics and infrared lenses." },
  { "As", "Arsenic", "74.922", "metalloid", "[Ar] 3d10 4s2 4p3", "2, 8, 18, 5", "solid",
    "rhombohedral", 7, "Poisonous; used in some semiconductors",
    "Arsenic is poisonous, but it is also used in some semiconductors." },
  { "Se", "Selenium", "78.971", "reactive nonmetal", "[Ar] 3d10 4s2 4p4", "2, 8, 18, 6", "solid",
    "hexagonal", 11, "Needed in small amounts; found in Brazil nuts",
    "Brazil nuts are the richest food source of selenium.",
    note = "This is gray selenium, the most stable form." },
  { "Br", "Bromine", "79.904", "halogen", "[Ar] 3d10 4s2 4p5", "2, 8, 18, 7", "liquid",
    "orthorhombic", 9, "A red-brown liquid at room temperature",
    "Bromine is a red-brown liquid at room temperature.",
    axes = { 1, 0.6906, 1.2937, 90, 90, 90 },
    note = "Bromine is a liquid here. This is how its Br₂ molecules sit once frozen, below -7 °C." },
  { "Kr", "Krypton", "83.798", "noble gas", "[Ar] 3d10 4s2 4p6", "2, 8, 18, 8", "gas",
    "fcc", 2, "A noble gas used in photo flash lamps",
    "Krypton is used in some flash lamps for high-speed photography.",
    note = "Krypton is a gas here. This is how its atoms sit once frozen, below -157 °C." },
  { "Rb", "Rubidium", "85.468", "alkali metal", "[Kr] 5s1", "2, 8, 18, 8, 1", "solid",
    "bcc", 1, "Used in atomic clocks",
    "Rubidium is used in atomic clocks." },
  { "Sr", "Strontium", "87.62", "alkaline earth metal", "[Kr] 5s2", "2, 8, 18, 8, 2", "solid",
    "fcc", 2, "Gives fireworks their red color",
    "Strontium compounds give fireworks a deep red color." },
  { "Y", "Yttrium", "88.906", "transition metal", "[Kr] 4d1 5s2", "2, 8, 18, 9, 2", "solid",
    "hcp", 3, "Used in white LEDs and lasers",
    "Yttrium compounds are used in white LEDs and in lasers.",
    axes = { 1, 1, 1.571, 90, 90, 120 } },
  { "Zr", "Zirconium", "91.222", "transition metal", "[Kr] 4d2 5s2", "2, 8, 18, 10, 2", "solid",
    "hcp", 3, "Used to make cubic zirconia gems",
    "Cubic zirconia, a gem that looks like diamond, is zirconium oxide.",
    axes = { 1, 1, 1.593, 90, 90, 120 } },
  { "Nb", "Niobium", "92.906", "transition metal", "[Kr] 4d4 5s1", "2, 8, 18, 12, 1", "solid",
    "bcc", 1, "Used in the magnets of MRI scanners",
    "Niobium alloys are used in the superconducting magnets of MRI scanners." },
  { "Mo", "Molybdenum", "95.95", "transition metal", "[Kr] 4d5 5s1", "2, 8, 18, 13, 1", "solid",
    "bcc", 1, "Added to steel to make it hard and strong",
    "Molybdenum is added to steel to make it stronger." },
  { "Tc", "Technetium", "[97]", "transition metal", "[Kr] 4d5 5s2", "2, 8, 18, 13, 2", "solid",
    "hcp", 3, "Radioactive; used in medical imaging",
    "Technetium is radioactive and is used in medical imaging.",
    axes = { 1, 1, 1.604, 90, 90, 120 } },
  { "Ru", "Ruthenium", "101.07", "transition metal", "[Kr] 4d7 5s1", "2, 8, 18, 15, 1", "solid",
    "hcp", 3, "A rare metal used in hard drives",
    "Hard disks have used a layer of ruthenium only three atoms thick.",
    axes = { 1, 1, 1.582, 90, 90, 120 } },
  { "Rh", "Rhodium", "102.91", "transition metal", "[Kr] 4d8 5s1", "2, 8, 18, 16, 1", "solid",
    "fcc", 2, "Used in car catalytic converters",
    "Rhodium is used in the catalytic converters of cars." },
  { "Pd", "Palladium", "106.42", "transition metal", "[Kr] 4d10", "2, 8, 18, 18", "solid",
    "fcc", 2, "Used in catalytic converters and dentistry",
    "Palladium is used in catalytic converters and in dentistry." },
  { "Ag", "Silver", "107.87", "transition metal", "[Kr] 4d10 5s1", "2, 8, 18, 18, 1", "solid",
    "fcc", 2, "Conducts electricity better than any other metal",
    "Silver conducts electricity better than any other metal." },
  { "Cd", "Cadmium", "112.41", "transition metal", "[Kr] 4d10 5s2", "2, 8, 18, 18, 2", "solid",
    "hcp", 3, "Used in nickel-cadmium batteries",
    "Cadmium is used in rechargeable nickel-cadmium batteries.",
    axes = { 1, 1, 1.886, 90, 90, 120 },
    note = "Stretched upward, so the six neighbors in the same layer are nearer than the six above and below." },
  { "In", "Indium", "114.82", "post-transition metal", "[Kr] 4d10 5s2 5p1", "2, 8, 18, 18, 3", "solid",
    "tetragonal", 8, "Used in touch screens as indium tin oxide",
    "Touch screens use indium tin oxide, which is clear and conducts electricity." },
  { "Sn", "Tin", "118.71", "post-transition metal", "[Kr] 4d10 5s2 5p2", "2, 8, 18, 18, 4", "solid",
    "tetragonal", 15, "Coats steel food cans; used in solder",
    "Steel food cans are coated with tin to protect them.",
    note = "This is white tin. Below 13 °C it can slowly turn into gray tin, which is built like diamond." },
  { "Sb", "Antimony", "121.76", "metalloid", "[Kr] 4d10 5s2 5p3", "2, 8, 18, 18, 5", "solid",
    "rhombohedral", 7, "Used in flame retardants and lead batteries",
    "Antimony is used in flame retardants and in lead-acid batteries.",
    axes = { 1, 1, 1, 57.11, 57.11, 57.11 } },
  { "Te", "Tellurium", "127.60", "metalloid", "[Kr] 4d10 5s2 5p4", "2, 8, 18, 18, 6", "solid",
    "hexagonal", 11, "Used in some solar panels",
    "Tellurium is used in cadmium telluride solar panels.",
    axes = { 1, 1, 1.3303, 90, 90, 120 } },
  { "I", "Iodine", "126.90", "halogen", "[Kr] 4d10 5s2 5p5", "2, 8, 18, 18, 7", "solid",
    "orthorhombic", 9, "Added to table salt for a healthy thyroid",
    "The thyroid gland needs iodine, so iodine is added to some table salt.",
    note = "The pairs are I₂ molecules." },
  { "Xe", "Xenon", "131.29", "noble gas", "[Kr] 4d10 5s2 5p6", "2, 8, 18, 18, 8", "gas",
    "fcc", 2, "A noble gas used in bright car headlights",
    "Xenon is used in some bright car headlights.",
    note = "Xenon is a gas here. This is how its atoms sit once frozen, below -112 °C." },
  { "Cs", "Cesium", "132.91", "alkali metal", "[Xe] 6s1", "2, 8, 18, 18, 8, 1", "solid",
    "bcc", 1, "Atomic clocks use it to define the second",
    "The second, the unit of time, is defined by cesium atoms." },
  { "Ba", "Barium", "137.33", "alkaline earth metal", "[Xe] 6s2", "2, 8, 18, 18, 8, 2", "solid",
    "bcc", 1, "Gives fireworks a green color",
    "Barium compounds give fireworks a green color." },
  { "La", "Lanthanum", "138.91", "lanthanide", "[Xe] 5d1 6s2", "2, 8, 18, 18, 9, 2", "solid",
    "dhcp", 4, "Used in camera lenses and hybrid car batteries",
    "Lanthanum is used in camera lenses and in some hybrid car batteries." },
  { "Ce", "Cerium", "140.12", "lanthanide", "[Xe] 4f1 5d1 6s2", "2, 8, 18, 19, 9, 2", "solid",
    "fcc", 2, "Used in lighter flints and to polish glass",
    "Cerium is used in lighter flints, and its oxide polishes glass.",
    note = "Near room temperature a second form, with hexagonal layers, can be mixed in." },
  { "Pr", "Praseodymium", "140.91", "lanthanide", "[Xe] 4f3 6s2", "2, 8, 18, 21, 8, 2", "solid",
    "dhcp", 4, "Gives some ceramics a yellow color",
    "Praseodymium gives some ceramics a yellow color." },
  { "Nd", "Neodymium", "144.24", "lanthanide", "[Xe] 4f4 6s2", "2, 8, 18, 22, 8, 2", "solid",
    "dhcp", 4, "Makes the strongest permanent magnets",
    "Neodymium is used in the strongest permanent magnets you can buy." },
  { "Pm", "Promethium", "[145]", "lanthanide", "[Xe] 4f5 6s2", "2, 8, 18, 23, 8, 2", "solid",
    "dhcp", 4, "Radioactive; once used in luminous paint",
    "Promethium is radioactive and has been used in luminous paint." },
  { "Sm", "Samarium", "150.36", "lanthanide", "[Xe] 4f6 6s2", "2, 8, 18, 24, 8, 2", "solid",
    "rhombohedral", 21, "Used in strong samarium-cobalt magnets",
    "Samarium-cobalt magnets keep working at high temperatures.",
    note = "The pattern of layers repeats only after nine." },
  { "Eu", "Europium", "151.96", "lanthanide", "[Xe] 4f7 6s2", "2, 8, 18, 25, 8, 2", "solid",
    "bcc", 1, "Gives the red glow in old TV screens",
    "Europium gave color television screens their red light." },
  { "Gd", "Gadolinium", "157.25", "lanthanide", "[Xe] 4f7 5d1 6s2", "2, 8, 18, 25, 9, 2", "solid",
    "hcp", 3, "Used in contrast agents for MRI scans",
    "Gadolinium is used in contrast agents for MRI scans.",
    axes = { 1, 1, 1.59, 90, 90, 120 } },
  { "Tb", "Terbium", "158.93", "lanthanide", "[Xe] 4f9 6s2", "2, 8, 18, 27, 8, 2", "solid",
    "hcp", 3, "Gives green light in screens and lamps",
    "Terbium is used in phosphors that glow green.",
    axes = { 1, 1, 1.581, 90, 90, 120 } },
  { "Dy", "Dysprosium", "162.50", "lanthanide", "[Xe] 4f10 6s2", "2, 8, 18, 28, 8, 2", "solid",
    "hcp", 3, "Helps magnets in electric car motors",
    "Dysprosium is used in the magnets of electric car motors.",
    axes = { 1, 1, 1.574, 90, 90, 120 } },
  { "Ho", "Holmium", "164.93", "lanthanide", "[Xe] 4f11 6s2", "2, 8, 18, 29, 8, 2", "solid",
    "hcp", 3, "Used in lasers for kidney stone surgery",
    "Holmium lasers are used to treat kidney stones.",
    axes = { 1, 1, 1.57, 90, 90, 120 } },
  { "Er", "Erbium", "167.26", "lanthanide", "[Xe] 4f12 6s2", "2, 8, 18, 30, 8, 2", "solid",
    "hcp", 3, "Amplifies light signals in fiber optic cables",
    "Erbium amplifies light signals in fiber optic cables.",
    axes = { 1, 1, 1.57, 90, 90, 120 } },
  { "Tm", "Thulium", "168.93", "lanthanide", "[Xe] 4f13 6s2", "2, 8, 18, 31, 8, 2", "solid",
    "hcp", 3, "A rare earth metal used in some lasers",
    "Thulium is a rare earth metal used in some lasers.",
    axes = { 1, 1, 1.57, 90, 90, 120 } },
  { "Yb", "Ytterbium", "173.05", "lanthanide", "[Xe] 4f14 6s2", "2, 8, 18, 32, 8, 2", "solid",
    "fcc", 2, "Used in some of the most precise clocks",
    "Ytterbium is used in some of the most precise atomic clocks." },
  { "Lu", "Lutetium", "174.97", "lanthanide", "[Xe] 4f14 5d1 6s2", "2, 8, 18, 32, 9, 2", "solid",
    "hcp", 3, "Used in the detectors of PET scanners",
    "Lutetium compounds are used in the detectors of PET scanners.",
    axes = { 1, 1, 1.585, 90, 90, 120 } },
  { "Hf", "Hafnium", "178.49", "transition metal", "[Xe] 4f14 5d2 6s2", "2, 8, 18, 32, 10, 2", "solid",
    "hcp", 3, "Used in nuclear reactor control rods",
    "Hafnium absorbs neutrons and is used in nuclear reactor control rods.",
    axes = { 1, 1, 1.58, 90, 90, 120 } },
  { "Ta", "Tantalum", "180.95", "transition metal", "[Xe] 4f14 5d3 6s2", "2, 8, 18, 32, 11, 2", "solid",
    "bcc", 1, "Used in capacitors in phones and laptops",
    "Tantalum is used in the capacitors of phones and computers." },
  { "W", "Tungsten", "183.84", "transition metal", "[Xe] 4f14 5d4 6s2", "2, 8, 18, 32, 12, 2", "solid",
    "bcc", 1, "Has the highest melting point of all metals",
    "Tungsten has the highest melting point of all metals." },
  { "Re", "Rhenium", "186.21", "transition metal", "[Xe] 4f14 5d5 6s2", "2, 8, 18, 32, 13, 2", "solid",
    "hcp", 3, "Used in jet engine turbine blades",
    "Rhenium is used in the turbine blades of jet engines." },
  { "Os", "Osmium", "190.23", "transition metal", "[Xe] 4f14 5d6 6s2", "2, 8, 18, 32, 14, 2", "solid",
    "hcp", 3, "The densest element found in nature",
    "Osmium is the densest element found in nature, just ahead of iridium.",
    axes = { 1, 1, 1.579, 90, 90, 120 } },
  { "Ir", "Iridium", "192.22", "transition metal", "[Xe] 4f14 5d7 6s2", "2, 8, 18, 32, 15, 2", "solid",
    "fcc", 2, "Used in long-life spark plugs",
    "Iridium is used in high-performance spark plugs." },
  { "Pt", "Platinum", "195.08", "transition metal", "[Xe] 4f14 5d9 6s1", "2, 8, 18, 32, 17, 1", "solid",
    "fcc", 2, "Used in jewelry and catalytic converters",
    "Platinum is used in jewelry and in catalytic converters." },
  { "Au", "Gold", "196.97", "transition metal", "[Xe] 4f14 5d10 6s1", "2, 8, 18, 32, 18, 1", "solid",
    "fcc", 2, "Does not tarnish; used in jewelry and electronics",
    "Gold resists corrosion, so it is used on electrical connectors." },
  { "Hg", "Mercury", "200.59", "transition metal", "[Xe] 4f14 5d10 6s2", "2, 8, 18, 32, 18, 2", "liquid",
    "rhombohedral", 14, "The only metal liquid at room temperature",
    "Mercury is the only metal known to be liquid at ordinary room temperature.",
    note = "Mercury is a liquid here. This is how its atoms sit once frozen, below -39 °C." },
  { "Tl", "Thallium", "204.38", "post-transition metal", "[Xe] 4f14 5d10 6s2 6p1", "2, 8, 18, 32, 18, 3", "solid",
    "hcp", 3, "Highly toxic; once used in rat poison",
    "Thallium is highly toxic and was once used in rat poison.",
    axes = { 1, 1, 1.598, 90, 90, 120 } },
  { "Pb", "Lead", "207.2", "post-transition metal", "[Xe] 4f14 5d10 6s2 6p2", "2, 8, 18, 32, 18, 4", "solid",
    "fcc", 2, "Dense and soft; used in car batteries",
    "Lead is a dense, soft metal used in car batteries." },
  { "Bi", "Bismuth", "208.98", "post-transition metal", "[Xe] 4f14 5d10 6s2 6p3", "2, 8, 18, 32, 18, 5", "solid",
    "rhombohedral", 7, "Used in some stomach remedies",
    "A bismuth compound is used in some stomach medicines.",
    axes = { 1, 1, 1, 57.24, 57.24, 57.24 } },
  { "Po", "Polonium", "[209]", "metalloid", "[Xe] 4f14 5d10 6s2 6p4", "2, 8, 18, 32, 18, 6", "solid",
    "simple cubic", 6, "Discovered by Marie and Pierre Curie",
    "Polonium was discovered by Marie and Pierre Curie in 1898.",
    note = "The only element that is simple cubic at normal pressure." },
  { "At", "Astatine", "[210]", "halogen", "[Xe] 4f14 5d10 6s2 6p5", "2, 8, 18, 32, 18, 7", "unknown",
    "fcc", 0, "The rarest natural element in the Earth's crust",
    "Astatine is the rarest naturally occurring element in the Earth's crust.",
    guess = "s",
    note = "Too little has ever been made to see its structure. There are only predictions, so no lattice is drawn." },
  { "Rn", "Radon", "[222]", "noble gas", "[Xe] 4f14 5d10 6s2 6p6", "2, 8, 18, 32, 18, 8", "gas",
    "fcc", 13, "A radioactive gas that seeps from the ground",
    "Radon is a radioactive gas that seeps out of the ground.",
    axes = { 220 },
    guess = "s",
    note = "Radon is a gas here. The structure of solid radon is only predicted." },
  { "Fr", "Francium", "[223]", "alkali metal", "[Rn] 7s1", "2, 8, 18, 32, 18, 8, 1", "unknown",
    "bcc", 0, "Radioactive and extremely rare in nature",
    "Francium is the second-rarest natural element, after astatine.",
    guess = "s",
    note = "Too little has ever been made to see its structure. There are only predictions, so no lattice is drawn." },
  { "Ra", "Radium", "[226]", "alkaline earth metal", "[Rn] 7s2", "2, 8, 18, 32, 18, 8, 2", "solid",
    "bcc", 1, "Once used in glowing watch dials",
    "Radium was once used in the glowing paint of watch dials." },
  { "Ac", "Actinium", "[227]", "actinide", "[Rn] 6d1 7s2", "2, 8, 18, 32, 18, 9, 2", "solid",
    "fcc", 2, "Radioactive; studied for cancer treatment",
    "Actinium is radioactive and is being studied for cancer treatment." },
  { "Th", "Thorium", "232.04", "actinide", "[Rn] 6d2 7s2", "2, 8, 18, 32, 18, 10, 2", "solid",
    "fcc", 2, "Radioactive; once used in gas lamp mantles",
    "Thorium was used in gas lamp mantles to make a bright white light." },
  { "Pa", "Protactinium", "231.04", "actinide", "[Rn] 5f2 6d1 7s2", "2, 8, 18, 32, 20, 9, 2", "solid",
    "tetragonal", 8, "A rare, radioactive solid metal",
    "Protactinium is one of the rarest natural elements and has no everyday use.",
    axes = { 1, 1, 0.825, 90, 90, 90 } },
  { "U", "Uranium", "238.03", "actinide", "[Rn] 5f3 6d1 7s2", "2, 8, 18, 32, 21, 9, 2", "solid",
    "orthorhombic", 17, "Fuel for nuclear power plants",
    "Uranium is the fuel of nuclear power plants." },
  { "Np", "Neptunium", "[237]", "actinide", "[Rn] 5f4 6d1 7s2", "2, 8, 18, 32, 22, 9, 2", "solid",
    "orthorhombic", 20, "The first element found beyond uranium",
    "Neptunium was the first element discovered beyond uranium." },
  { "Pu", "Plutonium", "[244]", "actinide", "[Rn] 5f6 7s2", "2, 8, 18, 32, 24, 8, 2", "solid",
    "monoclinic", 10, "Powers space probes such as Voyager",
    "The Voyager space probes are powered by the heat of plutonium.",
    note = "16 atoms in each cell, in eight different kinds of place." },
  { "Am", "Americium", "[243]", "actinide", "[Rn] 5f7 7s2", "2, 8, 18, 32, 25, 8, 2", "solid",
    "dhcp", 4, "Used in household smoke detectors",
    "Americium is used in many household smoke detectors." },
  { "Cm", "Curium", "[247]", "actinide", "[Rn] 5f7 6d1 7s2", "2, 8, 18, 32, 25, 9, 2", "solid",
    "dhcp", 4, "Named after Marie and Pierre Curie",
    "Curium is named after Marie and Pierre Curie." },
  { "Bk", "Berkelium", "[247]", "actinide", "[Rn] 5f9 7s2", "2, 8, 18, 32, 27, 8, 2", "solid",
    "dhcp", 4, "Named after Berkeley, California",
    "Berkelium is named after Berkeley, California, where it was discovered." },
  { "Cf", "Californium", "[251]", "actinide", "[Rn] 5f10 7s2", "2, 8, 18, 32, 28, 8, 2", "solid",
    "dhcp", 4, "Used to start up nuclear reactors",
    "Californium is used as a neutron source to start up nuclear reactors.",
    axes = { 1, 1, 3.262, 90, 90, 120 } },
  { "Es", "Einsteinium", "[252]", "actinide", "[Rn] 5f11 7s2", "2, 8, 18, 32, 29, 8, 2", "solid",
    "fcc", 2, "Named after Albert Einstein",
    "Einsteinium is named after Albert Einstein.",
    note = "Measured only on tiny samples, because einsteinium is so radioactive." },
  { "Fm", "Fermium", "[257]", "actinide", "[Rn] 5f12 7s2", "2, 8, 18, 32, 30, 8, 2", "unknown",
    "fcc", 0, "Named after physicist Enrico Fermi",
    "Fermium was discovered in the debris of the first hydrogen bomb test.",
    guess = "cs",
    note = "Too little has ever been made to see its structure. There are only predictions, so no lattice is drawn." },
  { "Md", "Mendelevium", "[258]", "actinide", "[Rn] 5f13 7s2", "2, 8, 18, 32, 31, 8, 2", "unknown",
    "fcc", 0, "Named after Dmitri Mendeleev",
    "Mendelevium is named after Dmitri Mendeleev, who developed the periodic table.",
    guess = "cs",
    note = "Too little has ever been made to see its structure. There are only predictions, so no lattice is drawn." },
  { "No", "Nobelium", "[259]", "actinide", "[Rn] 5f14 7s2", "2, 8, 18, 32, 32, 8, 2", "unknown",
    "fcc", 0, "Named after Alfred Nobel",
    "Nobelium is named after Alfred Nobel, the inventor of dynamite.",
    guess = "s",
    note = "Too little has ever been made to see its structure. There are only predictions, so no lattice is drawn." },
  { "Lr", "Lawrencium", "[266]", "actinide", "[Rn] 5f14 7s2 7p1", "2, 8, 18, 32, 32, 8, 3", "unknown",
    "hcp", 0, "Named after Ernest Lawrence",
    "Lawrencium is named after Ernest Lawrence, who invented the cyclotron.",
    guess = "cs",
    note = "Too little has ever been made to see its structure. There are only predictions, so no lattice is drawn." },
  { "Rf", "Rutherfordium", "[267]", "transition metal", "[Rn] 5f14 6d2 7s2", "2, 8, 18, 32, 32, 10, 2", "unknown",
    "hcp", 0, "Named after Ernest Rutherford",
    "Rutherfordium is named after the physicist Ernest Rutherford.",
    guess = "cs",
    note = "Too little has ever been made to see its structure. There are only predictions, so no lattice is drawn." },
  { "Db", "Dubnium", "[268]", "transition metal", "[Rn] 5f14 6d3 7s2", "2, 8, 18, 32, 32, 11, 2", "unknown",
    "bcc", 0, "Named after Dubna, a Russian research town",
    "Dubnium is named after Dubna, a Russian research town.",
    guess = "cs",
    note = "Too little has ever been made to see its structure. There are only predictions, so no lattice is drawn." },
  { "Sg", "Seaborgium", "[269]", "transition metal", "[Rn] 5f14 6d4 7s2", "2, 8, 18, 32, 32, 12, 2", "unknown",
    "bcc", 0, "Named after chemist Glenn Seaborg",
    "Seaborgium is named after the chemist Glenn Seaborg.",
    guess = "cs",
    note = "Too little has ever been made to see its structure. There are only predictions, so no lattice is drawn." },
  { "Bh", "Bohrium", "[270]", "transition metal", "[Rn] 5f14 6d5 7s2", "2, 8, 18, 32, 32, 13, 2", "unknown",
    "hcp", 0, "Named after physicist Niels Bohr",
    "Bohrium is named after the physicist Niels Bohr.",
    guess = "cs",
    note = "Too little has ever been made to see its structure. There are only predictions, so no lattice is drawn." },
  { "Hs", "Hassium", "[271]", "transition metal", "[Rn] 5f14 6d6 7s2", "2, 8, 18, 32, 32, 14, 2", "unknown",
    "hcp", 0, "Named after the German state of Hesse",
    "Hassium is named after the German state of Hesse.",
    guess = "cs",
    note = "Too little has ever been made to see its structure. There are only predictions, so no lattice is drawn." },
  { "Mt", "Meitnerium", "[278]", "unknown", "[Rn] 5f14 6d7 7s2", "2, 8, 18, 32, 32, 15, 2", "unknown",
    "fcc", 0, "Named after physicist Lise Meitner",
    "Meitnerium is named after the physicist Lise Meitner.",
    guess = "cs",
    note = "Too little has ever been made to see its structure. There are only predictions, so no lattice is drawn." },
  { "Ds", "Darmstadtium", "[281]", "unknown", "[Rn] 5f14 6d8 7s2", "2, 8, 18, 32, 32, 16, 2", "unknown",
    "bcc", 0, "Named after Darmstadt in Germany",
    "Darmstadtium is named after Darmstadt, Germany, home of the lab that first made it.",
    guess = "cs",
    note = "Too little has ever been made to see its structure. There are only predictions, so no lattice is drawn." },
  { "Rg", "Roentgenium", "[282]", "unknown", "[Rn] 5f14 6d9 7s2", "2, 8, 18, 32, 32, 17, 2", "unknown",
    "bcc", 0, "Named after X-ray pioneer Wilhelm Röntgen",
    "Roentgenium is named after Wilhelm Röntgen, who discovered X-rays.",
    guess = "cs",
    note = "Too little has ever been made to see its structure. There are only predictions, so no lattice is drawn." },
  { "Cn", "Copernicium", "[285]", "transition metal", "[Rn] 5f14 6d10 7s2", "2, 8, 18, 32, 32, 18, 2", "unknown",
    "hcp", 0, "Named after astronomer Copernicus",
    "Copernicium is named after the astronomer Nicolaus Copernicus.",
    guess = "cs",
    note = "Too little has ever been made to see its structure. There are only predictions, so no lattice is drawn." },
  { "Nh", "Nihonium", "[286]", "unknown", "[Rn] 5f14 6d10 7s2 7p1", "2, 8, 18, 32, 32, 18, 3", "unknown",
    "hcp", 0, "The first element found in Japan",
    "Nihonium is named after Nihon, a Japanese name for Japan.",
    guess = "cs",
    note = "Too little has ever been made to see its structure. There are only predictions, so no lattice is drawn." },
  { "Fl", "Flerovium", "[289]", "unknown", "[Rn] 5f14 6d10 7s2 7p2", "2, 8, 18, 32, 32, 18, 4", "unknown",
    "unknown", 0, "Named after a Russian nuclear research lab",
    "Flerovium is named after the Flerov Laboratory in Dubna, Russia.",
    guess = "c",
    note = "Too little has ever been made to see its structure, so no lattice is drawn." },
  { "Mc", "Moscovium", "[290]", "unknown", "[Rn] 5f14 6d10 7s2 7p3", "2, 8, 18, 32, 32, 18, 5", "unknown",
    "unknown", 0, "Named after the Moscow region",
    "Moscovium is named after the Moscow region of Russia.",
    guess = "c",
    note = "Too little has ever been made to see its structure, so no lattice is drawn." },
  { "Lv", "Livermorium", "[293]", "unknown", "[Rn] 5f14 6d10 7s2 7p4", "2, 8, 18, 32, 32, 18, 6", "unknown",
    "unknown", 0, "Named after Livermore lab in California",
    "Livermorium is named after the Lawrence Livermore National Laboratory in California.",
    guess = "c",
    note = "Too little has ever been made to see its structure, so no lattice is drawn." },
  { "Ts", "Tennessine", "[294]", "unknown", "[Rn] 5f14 6d10 7s2 7p5", "2, 8, 18, 32, 32, 18, 7", "unknown",
    "unknown", 0, "Named after the US state of Tennessee",
    "Tennessine is named after the US state of Tennessee.",
    guess = "c",
    note = "Too little has ever been made to see its structure, so no lattice is drawn." },
  { "Og", "Oganesson", "[294]", "unknown", "[Rn] 5f14 6d10 7s2 7p6", "2, 8, 18, 32, 32, 18, 8", "unknown",
    "fcc", 0, "The heaviest element known",
    "Oganesson has the highest atomic number of all known elements.",
    guess = "cs",
    note = "Too little has ever been made to see its structure. There are only predictions, so no lattice is drawn." },
}
-- to here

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

-- The color of each category: its angle in the color wheel for the picture, and the theme's color that
-- is close to it for the words. A noble gas's words have the text's own color, as no color of the theme is violet.
local COLORS = {
  ["alkali metal"] = { 35, "bad" },
  ["alkaline earth metal"] = { 50, "warn" },
  ["transition metal"] = { 75, "warn" },
  ["post-transition metal"] = { 110, "warn" },
  ["metalloid"] = { 180, "info" },
  ["reactive nonmetal"] = { 215, "info" },
  ["halogen"] = { 250, "info" },
  ["noble gas"] = { 305, "text" },
  ["lanthanide"] = { 10, "bad" },
  ["actinide"] = { 345, "bad" },
  ["unknown"] = { 75, "muted" },
}

local STRUCTURES = {
  bcc = "Body-centered cubic", fcc = "Face-centered cubic", hcp = "Hexagonal close-packed",
  dhcp = "Double hexagonal close-packed", unknown = "Not known",
}

local function capital(s) return (s:gsub("^%l", string.upper)) end

-- The element with this atomic number, with its facts in words.
local function element(z)
  local e = ELEMENTS[z]
  local x = {
    z = z, symbol = e[1], name = e[2], mass = e[3], category = capital(e[4]), shells = e[6],
    structure = STRUCTURES[e[8]] or capital(e[8]), number = e[9], short = e[10], fact = e[11],
    hue = COLORS[e[4]][1], vivid = e[4] == "unknown" and 0 or 1, role = COLORS[e[4]][2],
    axes = e.axes or {}, state = e[7] == "unknown" and "Not known" or capital(e[7]),
  }
  if e[4] == "unknown" then x.category = "Not known" end
  -- 3d6 is written with a small raised 6.
  local raised = { [0] = "⁰", "¹", "²", "³", "⁴", "⁵", "⁶", "⁷", "⁸", "⁹" }
  x.config = e[5]:gsub("([spdf])(%d+)", function(letter, n)
    return letter .. n:gsub("%d", function(d) return raised[tonumber(d)] end)
  end)
  local guess = e.guess or ""
  if guess:find("c") then x.config, x.shells = x.config .. " (predicted)", x.shells .. " (predicted)" end
  if (e[7] == "gas" or e[7] == "liquid") and e[8] ~= "unknown" then x.structure = x.structure .. ", when solid" end
  if guess:find("s") then x.structure = x.structure .. " (predicted)" end
  local period, group, series = place(z)
  x.place = "Period " .. period .. ", " .. (group and "group " .. group or series:lower() .. " series")
  local notes = {}
  if e.note then notes[1] = e.note end
  if x.mass:find("[", 1, true) then notes[#notes + 1] = "A mass in brackets is that of the longest-lived isotope known." end
  x.notes = #notes > 0 and table.concat(notes, "\n") or nil
  return x
end

-- What the picture shows, in a few words: the last line on the wallpaper.
local function shows(x, view)
  if view == "shells" then return "Shells " .. x.shells end
  if x.number == 12 then return "Gas of two-atom molecules" end
  if x.number == 13 then return "Gas of single atoms" end
  if x.number == 24 then return "One ring of eight atoms" end
  if x.number == 25 then return "One cluster of twelve atoms" end
  if x.number == 0 then return "Structure not known" end
  return x.structure
end

-- The picture of an element, as a shader card and shader.picture both take it.
local function scene(x, view)
  local p = {
    shader = view, params = { hue = x.hue, vivid = x.vivid },
    value = fmt.bold(fmt.mono(fmt.color(x.role, x.symbol))), label = x.name,
    caption = "Number " .. x.z .. ", mass " .. x.mass,
  }
  if view == "shells" then
    local electrons = {}
    for n in x.shells:gmatch("%d+") do electrons[#electrons + 1] = tonumber(n) end
    p.data = { electrons = electrons }
  else
    p.params.structure = x.number
    p.data = { axes = x.axes }
  end
  return p
end

-- Whether this phone can draw the pictures. Before Android 13 shader.picture gives nil. On a newer
-- phone, asking for a shader that isn't there is an error, and nothing is drawn.
local function draws()
  local ok, picture = pcall(shader.picture, { shader = "none" })
  return not ok or picture ~= nil
end

-- Sets the picture as the wallpaper: with the words and the small periodic table on the lock screen, and the same
-- scene without them on the home screen. False where the phone can't draw it. When its switch is off, wallpaper.set
-- ends the run with Kolahal's own words, which say what to do.
local function setWallpaper(x, view)
  -- With no structure to show, the shells.
  if x.number == 0 then view = "shells" end
  local p = scene(x, view)
  p.params.wall = 1 -- smaller than on the page, with room for the clock and the words
  local home = shader.picture{ shader = p.shader, params = p.params, data = p.data }
  if not home then
    log("The wallpaper needs Android 13")
    return false
  end
  p.params.table = x.z
  -- The table is beside the lines: "(predicted)" and "when solid" go on a line of their own.
  local last, more = shows(x, view), nil
  if last:find(" (predicted)", 1, true) then last, more = last:gsub(" %(predicted%)", ""), "Predicted" end
  if last:find(", when solid", 1, true) then last, more = last:gsub(", when solid", ""), "When solid" end
  p.lines = { x.category == "Not known" and "Category not known" or x.category, last, more }
  local lock = shader.picture(p)
  if not lock then return false end
  wallpaper.set(lock.file, { home = home.file })
  return true
end

-- Plans the next daily change, just after midnight. At least 20 minutes from now, for a run that is
-- late: a plugin can change the wallpaper by itself once in 15 minutes.
local midnight = os.time({ year = now.year, month = now.month, day = now.day + 1, hour = 0 })
local function plan()
  schedule.at(math.max(midnight + 5, os.time() + 1200), { id = "daily" })
end

local today = element(number)
local view = store.get("view") == "lattice" and "lattice" or "shells"
local daily = store.get("daily") ~= nil and allowed("schedule")

-- Its widget: the symbol large, the name and the fact as its label, and the atomic number beside.
-- A tap opens its page. The content is old at midnight, so the widgets page runs it again for the
-- new day as soon as it is seen.
if widget then
  widget.show{
    title = "Element of the day", icon = "science",
    color = "warn",
    value = today.symbol,
    label = today.name .. " · " .. today.short,
    more = { { value = tostring(number), label = "Number" } },
    tap = { args = "", page = "plugin", label = "Show the element" },
    staleAfter = math.max(60, midnight - os.time()),
  }
end

-- The daily change. The next one is planned first, so a day that fails doesn't end it.
if started == "schedule" then
  if daily then
    plan()
    setWallpaper(today, view)
  end
  return
end
-- A restored backup, or this plugin switched off and on, has the choice but no planned run. The timer is there for that.
if daily and #schedule.list() == 0 then plan() end
if started == "widget" or started == "refresh" or started == "every" then return end

-- The words it was started with: wallpaper or daily first, a view last, and the element between.
local words = {}
for w in table.concat(args or {}, " "):lower():gmatch("%S+") do words[#words + 1] = w end
local act = (words[1] == "wallpaper" or words[1] == "daily") and table.remove(words, 1) or nil
local switch = act == "daily" and table.remove(words, 1) or nil
if act == "daily" and switch ~= "on" and switch ~= "off" then
  return log(fmt.color("muted", "Usage: elements daily on|off"), "The daily wallpaper is " .. (daily and "on" or "off"))
end
local last = words[#words]
-- The periodic table, which is only on the page. It isn't a view to remember.
local whole = last == "table"
if whole then table.remove(words) end
local chosen = last == "shells" or last == "lattice"
if chosen then
  view = table.remove(words)
  store.set("view", view)
end

-- How many letters to change, add or leave out to make b of a.
local function distance(a, b)
  local row = {}
  for j = 0, #b do row[j] = j end
  for i = 1, #a do
    local before = row[0]
    row[0] = i
    for j = 1, #b do
      local cost = before + (a:byte(i) == b:byte(j) and 0 or 1)
      before = row[j]
      row[j] = math.min(cost, row[j] + 1, row[j - 1] + 1)
    end
  end
  return row[#b]
end

-- The atomic number of the element that a word names, or nil and the nearest name, if one is near.
local function find(word)
  local n = tonumber(word)
  n = n and math.tointeger(n)
  if n and ELEMENTS[n] then return n end
  local near, least = nil, #word > 3 and 3 or 2
  for z, e in ipairs(ELEMENTS) do
    local name = e[2]:lower()
    if word == name or word == e[1]:lower() then return z end
    local d = distance(word, name)
    if d < least then near, least = e[2], d end
  end
  return nil, near
end

local x = today
if #words > 0 then
  local word = table.concat(words, " ")
  local z, near = find(word)
  if not z and word:match("^%d+$") then return log("There is no element " .. word .. ". They go from 1 to " .. #ELEMENTS) end
  if not z then
    return log("No element is called " .. word .. (near and ". The nearest is " .. near or ""))
  end
  x = element(z)
end

-- An element whose structure nobody has seen opens on its shells. Its lattice shows when asked for.
if x.number == 0 and not chosen then view = "shells" end

if act == "wallpaper" then
  if setWallpaper(x, view) then log(x.name .. " is the wallpaper now") end
  return
end

if switch == "off" then
  schedule.cancel("daily")
  store.set("daily", nil)
  daily = false
elseif switch == "on" then
  -- Asks for schedule in the same run as wallpaper, so both can be allowed at once.
  schedule.cancel("daily")
  if not setWallpaper(today, view) then return end
  plan()
  store.set("daily", "on")
  daily = true
end

-- The periodic table, as a card that web/table.html draws: each element's symbol, name and category.
local function periodicTable()
  local elements, hues = {}, {}
  for z, e in ipairs(ELEMENTS) do elements[z] = { e[1], e[2], e[4] } end
  for category, c in pairs(COLORS) do hues[category] = c[1] end
  return {
    kind = "web", file = "table.html", data = { elements = elements, hues = hues, number = x.z },
    alt = "The periodic table needs Android 11. Type gui elements and a name, a symbol or a number to go to an element",
  }
end

local facts = {
  { "Category", fmt.color(x.role, x.category) },
  { "Position", x.place },
  { "Electrons per shell", x.shells },
  { "Configuration", x.config },
  { "Structure", x.structure },
  { "At room temperature", x.state },
}
local can = draws()
-- The view goes along only if it was asked for, so that opening on the shells doesn't change the one remembered.
local here = x.z .. (chosen and " " .. view or "")

-- What the picture shows, for a screen reader.
local alt = x.name .. " as an atom, with its electrons on their shells: " .. x.shells
if view == "lattice" then alt = "The atoms of " .. x.name:lower() .. ": " .. shows(x, view):lower() end

local picture = scene(x, view)
picture.kind, picture.size, picture.alt = "shader", "4x4", alt
local cards = {
  picture,
  { kind = "table", rows = facts, strong = 2 },
  { kind = "text", text = x.fact },
}
if x.notes then cards[#cards + 1] = { kind = "text", text = x.notes } end
if can then
  cards[#cards + 1] = { kind = "toggles", items = {
    { label = "Change wallpaper daily", icon = "wallpaper", on = daily,
      tap = { args = "daily " .. (daily and "off " or "on ") .. here } },
  } }
  -- The daily wallpaper is today's element, also when it is turned on from another one's page.
  if x.z ~= today.z and switch == "on" then
    cards[#cards + 1] = { kind = "text", text = "The wallpaper is now today's element, " .. today.name .. "." }
  elseif x.z ~= today.z and not daily then
    cards[#cards + 1] = { kind = "text", text = "The daily wallpaper starts with today's element, " .. today.name .. "." }
  end
end

-- Today's page is old at midnight. Another element's stays right, so it says no age for a week.
local function turn(z) return ELEMENTS[z] and { label = ELEMENTS[z][2], args = tostring(z) } or nil end
local views = can and {
  { label = "Shells", args = x.z .. " shells", on = not whole and view == "shells" },
  { label = "Lattice", args = x.z .. " lattice", on = not whole and view == "lattice" },
} or { { label = "Facts", args = tostring(x.z), on = not whole } }
views[#views + 1] = { label = "Table", args = x.z .. " table", on = whole }
if whole then
  local open = page.show{
    title = "Elements", subtitle = #ELEMENTS .. " elements",
    cards = { periodicTable() }, views = views, staleAfter = 604800,
  }
  if not open then log("The periodic table is on the page", "gui elements table opens it") end
  return
end
local shown = page.show{
  title = "Elements",
  subtitle = x.name .. ", " .. x.z .. " of " .. #ELEMENTS,
  cards = cards,
  views = views,
  buttons = can and { { label = "Set as wallpaper", icon = "wallpaper", args = "wallpaper " .. here } } or nil,
  previous = turn(x.z - 1),
  next = turn(x.z + 1),
  staleAfter = #words == 0 and math.max(60, midnight - os.time()) or 604800,
}
if shown then return end

-- Typed, or a tap with its page switched off: in the log.
if switch == "on" then return log("The wallpaper changes each day now", "Today: " .. x.name) end
if switch == "off" then return log("The wallpaper no longer changes each day") end
log(x.name .. " (" .. x.symbol .. "), element " .. x.z, x.fact .. "\n" .. fmt.table(facts) .. (x.notes and "\n" .. x.notes or ""),
  can and { actions = { { label = "Set as wallpaper", args = "wallpaper " .. here } } } or nil)
