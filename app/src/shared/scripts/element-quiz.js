// element-quiz.js: questions about the 118 chemical elements, the ones you get wrong asked more often. No network, no permissions.
// @command
// @desc A quiz of the 118 chemical elements: symbols, names, numbers and groups, a few new ones at a time, and those you get wrong more often. A page and a widget
// @usage
// @title Element quiz
// @icon quiz
// @author Kolahal
// @version 1.0
// @widget deck 2x2
// @page
// @web quiz.html
// @tags element, chemistry, science, learning, periodic table, quiz, symbols
// @requires 1.16.0
//
// Usage:
//   element-quiz          one question in the log, with three answers to tap
//   gui element-quiz      the quiz on its page
//
// The page asks for an element's name by its symbol, its symbol by its name, its atomic number, and which of four is a
// noble gas, an alkali metal, a gas at room temperature and so on. After each answer it says a fact about it.
//
// It starts with the first 20 elements and the best known ones after them. An element counts as known once you had it
// right three times in a row. At most eight that you don't know yet are asked at a time; as you learn one, the next
// joins. One that you got wrong comes more often, one you know now and then. Start over is in the menu of the figures:
// long-press them. The page needs Android 11.
//
// The widget has a card for each of eight elements, those you are learning first: the symbol, and after a tap the name
// and the number. Nothing runs for that.
//
// The facts are those of the plugin Elements. A plugin can't read another one's files, so the few that the quiz needs
// are here again. What is only predicted, or not known, is never asked.

// By atomic number: symbol, name, category, state at room temperature, and a fact.
const ELEMENTS = [
  ["H", "Hydrogen", "reactive nonmetal", "gas", "The most common element in the universe"],
  ["He", "Helium", "noble gas", "gas", "Lighter than air; fills party balloons"],
  ["Li", "Lithium", "alkali metal", "solid", "Used in rechargeable phone batteries"],
  ["Be", "Beryllium", "alkaline earth metal", "solid", "Used in the mirrors of space telescopes"],
  ["B", "Boron", "metalloid", "solid", "Used in heat-resistant borosilicate glass"],
  ["C", "Carbon", "reactive nonmetal", "solid", "Diamond and graphite are both pure carbon"],
  ["N", "Nitrogen", "reactive nonmetal", "gas", "Makes up about 78% of the air"],
  ["O", "Oxygen", "reactive nonmetal", "gas", "About 21% of the air; needed for breathing"],
  ["F", "Fluorine", "halogen", "gas", "Added to toothpaste as fluoride"],
  ["Ne", "Neon", "noble gas", "gas", "Glows red-orange in neon signs"],
  ["Na", "Sodium", "alkali metal", "solid", "Part of table salt, sodium chloride"],
  ["Mg", "Magnesium", "alkaline earth metal", "solid", "Burns with a bright white light"],
  ["Al", "Aluminum", "post-transition metal", "solid", "The most common metal in the Earth's crust"],
  ["Si", "Silicon", "metalloid", "solid", "Found in sand; computer chips are made of it"],
  ["P", "Phosphorus", "reactive nonmetal", "solid", "Used in fertilizers and on matchboxes"],
  ["S", "Sulfur", "reactive nonmetal", "solid", "A yellow solid found near volcanoes"],
  ["Cl", "Chlorine", "halogen", "gas", "Used to disinfect drinking and pool water"],
  ["Ar", "Argon", "noble gas", "gas", "Almost 1% of the air; fills light bulbs"],
  ["K", "Potassium", "alkali metal", "solid", "Plants need it, so it is added to fertilizers"],
  ["Ca", "Calcium", "alkaline earth metal", "solid", "Builds bones and teeth"],
  ["Sc", "Scandium", "transition metal", "solid", "Added to aluminum for light sports gear"],
  ["Ti", "Titanium", "transition metal", "solid", "Used in aircraft and medical implants"],
  ["V", "Vanadium", "transition metal", "solid", "Added to steel to make tools stronger"],
  ["Cr", "Chromium", "transition metal", "solid", "Makes stainless steel resist rust"],
  ["Mn", "Manganese", "transition metal", "solid", "Used in steel and in alkaline batteries"],
  ["Fe", "Iron", "transition metal", "solid", "Found in blood and the Earth's core"],
  ["Co", "Cobalt", "transition metal", "solid", "Gives glass and paint a deep blue"],
  ["Ni", "Nickel", "transition metal", "solid", "Used in stainless steel and coins"],
  ["Cu", "Copper", "transition metal", "solid", "Carries electricity in most wires"],
  ["Zn", "Zinc", "transition metal", "solid", "Coats steel to stop it from rusting"],
  ["Ga", "Gallium", "post-transition metal", "solid", "Melts in the hand; used in LEDs"],
  ["Ge", "Germanium", "metalloid", "solid", "Used in fiber optics and infrared lenses"],
  ["As", "Arsenic", "metalloid", "solid", "Poisonous; used in some semiconductors"],
  ["Se", "Selenium", "reactive nonmetal", "solid", "Needed in small amounts; found in Brazil nuts"],
  ["Br", "Bromine", "halogen", "liquid", "A red-brown liquid at room temperature"],
  ["Kr", "Krypton", "noble gas", "gas", "A noble gas used in photo flash lamps"],
  ["Rb", "Rubidium", "alkali metal", "solid", "Used in atomic clocks"],
  ["Sr", "Strontium", "alkaline earth metal", "solid", "Gives fireworks their red color"],
  ["Y", "Yttrium", "transition metal", "solid", "Used in white LEDs and lasers"],
  ["Zr", "Zirconium", "transition metal", "solid", "Used to make cubic zirconia gems"],
  ["Nb", "Niobium", "transition metal", "solid", "Used in the magnets of MRI scanners"],
  ["Mo", "Molybdenum", "transition metal", "solid", "Added to steel to make it hard and strong"],
  ["Tc", "Technetium", "transition metal", "solid", "Radioactive; used in medical imaging"],
  ["Ru", "Ruthenium", "transition metal", "solid", "A rare metal used in hard drives"],
  ["Rh", "Rhodium", "transition metal", "solid", "Used in car catalytic converters"],
  ["Pd", "Palladium", "transition metal", "solid", "Used in catalytic converters and dentistry"],
  ["Ag", "Silver", "transition metal", "solid", "Conducts electricity better than any other metal"],
  ["Cd", "Cadmium", "transition metal", "solid", "Used in nickel-cadmium batteries"],
  ["In", "Indium", "post-transition metal", "solid", "Used in touch screens as indium tin oxide"],
  ["Sn", "Tin", "post-transition metal", "solid", "Coats steel food cans; used in solder"],
  ["Sb", "Antimony", "metalloid", "solid", "Used in flame retardants and lead batteries"],
  ["Te", "Tellurium", "metalloid", "solid", "Used in some solar panels"],
  ["I", "Iodine", "halogen", "solid", "Added to table salt for a healthy thyroid"],
  ["Xe", "Xenon", "noble gas", "gas", "A noble gas used in bright car headlights"],
  ["Cs", "Cesium", "alkali metal", "solid", "Atomic clocks use it to define the second"],
  ["Ba", "Barium", "alkaline earth metal", "solid", "Gives fireworks a green color"],
  ["La", "Lanthanum", "lanthanide", "solid", "Used in camera lenses and hybrid car batteries"],
  ["Ce", "Cerium", "lanthanide", "solid", "Used in lighter flints and to polish glass"],
  ["Pr", "Praseodymium", "lanthanide", "solid", "Gives some ceramics a yellow color"],
  ["Nd", "Neodymium", "lanthanide", "solid", "Makes the strongest permanent magnets"],
  ["Pm", "Promethium", "lanthanide", "solid", "Radioactive; once used in luminous paint"],
  ["Sm", "Samarium", "lanthanide", "solid", "Used in strong samarium-cobalt magnets"],
  ["Eu", "Europium", "lanthanide", "solid", "Gives the red glow in old TV screens"],
  ["Gd", "Gadolinium", "lanthanide", "solid", "Used in contrast agents for MRI scans"],
  ["Tb", "Terbium", "lanthanide", "solid", "Gives green light in screens and lamps"],
  ["Dy", "Dysprosium", "lanthanide", "solid", "Helps magnets in electric car motors"],
  ["Ho", "Holmium", "lanthanide", "solid", "Used in lasers for kidney stone surgery"],
  ["Er", "Erbium", "lanthanide", "solid", "Amplifies light signals in fiber optic cables"],
  ["Tm", "Thulium", "lanthanide", "solid", "A rare earth metal used in some lasers"],
  ["Yb", "Ytterbium", "lanthanide", "solid", "Used in some of the most precise clocks"],
  ["Lu", "Lutetium", "lanthanide", "solid", "Used in the detectors of PET scanners"],
  ["Hf", "Hafnium", "transition metal", "solid", "Used in nuclear reactor control rods"],
  ["Ta", "Tantalum", "transition metal", "solid", "Used in capacitors in phones and laptops"],
  ["W", "Tungsten", "transition metal", "solid", "Has the highest melting point of all metals"],
  ["Re", "Rhenium", "transition metal", "solid", "Used in jet engine turbine blades"],
  ["Os", "Osmium", "transition metal", "solid", "The densest element found in nature"],
  ["Ir", "Iridium", "transition metal", "solid", "Used in long-life spark plugs"],
  ["Pt", "Platinum", "transition metal", "solid", "Used in jewelry and catalytic converters"],
  ["Au", "Gold", "transition metal", "solid", "Does not tarnish; used in jewelry and electronics"],
  ["Hg", "Mercury", "transition metal", "liquid", "The only metal liquid at room temperature"],
  ["Tl", "Thallium", "post-transition metal", "solid", "Highly toxic; once used in rat poison"],
  ["Pb", "Lead", "post-transition metal", "solid", "Dense and soft; used in car batteries"],
  ["Bi", "Bismuth", "post-transition metal", "solid", "Used in some stomach remedies"],
  ["Po", "Polonium", "metalloid", "solid", "Discovered by Marie and Pierre Curie"],
  ["At", "Astatine", "halogen", "unknown", "The rarest natural element in the Earth's crust"],
  ["Rn", "Radon", "noble gas", "gas", "A radioactive gas that seeps from the ground"],
  ["Fr", "Francium", "alkali metal", "unknown", "Radioactive and extremely rare in nature"],
  ["Ra", "Radium", "alkaline earth metal", "solid", "Once used in glowing watch dials"],
  ["Ac", "Actinium", "actinide", "solid", "Radioactive; studied for cancer treatment"],
  ["Th", "Thorium", "actinide", "solid", "Radioactive; once used in gas lamp mantles"],
  ["Pa", "Protactinium", "actinide", "solid", "A rare, radioactive solid metal"],
  ["U", "Uranium", "actinide", "solid", "Fuel for nuclear power plants"],
  ["Np", "Neptunium", "actinide", "solid", "The first element found beyond uranium"],
  ["Pu", "Plutonium", "actinide", "solid", "Powers space probes such as Voyager"],
  ["Am", "Americium", "actinide", "solid", "Used in household smoke detectors"],
  ["Cm", "Curium", "actinide", "solid", "Named after Marie and Pierre Curie"],
  ["Bk", "Berkelium", "actinide", "solid", "Named after Berkeley, California"],
  ["Cf", "Californium", "actinide", "solid", "Used to start up nuclear reactors"],
  ["Es", "Einsteinium", "actinide", "solid", "Named after Albert Einstein"],
  ["Fm", "Fermium", "actinide", "unknown", "Named after physicist Enrico Fermi"],
  ["Md", "Mendelevium", "actinide", "unknown", "Named after Dmitri Mendeleev"],
  ["No", "Nobelium", "actinide", "unknown", "Named after Alfred Nobel"],
  ["Lr", "Lawrencium", "actinide", "unknown", "Named after Ernest Lawrence"],
  ["Rf", "Rutherfordium", "transition metal", "unknown", "Named after Ernest Rutherford"],
  ["Db", "Dubnium", "transition metal", "unknown", "Named after Dubna, a Russian research town"],
  ["Sg", "Seaborgium", "transition metal", "unknown", "Named after chemist Glenn Seaborg"],
  ["Bh", "Bohrium", "transition metal", "unknown", "Named after physicist Niels Bohr"],
  ["Hs", "Hassium", "transition metal", "unknown", "Named after the German state of Hesse"],
  ["Mt", "Meitnerium", "unknown", "unknown", "Named after physicist Lise Meitner"],
  ["Ds", "Darmstadtium", "unknown", "unknown", "Named after Darmstadt in Germany"],
  ["Rg", "Roentgenium", "unknown", "unknown", "Named after X-ray pioneer Wilhelm Röntgen"],
  ["Cn", "Copernicium", "transition metal", "unknown", "Named after astronomer Copernicus"],
  ["Nh", "Nihonium", "unknown", "unknown", "The first element found in Japan"],
  ["Fl", "Flerovium", "unknown", "unknown", "Named after a Russian nuclear research lab"],
  ["Mc", "Moscovium", "unknown", "unknown", "Named after the Moscow region"],
  ["Lv", "Livermorium", "unknown", "unknown", "Named after Livermore lab in California"],
  ["Ts", "Tennessine", "unknown", "unknown", "Named after the US state of Tennessee"],
  ["Og", "Oganesson", "unknown", "unknown", "The heaviest element known"],
];

// The order they join in: the first 20, the best known others, then the rest by number.
const FIRST = ("H He Li Be B C N O F Ne Na Mg Al Si P S Cl Ar K Ca " +
  "Fe Cu Zn Ag Au Hg Pb Sn I Ni Cr Mn Co Ti Br Pt W U As Kr Ba Sr Xe Rn Ra Pu Cd Ga Ge Se").split(" ");
const numberOf = (symbol) => ELEMENTS.findIndex((e) => e[0] === symbol) + 1;
const ORDER = [...FIRST, ...ELEMENTS.map((e) => e[0]).filter((s) => !FIRST.includes(s))];
const ROW = 3; // right in a row, for an element to count as known
const LEARNING = 8; // how many that aren't known are asked at a time

const started = event ? event.name : null;
const count = (n, one, many = one + "s") => `${n} ${n === 1 ? one : many}`;

// For each symbol: right, wrong, and right in a row. visit is the page's answers that were taken last.
let saved = {};
try { saved = JSON.parse(store.get("answers") || "{}"); } catch (e) { /* starts anew */ }
let marks = saved.marks || {};
const of = (s) => marks[s] || [0, 0, 0];
const isKnown = (s) => of(s)[2] >= ROW;
const save = () => { saved.marks = marks; store.set("answers", JSON.stringify(saved)); };
function mark(s, right) {
  const [r, w, row] = of(s);
  marks[s] = right ? [r + 1, w, row + 1] : [r, w + 1, 0];
}
// Those asked now: everything known, and the next ones to learn.
function learning() {
  return ORDER.filter((s) => !isKnown(s)).slice(0, LEARNING);
}

// The page's answers: "got <visit> <first number> Fe+ Cu- …". The page sends again those it hasn't seen taken, so each has a
// number, and one that was taken already is left out.
function takeAnswers([, visit, first, ...words]) {
  words.forEach((w, i) => {
    const n = Number(first) + i, m = /^([A-Z][a-z]?)([+-])$/.exec(w);
    if (!(n > 0) || !m || !numberOf(m[1]) || (saved.visit && saved.visit.id === visit && n <= saved.visit.n)) return;
    mark(m[1], m[2] === "+");
    saved.visit = { id: visit, n };
  });
  save();
}

// ---- the page and the widget -------------------------------------------------------------------------------

function thePage() {
  const all = Object.values(marks), known = ORDER.filter(isKnown).length;
  const weak = ORDER.filter((s) => of(s)[1] > 0 && !isKnown(s)).sort((a, b) => of(b)[1] - of(a)[1]).slice(0, 20);
  const cards = [{
    kind: "web", file: "quiz.html",
    data: { elements: ELEMENTS, order: ORDER, marks, row: ROW, learning: LEARNING, visit: saved.visit || null },
    alt: "Questions about the elements, each with four answers. It needs Android 11: type element-quiz for one in the log",
  }];
  if (all.length) {
    cards.push({
      kind: "stat", size: "4x1", icon: "science", value: `${known} of 118`, label: "Known",
      more: [
        { value: String(all.reduce((n, m) => n + m[0], 0)), label: "right" },
        { value: String(all.reduce((n, m) => n + m[1], 0)), label: "wrong" },
      ],
      menu: [{ label: "Start over", args: "reset", danger: true, form: { title: "Forget what you know?", button: "Start over" } }],
    });
  }
  if (weak.length) {
    cards.push({
      kind: "list", title: "Asked more often", badge: String(weak.length),
      items: weak.map((s) => ({ title: ELEMENTS[numberOf(s) - 1][1], detail: `${s}, number ${numberOf(s)}`, trailing: `${of(s)[0]} of ${of(s)[0] + of(s)[1]} right` })),
    });
  }
  const p = { title: "Element quiz", cards, staleAfter: 604800 };
  if (started === "page" && store.get("before")) p.buttons = [{ label: "Undo", icon: "undo", args: "undo" }];
  return p;
}

function fillWidget() {
  const d = new Date(), day = Math.round(Date.UTC(d.getFullYear(), d.getMonth(), d.getDate()) / 86400000);
  // Six to learn, those with mistakes first, and two known ones, others each day.
  const learn = learning().sort((a, b) => of(b)[1] - of(a)[1]);
  const known = ORDER.filter(isKnown);
  const room = Math.min(known.length, Math.max(2, 8 - learn.length));
  const old = Array.from({ length: room }, (_, i) => known[(day * room + i) % known.length]);
  const list = [...learn.slice(0, 8 - old.length), ...old];
  const quiz = { args: "quiz", page: "plugin", label: "Quiz" };
  widget.show({
    kind: "deck", title: "Element quiz", icon: "science",
    items: list.map((s) => ({ title: s, text: "Which element?", back: `${ELEMENTS[numberOf(s) - 1][1]}, number ${numberOf(s)}` })),
    menu: [quiz], staleAfter: Math.max(60, Math.ceil((new Date(d.getFullYear(), d.getMonth(), d.getDate() + 1) - d) / 1000)),
  });
}

// ---- the log -----------------------------------------------------------------------------------------------

const random = (list) => list[Math.floor(Math.random() * list.length)];
const factOf = (s) => `${s} is ${ELEMENTS[numberOf(s) - 1][1].toLowerCase()}, number ${numberOf(s)}\n${ELEMENTS[numberOf(s) - 1][4]}`;

// One question as a line with three buttons. [before] is what became of the last one, about [not].
function ask(before, not) {
  const known = ORDER.filter(isKnown);
  const pool = (known.length && Math.random() < 0.2 ? known : learning()).filter((s) => s !== not);
  const s = random(pool.length ? pool : ORDER);
  const answers = [s];
  while (answers.length < 3) {
    const other = random(ORDER.slice(0, 50));
    if (!answers.includes(other)) answers.push(other);
  }
  answers.sort(() => Math.random() - 0.5);
  store.set("asked", s);
  log(`Which element is ${s}?`, before, { actions: answers.map((a) => ({ label: ELEMENTS[numberOf(a) - 1][1], args: `say ${s} ${a}` })) });
}

const word = String(args[0] ?? "");
if (started === "widget") {
  // only its card, below
} else if (word === "say" && numberOf(args[1])) {
  const right = args[1] === args[2];
  // A second tap on a question, or one on an older line, isn't another answer.
  if (store.get("asked") === args[1]) {
    mark(args[1], right);
    save();
  }
  ask(`${right ? fmt.color("good", "Right.") : fmt.color("bad", "No.")} ${factOf(args[1])}`, args[1]);
} else {
  if (word === "got") takeAnswers(args);
  if (word === "undo" && store.get("before")) {
    saved = { ...JSON.parse(store.get("before")), visit: null };
    marks = saved.marks || {};
    save();
  }
  store.set("before", null);
  if (word === "reset" && started === "page") {
    store.set("before", JSON.stringify(saved));
    saved = {};
    marks = {};
    save();
  }
  if (!page.show(thePage())) ask(`${count(ORDER.filter(isKnown).length, "element")} of 118 known`);
}

fillWidget();
