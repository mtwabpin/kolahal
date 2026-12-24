// sizes.js — size tables to look up: shoes, clothes, rings, paper and screws, with your own size marked. No network.
// @command
// @desc Size tables: shoes, clothes and rings between countries, paper sizes and metric screws, with your own size marked. sizes [<table> [<column> <size>]]
// @usage [shoes|kids|women|men|shirts|rings|paper|screws]
// @title Sizes
// @icon straighten
// @author Kolahal
// @version 1.0
// @widget table 4x2
// @page list
// @option table shoes|kids|women|men|shirts|rings|paper|screws The table the widget shows
// @tags size, shoes, clothes, ring, paper, screw, conversion
// @requires 1.16.0
//
// Usage:
//   sizes                    the tables, in the log
//   sizes shoes              one table: shoes, kids, women, men, shirts, rings, paper (a, b, c or us) or screws
//   sizes shoes uk 8         one size in every country
//   gui sizes                a page of the tables; a tap on one opens it
//
// Its widget, once you placed it on the widgets page, shows the table its option names. A tap opens the
// table's page. My size, at the bottom of a page to wear and in the card's menu (a long-press), keeps
// the size you wear: its row is marked, on the card too, and the list of tables says it. Remove, in the
// menu of the Your size card, takes it away. Each further card can show another table.
//
// The tables are in this file and it needs no access. Your sizes stay in its store on this phone.
//
// Where the figures are from (read in December 2026):
// - Shoes: worked out from the length of the foot, by the formulas on
//   en.wikipedia.org/wiki/Shoe_size, which agree with its table of ISO/TS 19407.
//   Children's US sizes: one more than the UK's, as on zappos.com/c/kids-shoe-size-chart.
// - Clothes: en.wikipedia.org/wiki/Clothing_sizes, the comparison tables for women and men.
// - Rings: en.wikipedia.org/wiki/Ring_size, the equivalency table.
// - Paper: en.wikipedia.org/wiki/Paper_size (ISO 216, ISO 269, JIS B and the North American sizes).
// - Screws: pitches and wrenches from en.wikipedia.org/wiki/ISO_metric_screw_thread (ISO 262, ISO 4014,
//   DIN 934), hex keys from fasten.it/norms/norm/din_en_iso_4762. A drill for a thread is its size less
//   its pitch, to the nearest usual drill.

const INCH = 25.4;
const half = (x) => Math.round(x * 2) / 2;
const steps = (from, to, by) => Array.from({ length: Math.round((to - from) / by) + 1 }, (_, i) => from + i * by);

// A grown-up's shoe: the foot is (UK + 23) / 3 inches long, and the EU size is 1.5 times its
// centimeters, and 2 for the room in the shoe. The US size is 1 more than the UK's for men, 2 for women.
const shoe = (uk) => {
  const cm = ((uk + 23) / 3) * INCH / 10;
  return [half(cm * 1.5 + 2), uk, uk + 1, uk + 2, cm.toFixed(1)];
};
// A child's: the foot is (UK + 10) / 3 inches long. After 13.5 the sizes start again at 1.
const again = (size) => (size > 13.5 ? size - 13 : size);
const childShoe = (uk) => {
  const cm = ((uk + 10) / 3) * INCH / 10;
  return [half(cm * 1.5 + 2), again(uk), again(uk + 1), cm.toFixed(1)];
};

// A ring by its US size, with the UK's, Japan's and India's; "" where a country has no size that near.
// The EU size is the length round the inside, in millimeters.
const ring = ([us, uk, japan, india]) => {
  const mm = (0.458 + 0.032 * us) * INCH;
  return [us, uk, (mm * Math.PI).toFixed(1), japan, india, mm.toFixed(1)];
};

const sheet = ([name, w, h]) => [name, `${w} × ${h}`, `${(w / INCH).toFixed(1)} × ${(h / INCH).toFixed(1)}`];
const usSheet = ([name, w, h]) => [name, `${Math.round(w * INCH)} × ${Math.round(h * INCH)}`, `${w} × ${h}`];
const PAPER_HEADER = ["Size", "mm", "Inches"];

// The tables. `mine`: the columns My size takes, for things to wear. `from`: the row
// the card starts at while no size is marked, as few wear the smallest. `views`: the pages beside it.
const PAPER = [["a", "A"], ["b", "B"], ["c", "C"], ["us", "US"]];
const TABLES = {
  shoes: {
    from: 6, title: "Shoes", about: "EU, UK, US and cm", icon: "steps",
    header: ["EU", "UK", "US men", "US women", "Foot cm"], mine: 5,
    rows: steps(2.5, 14, 0.5).map(shoe), note: "Brands differ by up to a size",
  },
  kids: {
    from: 12, title: "Children's shoes", about: "EU, UK, US and cm", icon: "child_care",
    header: ["EU", "UK", "US", "Foot cm"], mine: 4,
    rows: steps(2, 15.5, 0.5).map(childShoe),
    note: "Some brands' US sizes are half a size smaller",
  },
  women: {
    from: 2, title: "Women's clothes", about: "US, UK, Germany, France, Italy", icon: "apparel",
    header: ["US", "UK", "DE", "FR", "IT", "Size"], mine: 6,
    rows: ["XXS", "XS", "XS", "S", "S", "M", "M", "L", "L", "XL", "XL", "XXL", "XXL"]
      .map((letter, i) => [2 * i, 2 * i + 4, 2 * i + 30, 2 * i + 32, 2 * i + 36, letter]),
    note: "Dresses and suits. Brands differ",
  },
  men: {
    from: 4, title: "Men's suits", about: "EU, UK, US and chest", icon: "apparel",
    header: ["EU", "UK, US", "Chest cm", "Size"], mine: 4,
    rows: ["XXS", "XS", "S", "S", "M", "M", "L", "L", "XL", "XXL", "XXXL"]
      .map((letter, i) => [2 * i + 40, 2 * i + 30, 4 * i + 80, letter]),
    note: "Suits, jackets and coats. Brands differ",
  },
  shirts: {
    from: 1, title: "Men's shirts", about: "Collar in cm and inches", icon: "apparel",
    header: ["Collar cm", "Collar inch", "Size"], mine: 3,
    rows: [
      [36, 14, "XS"], [37, 14.5, "S"], [38, 15, "S"], [39, 15.5, "M"], [40, 15.75, "M"], [41, 16.25, "L"],
      [42, 16.5, "L"], [43, 17, "XL"], [44, 17.5, "XL"], [45, 18, "XXL"], [46, 18.5, "XXL"],
    ],
    note: "By the length round the neck",
  },
  rings: {
    from: 6, title: "Rings", about: "US, UK, EU, Japan and India", icon: "diamond",
    header: ["US", "UK", "EU", "Japan", "India", "Inside mm"], mine: 6,
    rows: [
      [3, "F", 4, ""], [3.5, "G", "", ""], [4, "H", 7, ""], [4.5, "I", 8, 8], [5, "J½", 9, ""], [5.5, "K½", 10, ""],
      [6, "L½", 11, 12], [6.5, "M½", 13, 13], [7, "N½", 14, 14], [7.5, "O½", 15, ""], [8, "P½", 16, 17],
      [8.5, "Q¼", 17, 18], [9, "R½", 18, ""], [9.5, "S½", 19, 21], [10, "T½", 20, 22], [10.5, "U½", 22, ""],
      [11, "V½", 23, 25], [11.5, "W½", 24, 26], [12, "X½", 25, 27], [12.5, "Y½", 26, ""], [13, "Z½", 27, 30],
    ].map(ring),
    note: "EU: the length round the inside, in mm",
  },
  a: {
    title: "Paper", about: "A, B, C and US sheets", icon: "description", header: PAPER_HEADER, views: PAPER,
    subtitle: "A series, as in A4",
    rows: [
      ["A0", 841, 1189], ["A1", 594, 841], ["A2", 420, 594], ["A3", 297, 420], ["A4", 210, 297], ["A5", 148, 210],
      ["A6", 105, 148], ["A7", 74, 105], ["A8", 52, 74], ["A9", 37, 52], ["A10", 26, 37],
    ].map(sheet), mark: "A4", note: "Each is half of the one before",
  },
  b: {
    title: "Paper", header: PAPER_HEADER, views: PAPER, subtitle: "B series, and Japan's own B4 and B5",
    rows: [
      ["B0", 1000, 1414], ["B1", 707, 1000], ["B2", 500, 707], ["B3", 353, 500], ["B4", 250, 353], ["B5", 176, 250],
      ["B6", 125, 176], ["B7", 88, 125], ["B8", 62, 88], ["B9", 44, 62], ["B10", 31, 44],
      ["Japan B4", 257, 364], ["Japan B5", 182, 257],
    ].map(sheet), note: "Between two A sizes",
  },
  c: {
    title: "Paper", header: PAPER_HEADER, views: PAPER, subtitle: "C series, for envelopes",
    rows: [
      ["C0", 917, 1297], ["C1", 648, 917], ["C2", 458, 648], ["C3", 324, 458], ["C4", 229, 324], ["C5", 162, 229],
      ["C6", 114, 162], ["C7", 81, 114], ["C8", 57, 81], ["C9", 40, 57], ["C10", 28, 40],
    ].map(sheet), note: "A C4 envelope takes an A4 sheet",
  },
  us: {
    title: "Paper", header: PAPER_HEADER, views: PAPER, subtitle: "US and Canada",
    rows: [
      ["Letter", 8.5, 11], ["Legal", 8.5, 14], ["Tabloid", 11, 17], ["Executive", 7.25, 10.5],
      ["Half Letter", 5.5, 8.5], ["Junior Legal", 5, 8],
    ].map(usSheet),
  },
  screws: {
    from: 2, title: "Screws", about: "M2 to M30: pitch, drill, keys", icon: "build",
    header: ["Thread", "Pitch", "Drill", "Wrench", "Hex key", "Fine pitch"], subtitle: "Metric, in millimeters",
    rows: [
      ["M2", "0.4", "1.6", "4", "1.5", "0.25"], ["M2.5", "0.45", "2.05", "5", "2", "0.35"],
      ["M3", "0.5", "2.5", "5.5", "2.5", "0.35"], ["M4", "0.7", "3.3", "7", "3", "0.5"],
      ["M5", "0.8", "4.2", "8", "4", "0.5"], ["M6", "1", "5", "10", "5", "0.75"],
      ["M8", "1.25", "6.8", "13", "6", "1, 0.75"], ["M10", "1.5", "8.5", "16, 17", "8", "1.25, 1"],
      ["M12", "1.75", "10.2", "18, 19", "10", "1.5, 1.25"], ["M14", "2", "12", "21, 22", "12", "1.5"],
      ["M16", "2", "14", "24", "14", "1.5"], ["M20", "2.5", "17.5", "30", "17", "2, 1.5"],
      ["M24", "3", "21", "36", "19", "2"], ["M30", "3.5", "26.5", "46", "22", "2"],
    ],
    note: "Two wrenches: the ISO size, then the older DIN",
  },
};
const LISTED = { wear: ["shoes", "kids", "women", "men", "shirts", "rings"], other: ["a", "screws"] };
const NAMES = "shoes, kids, women, men, shirts, rings, paper or screws";
const tableId = (word) => {
  const id = word === "paper" ? "a" : word;
  return Object.prototype.hasOwnProperty.call(TABLES, id) ? id : null;
};

const started = event && event.name;
const words = args.map((word) => word.toLowerCase());

// ---- sizes ------------------------------------------------------------------------------------------------

// A size as people type it: "42,5", "9 1/2", "8½", "n½", "xl".
const clean = (text) => String(text).trim().toUpperCase().replace(/\s*(½|1\/2)$/, ".5").replace(/\s*(¼|1\/4)$/, ".25")
  .replace(/\s*(¾|3\/4)$/, ".75").replace(/(\d),(\d)/, "$1.$2").replace(/\s+/g, "");
const isNumber = (text) => /^\d+(\.\d+)?$/.test(text);

// The row of [table] with the size [text] in the column [col], or -1. A number between two rows is the
// nearest one's; a number outside the table has none.
const rowOf = (table, col, text) => {
  const size = clean(text);
  const cells = table.rows.map((row) => clean(row[col]));
  const same = cells.indexOf(size);
  if (same >= 0 || !isNumber(size)) return size === "" ? -1 : same;
  // Children's sizes start again at 1, so only a size that is there will do in those columns.
  const all = cells.map((cell, i) => ({ i, n: Number(cell) })).filter(({ i }) => isNumber(cells[i]));
  if (all.length < 2 || all.some(({ n }, i) => i > 0 && n < all[i - 1].n)) return -1;
  const n = Number(size);
  if (n < all[0].n || n > all[all.length - 1].n) return -1;
  return all.reduce((best, one) => (Math.abs(one.n - n) < Math.abs(best.n - n) ? one : best)).i;
};

// The size you wear in a table: { col, size }, kept as you gave it, so that a changed table still finds it.
const mineOf = (id) => {
  const table = TABLES[id];
  if (!table.mine) return null;
  try {
    const { col, size } = JSON.parse(store.get(`mine-${id}`) || "null") || {};
    const at = Number.isInteger(col) && col >= 0 && col < table.mine ? rowOf(table, col, size) : -1;
    return at < 0 ? null : { at, col, label: `${table.header[col]} ${table.rows[at][col]}` };
  } catch (e) {
    return null;
  }
};

const mineAction = (id) => {
  const table = TABLES[id];
  const mine = mineOf(id);
  return { label: "My size", icon: "edit", args: `mine ${id}`, form: { title: `My size: ${table.title}`, button: "Save", fields: [
    { name: "col", kind: "choice", label: "Which size", value: String(mine ? mine.col : 0),
      choices: table.header.slice(0, table.mine).map((label, i) => ({ value: String(i), label })) },
    { name: "size", kind: "text", label: "Size", max: 8, value: mine ? String(table.rows[mine.at][mine.col]) : undefined },
  ] } };
};

// ---- the card and the pages -------------------------------------------------------------------------------

const sheetOf = (id) => {
  const table = TABLES[id];
  const mine = mineOf(id);
  const mark = mine ? mine.at : table.rows.findIndex((row) => row[0] === table.mark);
  return {
    kind: "table", header: true, rows: [table.header, ...table.rows], align: "l".repeat(table.header.length),
    strong: 1, mark: mark < 0 ? undefined : mark + 1, footer: table.note,
  };
};

const fillWidget = () => {
  const id = tableId(options.table) || "shoes";
  const table = TABLES[id];
  const { icon: _, ...mine } = table.mine ? mineAction(id) : {};
  const sheet = sheetOf(id);
  if (!sheet.mark) sheet.rows.splice(1, table.from || 0);
  widget.show({
    ...sheet, title: table.title, icon: table.icon, staleAfter: 604800,
    tap: { args: id, page: "plugin", label: "Open the table" },
    menu: [...(table.mine ? [mine] : []), { label: "All tables", args: "list", page: "plugin" }],
  });
};

const listPage = () => {
  const row = (id) => {
    const mine = mineOf(id);
    const { title, about, icon } = TABLES[id];
    return { title, detail: about, icon, trailing: mine ? mine.label : undefined, tap: { args: id, page: "plugin", label: "Open" } };
  };
  return { title: "Sizes", subtitle: "Shoes, clothes, rings, paper and screws", cards: [
    { kind: "list", title: "To wear", items: LISTED.wear.map(row) },
    { kind: "list", title: "Paper and screws", items: LISTED.other.map(row) },
  ] };
};

const tablePage = (id) => {
  const table = TABLES[id];
  const mine = mineOf(id);
  const cards = [sheetOf(id)];
  if (mine) {
    cards.unshift({
      kind: "tiles", title: "Your size", size: table.mine > 4 ? "4x2" : "4x1",
      items: table.header.map((label, i) => ({ label, value: String(table.rows[mine.at][i]) })).filter((item) => item.value !== ""),
      menu: [{ label: "Remove", args: `forget ${id}`, danger: true, form: { title: "Remove your size?", button: "Remove" } }],
    });
  }
  return {
    title: table.title, subtitle: table.subtitle || (mine ? `Your size: ${mine.label}` : table.about), cards,
    buttons: table.mine ? [mineAction(id)] : [],
    views: table.views ? table.views.map(([view, label]) => ({ label, args: view, on: view === id })) : undefined,
  };
};

const show = (p) => { if (!page.show(p)) page.log(p); };

// ---- the run ----------------------------------------------------------------------------------------------

const word = words[0] || "list";

if (word === "mine" || word === "forget") {
  const id = tableId(words[1]);
  if (!id || !TABLES[id].mine) return log(fmt.color("bad", "No such table"), `Your size is kept for shoes, kids, women, men, shirts and rings`);
  if (word === "forget") {
    store.set(`mine-${id}`, null);
  } else {
    if (!(event && event.values)) return log("Your size is set on the table's page", "gui sizes, then a table and My size");
    const col = Number(event.values.col);
    if (rowOf(TABLES[id], col, event.values.size) < 0) return form.error(`Not in the ${TABLES[id].header[col]} column`, "size");
    store.set(`mine-${id}`, JSON.stringify({ col, size: event.values.size }));
  }
  fillWidget();
  if (started === "page") show(tablePage(id));
  return;
}

fillWidget();
if (started === "widget") return;
if (word === "list") return show(listPage());

let id = tableId(word);
if (!id) return log(fmt.color("bad", `No table called ${args[0]}`), `There are ${NAMES}`);
if (words.length === 1) return show(tablePage(id));

// sizes shoes uk 8: the column by the start of its name, then the size. Without a column, the first that has it.
// A sheet of paper is looked for in all four of its tables.
if (word === "paper") id = PAPER.map(([view]) => view).find((view) => rowOf(TABLES[view], 0, words.slice(1).join(" ")) >= 0) || id;
const table = TABLES[id];
const cols = table.header.map((_, i) => i);
const rest = words.slice(1).join(" ");
const named = cols.filter((i) => rest.startsWith(`${table.header[i].toLowerCase()} `));
const near = cols.filter((i) => words.length > 2 && table.header[i].toLowerCase().split(/[, ]+/).some((part) => part.startsWith(words[1])));
const picked = named.length ? named : near;
const size = named.length ? rest.slice(table.header[named[0]].length + 1) : near.length ? words.slice(2).join(" ") : rest;
const col = (picked.length ? picked : cols).find((i) => rowOf(table, i, size) >= 0);
if (col === undefined) return log(fmt.color("bad", `No size ${args.slice(1).join(" ")}`), `sizes ${word} shows the table`);
const found = table.rows[rowOf(table, col, size)];
log(`${table.title}: ${table.header[col]} ${found[col]}`,
  fmt.table(cols.filter((i) => i !== col && found[i] !== "").map((i) => [table.header[i], String(found[i])])));
