// morse.js: text to Morse code and back, and a page that teaches it a few letters at a time. No network, no permissions.
// @command
// @desc Text to Morse code and back: morse sos. A page teaches the letters a few at a time, by sight and by tapping them in, and a widget has those you are learning
// @usage [<text>|<code>]
// @title Morse
// @icon more_horiz
// @author Kolahal
// @version 1.0
// @widget deck 2x2
// @page
// @web learn.html
// @tags morse, code, telegraph, radio, letters, learning
// @requires 1.16.0
//
// Usage:
//   morse sos              ... --- ...
//   morse ... --- ...      SOS
//   morse                  the letters you are learning, and the next ones
//   gui morse              the page that teaches them
//
// Letters of a code have a space between them, and words a /. The code is International Morse as ITU-R M.1677-1 has
// it: A to Z, É, 0 to 9 and . , : ? ' - / ( ) " = + @ and the multiplication sign. Other accents are left off (ü is
// sent as U), and a character that has no code is left out, and named. A code that is none comes back in brackets.
//
// The page teaches 36 letters and digits in nine steps, the short and common ones first. It asks them both ways: which
// letter is this code, and tap this letter in, with a short touch for a dot and a long one for a dash. One that you
// got wrong is asked more often. A step is done when you had each of its letters right four times in a row, and
// the next letters join then. The page needs Android 11.
//
// The widget has a card for each letter you are learning: the code, and after a tap the letter. Nothing runs for that.

const CODES = {
  A: ".-", B: "-...", C: "-.-.", D: "-..", E: ".", É: "..-..", F: "..-.", G: "--.", H: "....", I: "..", J: ".---",
  K: "-.-", L: ".-..", M: "--", N: "-.", O: "---", P: ".--.", Q: "--.-", R: ".-.", S: "...", T: "-", U: "..-",
  V: "...-", W: ".--", X: "-..-", Y: "-.--", Z: "--..",
  0: "-----", 1: ".----", 2: "..---", 3: "...--", 4: "....-", 5: ".....", 6: "-....", 7: "--...", 8: "---..", 9: "----.",
  ".": ".-.-.-", ",": "--..--", ":": "---...", "?": "..--..", "'": ".----.", "-": "-....-", "/": "-..-.",
  "(": "-.--.", ")": "-.--.-", '"': ".-..-.", "=": "-...-", "+": ".-.-.", "@": ".--.-.",
};
// X and × share a code: it is read as X.
const LETTERS = {};
for (const c in CODES) LETTERS[CODES[c]] = c;
LETTERS["...---..."] = "SOS"; // the distress signal is sent as one sign, without the spaces

const STEPS = ["ETAN", "IMSO", "RDUK", "GWHL", "FPBV", "CXY", "JQZ", "12345", "67890"];
const ROW = 4; // right in a row, for a letter to count as known

const started = event ? event.name : null;
// A code as it is shown: dots and dashes that are easy to tell apart.
const draw = (code) => Array.from(code, (c) => (c === "." ? "•" : "—")).join(" ");

// ---- text and code -----------------------------------------------------------------------------------------

// What a phone's keyboard or a web page makes of dots and dashes, as plain ones.
const plain = (s) => s.replace(/…/g, "...").replace(/[·•∙⋅*]/g, ".").replace(/[−–—‐‑_]/g, "-").replace(/\|/g, "/");
const isCode = (s) => /^[.\-/\s]+$/.test(plain(s)) && /[.-]/.test(plain(s));

function encode(text) {
  const left = [];
  const quotes = text.replace(/[‘’`]/g, "'").replace(/[“”„]/g, '"').replace(/[–—−]/g, "-").replace(/…/g, "...").replace(/×/g, "x");
  const words = quotes.toUpperCase().split(/\s+/).map((word) => {
    const codes = [];
    for (const c of word.normalize("NFC")) {
      const known = CODES[c] ? c : Array.from(c.normalize("NFD"))[0];
      if (CODES[known]) codes.push(CODES[known]);
      else if (!left.includes(c)) left.push(c);
    }
    return codes.join(" ");
  });
  return { text: words.filter(Boolean).join(" / "), left };
}
function decode(code) {
  const bad = [];
  const words = plain(code).split("/").map((word) =>
    word.trim().split(/\s+/).filter(Boolean).map((c) => {
      if (LETTERS[c]) return LETTERS[c];
      if (!bad.includes(c)) bad.push(c);
      return `[${c}]`;
    }).join(""));
  return { text: words.filter(Boolean).join(" "), bad };
}

// ---- what you know -----------------------------------------------------------------------------------------

// For each letter: right, wrong, and right in a row. visit is the page's answers that were taken last.
let saved = {};
try { saved = JSON.parse(store.get("known") || "{}"); } catch (e) { /* starts anew */ }
const known = saved.letters || {};
const inRow = (c) => (known[c] ? known[c][2] : 0);
const stepDone = (letters) => Array.from(letters).every((c) => inRow(c) >= ROW || (known[c] && known[c][3]));
// The step you are at. A letter once known keeps its step done: known[c][3].
const at = () => {
  const i = STEPS.findIndex((s) => !stepDone(s));
  return i < 0 ? STEPS.length : i;
};
const save = () => store.set("known", JSON.stringify(saved));

// The page's answers: "got <visit> <first number> E+ T- …". The page sends again those it hasn't seen taken, so each has a
// number, and one that was taken already is left out.
function takeAnswers([, visit, first, ...words]) {
  words.forEach((w, i) => {
    const n = Number(first) + i, m = /^([A-Z0-9])([+-])$/.exec(w);
    if (!(n > 0) || !m || (saved.visit && saved.visit.id === visit && n <= saved.visit.n)) return;
    const k = known[m[1]] || [0, 0, 0, 0];
    if (m[2] === "+") { k[0]++; k[2]++; } else { k[1]++; k[2] = 0; }
    if (k[2] >= ROW) k[3] = 1;
    known[m[1]] = k;
    saved.visit = { id: visit, n };
  });
  saved.letters = known;
  save();
}

// ---- the page, the widget and the log ----------------------------------------------------------------------

function chart() {
  const rows = [];
  const all = STEPS.join("").split("").sort((a, b) => /\d/.test(a) - /\d/.test(b) || (a < b ? -1 : 1));
  const half = all.length / 2;
  for (let i = 0; i < half; i++) {
    rows.push([all[i], all[i + half]].flatMap((c) => [known[c] && known[c][3] ? fmt.color("good", c) : c, draw(CODES[c])]));
  }
  return rows;
}
const learned = () => STEPS.join("").split("").filter((c) => known[c] && known[c][3]).length;

function thePage() {
  const step = at(), cards = [];
  cards.push({
    kind: "web", file: "learn.html",
    data: { steps: STEPS, codes: Object.fromEntries(STEPS.join("").split("").map((c) => [c, CODES[c]])), known, step, row: ROW, visit: saved.visit || null },
    alt: "Learn Morse a few letters at a time: read a code, and tap a letter in. It needs Android 11",
  });
  const any = Object.keys(known).length > 0;
  cards.push({
    kind: "table", title: "All of them", rows: chart(), footer: learned() ? "The ones you know are green" : undefined,
    menu: any ? [{ label: "Start over", args: "reset", danger: true, form: { title: "Forget what you know?", button: "Start over" } }] : undefined,
  });
  return {
    title: "Morse",
    subtitle: step < STEPS.length ? `Step ${step + 1} of ${STEPS.length}: ${Array.from(STEPS[step]).join(" ")}` : "You know all 36",
    cards, staleAfter: 604800,
    buttons: started === "page" && store.get("before") ? [{ label: "Undo", icon: "undo", args: "undo" }] : undefined,
  };
}

function fillWidget() {
  const step = at();
  // This step's letters, those you know least first; then the last step's, to keep them.
  const order = (s) => Array.from(s || "").sort((a, b) => inRow(a) - inRow(b));
  const letters = step < STEPS.length ? [...order(STEPS[step]), ...order(STEPS[step - 1])] : order(STEPS.join(""));
  const learn = { args: "learn", page: "plugin", label: "Learn" };
  widget.show({
    kind: "deck", title: "Morse", icon: "more_horiz",
    items: letters.slice(0, 10).map((c) => ({ title: draw(CODES[c]), text: "Which letter?", back: c })),
    menu: [learn], staleAfter: 86400,
  });
}

const word = String(args[0] ?? "");
const usage = () => log("Text to Morse and back", "morse sos\nmorse ... --- ...", { copy: "morse sos" });

if (started === "widget") {
  // only its card, below
} else if (started === "page" || (started === "action" && word === "learn")) {
  if (word === "got") takeAnswers(args);
  if (word !== "undo") store.set("before", null);
  if (word === "reset") {
    store.set("before", JSON.stringify(saved));
    saved = {};
    for (const c in known) delete known[c];
    save();
  }
  if (word === "undo" && store.get("before")) {
    saved = JSON.parse(store.get("before"));
    Object.assign(known, saved.letters);
    saved.visit = null;
    store.set("before", null);
    save();
  }
  if (!page.show(thePage())) usage();
} else if (word === "") {
  // gui morse, and morse alone
  const p = thePage();
  if (!page.show(p)) {
    const step = Math.min(at(), STEPS.length - 1);
    log(`${learned()} of 36 letters known`, fmt.table(Array.from(STEPS[step]).map((c) => [c, draw(CODES[c])])) + "\ngui morse teaches them\nmorse sos writes a text in Morse");
  }
} else if (isCode(argline)) {
  const { text, bad } = decode(argline);
  log(text, bad.length ? `Not a letter's code: ${bad.join(" ")}` : plain(argline), { copy: text });
} else {
  const { text, left } = encode(argline);
  if (!text) log("Morse has no code for that", "It has A to Z, 0 to 9 and . , : ? ' - / ( ) \" = + @");
  else log(text, [argline, left.length && `Left out, as Morse has no code for it: ${left.join(" ")}`].filter(Boolean).join("\n"), { copy: text, mono: "1" });
}

fillWidget();
