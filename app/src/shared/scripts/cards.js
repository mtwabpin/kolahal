// cards.js: flashcards of your own, asked again just before you forget them. No network.
// @command
// @desc Your own flashcards, typed, pasted or shared one a line, and asked again after 1, 2, 4 days and so on up to 64. A widget and a page
// @usage [add [#<deck>] <front> = <back>|paste [#<deck>]|ask|list [<deck>]|export [<deck>]|undo]
// @title Flashcards
// @icon style
// @author Kolahal
// @version 1.1
// @widget deck 4x2
// @page
// @web review.html
// @share text
// @uses clipboard
// @option new 10 [number 0..1000 cards] New cards a day, at most
// @tags flashcards, cards, learning, vocabulary, language, memory, spaced repetition, Leitner, study
// @requires 1.18.0
//
// Usage:
//   cards                             how many cards are due, and your decks
//   cards add hola = hello            a new card, in the deck you used last
//   cards add #spanish hola = hello   a new card in the deck Spanish
//   cards paste                       the cards on the clipboard, one a line
//   cards ask                         asks a card that is due in the log
//   cards list spanish                the cards of a deck
//   cards export spanish              a deck as text; without a name, all of them
//   cards undo                        takes the last change back
//   gui cards                         the page: go through what is due, and your decks
//
// A list to paste, or to share with Flashcards from another app, has one card a line:
//   # Spanish
//   hola = hello
//   gracias = thank you
// A line with # and no = names the deck of the lines under it. A tab may stand in place of the =, as
// spreadsheets and other flashcard apps write it. A line with neither is left out, and the answer says how many
// were. A front that the deck has already gets the new back. cards export writes the same form.
//
// When a card comes back is the Leitner system with seven boxes. A new card you know goes to the first box and is
// asked again after 1 day, and each time you know it, it goes one box further: 2, 4, 8, 16, 32 and 64 days. One you
// don't know goes back to the start and is asked again the same day. New cards are let in a few a day.
//
// The widget has up to ten of today's cards. A tap turns a card to its answer, the next tap goes to the next card.
// Its check says that you knew it. One you didn't know needs no tap: it stays due, and the page has Again for it.
// The page's cards need Android 11; on an older phone, cards ask does the same in the log.
//
// Everything is in this plugin's own database, on the phone. It asks for the clipboard for Paste and Copy as text.
// With that off, share the text with Flashcards, and copy an export from the log.

const FRONT = 200, BACK = 200, NAME = 40; // the longest texts; a form's field takes 200 characters
const MAX_CARDS = 5000;
const BOXES = 7;
const ROWS = 20; // cards a page. A page holds 64 KB, which 20 rows stay under even with the longest texts in Chinese
const DECKS = 40; // decks on the page, for the same reason
const HOME = 10; // what a deck widget holds
const UNDO_FOR = 3600; // seconds that the page and the widget offer Undo

const started = event ? event.name : null;
const values = (event && event.values) || {};
const now = Math.floor(Date.now() / 1000);

// ---- small things ------------------------------------------------------------------------------------------

const clean = (s) => String(s ?? "").replace(/\s+/g, " ").trim();
const cut = (s, n) => {
  const letters = Array.from(s);
  return letters.length <= n ? s : letters.slice(0, n - 1).join("") + "…";
};
const bytes = (s) => Array.from(s).reduce((n, c) => n + (c < "\x80" ? 1 : c < "\u0800" ? 2 : c.length === 1 ? 3 : 4), 0);
const count = (n, one, many = one + "s") => `${n} ${n === 1 ? one : many}`;
const key = (name) => clean(name).toLowerCase().replace(/ /g, "");
const cleanName = (s) => Array.from(clean(clean(s).replace(/^#+/, "").replace(/=/g, " "))).slice(0, NAME).join("");

// A day as "2026-12-23", in the phone's time zone; [n] days from today.
const dayFrom = (n) => {
  const d = new Date();
  const t = new Date(d.getFullYear(), d.getMonth(), d.getDate() + n, 12);
  return `${t.getFullYear()}-${String(t.getMonth() + 1).padStart(2, "0")}-${String(t.getDate()).padStart(2, "0")}`;
};
const today = dayFrom(0);
const daysTo = (day) => {
  const [y, m, d] = day.split("-").map(Number);
  const [y2, m2, d2] = today.split("-").map(Number);
  return Math.round((Date.UTC(y, m - 1, d) - Date.UTC(y2, m2 - 1, d2)) / 86400000);
};
const inDays = (n) => (n <= 0 ? "today" : n === 1 ? "tomorrow" : `in ${n} days`);
const tomorrow = new Date();
tomorrow.setHours(24, 0, 0, 0);
const toMidnight = Math.max(60, Math.floor(tomorrow.getTime() / 1000) - now);

// ---- the database ------------------------------------------------------------------------------------------

// cards: box 0 is a card not known yet; due is the day it is asked; first is the day it was first answered, null for a
// new one; batch is the change that added it. old has the cards that the last change changed or deleted, as they were.
if (db.query("PRAGMA user_version")[0].user_version < 1) {
  db.transaction(() => {
    const columns = "(id INTEGER PRIMARY KEY, deck INTEGER, front TEXT, back TEXT, box INTEGER, due TEXT, first TEXT, batch INTEGER)";
    db.exec("CREATE TABLE IF NOT EXISTS decks (id INTEGER PRIMARY KEY, name TEXT)");
    db.exec(`CREATE TABLE IF NOT EXISTS cards ${columns}`);
    db.exec(`CREATE TABLE IF NOT EXISTS old ${columns}`);
    db.exec("CREATE TABLE IF NOT EXISTS meta (name TEXT PRIMARY KEY, value TEXT)");
    db.exec("CREATE INDEX IF NOT EXISTS by_deck ON cards (deck, front)");
    db.exec("CREATE INDEX IF NOT EXISTS by_due ON cards (due)");
    db.exec("PRAGMA user_version = 1");
  });
}

const getMeta = (name) => {
  const row = db.query("SELECT value FROM meta WHERE name = ?", [name])[0];
  return row ? JSON.parse(row.value) : null;
};
const setMeta = (name, value) => db.exec("INSERT OR REPLACE INTO meta VALUES (?, ?)", [name, JSON.stringify(value)]);
const one = (sql, list) => db.query(sql, list)[0];
const card = (id) => (/^\d{1,15}$/.test(id ?? "") ? one("SELECT * FROM cards WHERE id = ?", [Number(id)]) : undefined);
const total = () => one("SELECT COUNT(*) AS n FROM cards").n;

// The decks that have cards, by name, with how many cards each has, how many were known at least once and how many are due.
const decks = () =>
  db.query(
    `SELECT d.id AS id, d.name AS name, COUNT(*) AS cards, SUM(c.box > 0) AS known,
       SUM(c.first IS NOT NULL AND c.due <= ?) AS due, SUM(c.first IS NULL) AS fresh
     FROM cards c JOIN decks d ON d.id = c.deck GROUP BY d.id ORDER BY d.name COLLATE NOCASE, d.id`,
    [today],
  );
const findDeck = (name) => db.query("SELECT id, name FROM decks ORDER BY id").find((d) => key(d.name) === key(name));
const deckFor = (name) => {
  const found = findDeck(name);
  return found ? found.id : db.exec("INSERT INTO decks (name) VALUES (?)", [name]).id;
};
const lastDeck = () => getMeta("deck") || "Cards";

// Runs [fn] as one change that Undo takes back whole. [fn] gets the change's number, for the cards it adds, and keeps
// what it changes or deletes with keep(). It returns what it did, in words, or nothing when it did nothing.
function change(fn) {
  return db.transaction(() => {
    const batch = (getMeta("batch") || 0) + 1;
    setMeta("batch", batch);
    const before = getMeta("undo");
    let kept = false;
    const fresh = () => { if (!kept) { db.exec("DELETE FROM old"); kept = true; } };
    const extra = {};
    const did = fn(batch, (where, list) => { fresh(); db.exec(`INSERT OR IGNORE INTO old SELECT * FROM cards WHERE ${where}`, list); }, extra);
    if (did) { fresh(); setMeta("undo", { did, batch, at: now, ...extra }); } else if (kept) setMeta("undo", null);
    else setMeta("undo", before);
    return did;
  });
}

function undo() {
  const last = getMeta("undo");
  if (!last) return null;
  db.transaction(() => {
    db.exec("DELETE FROM cards WHERE batch = ?", [last.batch]);
    db.exec("INSERT OR REPLACE INTO cards SELECT * FROM old");
    db.exec("DELETE FROM old");
    if (last.deck) db.exec("UPDATE decks SET name = ? WHERE id = ?", [last.name, last.deck]);
    setMeta("undo", null);
  });
  return last.did;
}
const canUndo = () => {
  const last = getMeta("undo");
  return !!last && now - last.at < UNDO_FOR;
};

// ---- cards in and out --------------------------------------------------------------------------------------

// "hola = hello", or with a tab: { front, back }, or null for a line that isn't a card.
function readCard(line) {
  let at = line.indexOf("\t"), wide = 1;
  if (at < 0) { at = line.indexOf(" = "); wide = 3; }
  if (at < 0) { at = line.indexOf("="); wide = 1; }
  if (at < 0) return null;
  // Past a second tab are another app's own fields, such as tags.
  const front = clean(line.slice(0, at)), back = clean(line.slice(at + wide).split("\t")[0]);
  return front && back ? { front, back } : null;
}

// Adds the cards of [text], one a line, to the deck called [name] until a line names another. Returns
// { did, bad, long, same, full }: what it did in words, and how many lines it left out and why.
function take(text, name) {
  const out = { did: null, bad: 0, long: 0, same: 0, full: 0 };
  out.did = change((batch, keep) => {
    let deck = null, room = MAX_CARDS - total(), added = 0, changed = 0, into = null;
    const names = new Set();
    for (const raw of text.split(/[\r\n]+/)) {
      const line = raw.trim();
      if (!line || /^#(separator|html|tags|columns|notetype|deck|guid)\b.*:/i.test(line)) continue; // Anki's own first lines
      const c = readCard(line);
      if (!c) {
        const named = line.startsWith("#") && cleanName(line);
        if (named) { name = named; deck = null; } else out.bad++;
        continue;
      }
      if (Array.from(c.front).length > FRONT || Array.from(c.back).length > BACK) { out.long++; continue; }
      if (deck === null) deck = deckFor(name);
      const there = one("SELECT id, back, batch FROM cards WHERE deck = ? AND front = ?", [deck, c.front]);
      if (there && there.back === c.back) { out.same++; continue; }
      if (there) {
        if (there.batch !== batch) { keep("id = ?", [there.id]); changed++; }
        db.exec("UPDATE cards SET back = ? WHERE id = ?", [c.back, there.id]);
      } else {
        if (room-- <= 0) { out.full++; continue; }
        db.exec("INSERT INTO cards (deck, front, back, box, due, first, batch) VALUES (?, ?, ?, 0, ?, NULL, ?)", [deck, c.front, c.back, today, batch]);
        added++;
      }
      into = name;
      names.add(key(name));
    }
    if (!added && !changed) return null;
    setMeta("deck", into);
    const where = names.size > 1 ? count(names.size, "deck") : one("SELECT name FROM decks WHERE id = ?", [deckFor(into)]).name;
    return [added && `added ${count(added, "card")} to ${where}`, changed && `changed ${count(changed, "card")}${added ? "" : ` in ${where}`}`]
      .filter(Boolean).join(", ").replace(/^./, (c) => c.toUpperCase());
  });
  return out;
}

// What take() left out, in words, a line each.
const leftOut = (r) =>
  [
    r.same && `${count(r.same, "card was", "cards were")} there already`,
    r.bad && `${count(r.bad, "line")} without a = or a tab left out`,
    r.long && `${count(r.long, "line")} left out: a side is over ${FRONT} characters`,
    r.full && `${count(r.full, "card")} left out: ${MAX_CARDS} cards is the most`,
  ].filter(Boolean).join("\n");
const UNDO = { actions: [{ label: "Undo", args: "undo" }] };
// Logs what take() did. The first line is what a page shows of it.
function tellTaken(r) {
  if (r.did) log(r.did, leftOut(r), UNDO);
  else log(r.same && !r.bad && !r.long ? "Nothing new: those cards were there already" : "No cards added", leftOut(r) || "One card a line: hola = hello");
}

function asText(id) {
  const lines = [];
  for (const d of decks()) {
    if (id && d.id !== id) continue;
    lines.push(`# ${d.name}`);
    for (const c of db.query("SELECT front, back FROM cards WHERE deck = ? ORDER BY id", [d.id])) {
      lines.push(c.front.includes("=") ? `${c.front}\t${c.back}` : `${c.front} = ${c.back}`);
    }
  }
  return lines.join("\n");
}

// ---- asking ------------------------------------------------------------------------------------------------

const newADay = Math.min(1000, Math.max(0, Math.floor(Number(options.new)) || 0));

// What to ask today, at most [n]: what is due, the longest waiting first, then a day's share of the new cards.
function dueCards(n) {
  const again = db.query("SELECT * FROM cards WHERE first IS NOT NULL AND due <= ? ORDER BY due, box, id LIMIT ?", [today, n]);
  const room = Math.min(n - again.length, newADay - one("SELECT COUNT(*) AS n FROM cards WHERE first = ?", [today]).n);
  return room > 0 ? again.concat(db.query("SELECT * FROM cards WHERE first IS NULL ORDER BY id LIMIT ?", [room])) : again;
}
function dueCount() {
  const again = one("SELECT COUNT(*) AS n FROM cards WHERE first IS NOT NULL AND due <= ?", [today]).n;
  const fresh = one("SELECT COUNT(*) AS n FROM cards WHERE first IS NULL").n;
  return again + Math.max(0, Math.min(fresh, newADay - one("SELECT COUNT(*) AS n FROM cards WHERE first = ?", [today]).n));
}
// When the next cards come, once nothing is due today: "Next: 3 cards tomorrow".
function nextWords() {
  const next = one("SELECT due, COUNT(*) AS n FROM cards WHERE first IS NOT NULL AND due > ? GROUP BY due ORDER BY due LIMIT 1", [today]);
  const fresh = newADay ? Math.min(newADay, one("SELECT COUNT(*) AS n FROM cards WHERE first IS NULL").n) : 0;
  if (fresh) return `Next: ${count(fresh + (next && daysTo(next.due) === 1 ? next.n : 0), "card")} tomorrow`;
  return next ? `Next: ${count(next.n, "card")} ${inDays(daysTo(next.due))}` : "";
}

const daysOf = (box) => 2 ** (box - 1); // 1, 2, 4 … 64
// Whether [c] was known already today. A card goes one box further at a time, but the button of an older line, or the
// widget and the page at once, can say again that it was known.
const isDone = (c) => c.first !== null && c.due > today;
// Puts [c] in its next box, or back at the start. Inside change().
function answer(c, knew) {
  const box = knew ? Math.min(BOXES, c.box + 1) : 0;
  db.exec("UPDATE cards SET box = ?, due = ?, first = ? WHERE id = ?", [box, knew ? dayFrom(daysOf(box)) : today, c.first ?? today, c.id]);
}
function answerOne(id, knew) {
  const c = card(id);
  if (!c || (knew && isDone(c))) return c;
  change((batch, keep) => {
    keep("id = ?", [c.id]);
    answer(c, knew);
    return `Answered ${cut(c.front, 40)}`;
  });
  return card(id);
}

// The page's answers: "got <visit> <first number> 12+ 15- …". The page sends again those it hasn't seen taken, so each
// has a number, and one that was taken already is left out.
function takeAnswers([, visit, first, ...words]) {
  const list = words.map((w, i) => ({ n: Number(first) + i, m: /^(\d{1,15})([+-])$/.exec(w) })).filter((a) => a.n > 0 && a.m);
  const seen = getMeta("visit") || {};
  const fresh = list.filter((a) => seen.id !== visit || a.n > seen.n);
  if (!fresh.length) return;
  change((batch, keep) => {
    let last = null;
    for (const a of fresh) {
      const c = card(a.m[1]);
      if (!c || (a.m[2] === "+" && isDone(c))) continue; // deleted or known meanwhile
      keep("id = ?", [c.id]);
      answer(c, a.m[2] === "+");
      last = c;
    }
    setMeta("visit", { id: visit, n: fresh[fresh.length - 1].n });
    return last && `Answered ${cut(last.front, 40)}`;
  });
}

// ---- forms -------------------------------------------------------------------------------------------------

const deckField = (label, value) => ({ name: "deck", kind: "text", label, value, max: NAME });
const addTap = (back, name) => ({
  label: "Add", args: `new ${back}`,
  form: { title: "Add a card", button: "Add", fields: [
    { name: "front", kind: "text", label: "Front", max: FRONT, hint: "hola" },
    { name: "back", kind: "text", label: "Back", max: BACK, hint: "hello" },
    deckField("Deck", name || lastDeck()),
  ] },
});
const pasteTap = (back, name) => ({
  label: "Paste", args: `paste-to ${back}`,
  form: { title: "Paste cards, one a line", button: "Paste", fields: [deckField("Deck", name || lastDeck())] },
});

// ---- the page ----------------------------------------------------------------------------------------------

function pageButtons(back, name) {
  const list = [{ icon: "add", ...addTap(back, name) }];
  if (allowed("clipboard")) list.push({ icon: "content_paste", ...pasteTap(back, name) });
  if (canUndo()) list.push({ label: "Undo", icon: "undo", args: `undo ${back}` });
  return list;
}

function mainPage() {
  const all = decks(), due = dueCount(), cards = [];
  if (all.length) {
    // As many as fit: a web card's data holds 32000 characters, and the decks need room on the page too.
    const list = [];
    let size = 0;
    for (const c of dueCards(60)) {
      const row = { id: c.id, front: c.front, back: c.back, box: c.box, fresh: c.first === null };
      size += bytes(JSON.stringify(row)) + 12;
      if (size > 26000) break;
      list.push(row);
    }
    cards.push({
      kind: "web", file: "review.html", data: { cards: list, due, boxes: BOXES, next: nextWords(), visit: getMeta("visit") },
      alt: due ? `${count(due, "card")} to go through today. Type cards ask to be asked in the log` : "Nothing is due today",
    });
  }
  cards.push({
    kind: "list", title: "Decks", items: all.slice(0, DECKS).map((d) => ({
      title: d.name,
      detail: `${count(d.cards, "card")}, ${d.known} known`,
      trailing: d.due ? `${d.due} due` : d.fresh ? `${d.fresh} new` : undefined,
      tap: { args: `deck ${d.id}`, page: "plugin", label: "Open" },
      menu: [
        { label: "Rename", args: `rename ${d.id}`, form: { title: "Rename the deck", button: "Rename", fields: [
          deckField("Name", d.name),
        ] } },
        ...(allowed("clipboard") ? [{ label: "Copy as text", args: `copy ${d.id}` }] : []),
        { label: "Delete deck", args: `drop ${d.id}`, danger: true, form: { title: cut(`Delete ${d.name}?`, 40), button: "Delete" } },
      ],
    })),
    empty: allowed("clipboard") ? "No cards yet. Tap Add, or Paste for a list" : "No cards yet. Tap Add to write one",
    footer: all.length > DECKS ? `And ${all.length - DECKS} more: type cards list and a name` : undefined,
    emptyDetail: "A list has one card a line: hola = hello",
  });
  return {
    title: "Flashcards",
    subtitle: all.length ? `${due} of ${count(all.reduce((n, d) => n + d.cards, 0), "card")} due today` : undefined,
    cards, buttons: pageButtons("main"), refresh: { args: "" }, staleAfter: toMidnight,
  };
}

function deckPage(id, from) {
  const d = decks().find((x) => x.id === id);
  if (!d) return { ...mainPage(), title: "Flashcards" };
  from = Math.max(0, Math.min(from || 0, Math.floor((d.cards - 1) / ROWS) * ROWS));
  const back = `${id}/${from}`;
  const rows = db.query("SELECT * FROM cards WHERE deck = ? ORDER BY front COLLATE NOCASE, id LIMIT ? OFFSET ?", [id, ROWS, from]);
  const edit = (c) => ({
    args: `edit ${c.id} ${back}`, label: "Edit",
    form: { title: "Edit the card", button: "Save", fields: [
      { name: "front", kind: "text", label: "Front", max: FRONT, value: c.front },
      { name: "back", kind: "text", label: "Back", max: BACK, value: c.back },
    ] },
  });
  const turn = (at) => ({ label: `${at + 1} to ${Math.min(at + ROWS, d.cards)}`, args: `deck ${id} ${at}` });
  const p = {
    title: d.name,
    subtitle: d.cards > ROWS ? `${from + 1} to ${from + rows.length} of ${d.cards} cards` : count(d.cards, "card"),
    cards: [{
      kind: "list", items: rows.map((c) => ({
        title: cut(c.front, 80), detail: cut(c.back, 120),
        trailing: c.first === null ? "New" : inDays(daysTo(c.due)),
        tap: edit(c),
        menu: [{ label: "Delete", args: `rm ${c.id} ${back}`, danger: true, form: { title: cut(`Delete ${c.front}?`, 40), button: "Delete" } }],
      })),
      empty: "No cards",
    }],
    refresh: { args: `deck ${id} ${from}` }, staleAfter: toMidnight,
  };
  if (from > 0) p.previous = turn(from - ROWS);
  if (from + ROWS < d.cards) p.next = turn(from + ROWS);
  const buttons = pageButtons(back, d.name);
  // With previous and next a page has one button: Undo while there is something to take back, else Add.
  p.buttons = p.previous || p.next ? [buttons[buttons.length - 1].label === "Undo" ? buttons[buttons.length - 1] : buttons[0]] : buttons;
  return p;
}

// [back] is where a change was made: "main", or a deck and its first row, "3/25".
function show(back) {
  const m = /^(\d{1,15})\/(\d{1,9})$/.exec(back || "");
  const p = m ? deckPage(Number(m[1]), Number(m[2])) : mainPage();
  if (!page.show(p)) logDecks();
}

// ---- the widget --------------------------------------------------------------------------------------------

// Ten of today's cards. They stay the same ten until all are known, so a card never changes under a finger: one
// that is known keeps its place and says when it comes back.
function fillWidget() {
  let kept = {};
  try { kept = JSON.parse(store.get("home") || "{}"); } catch (e) { /* made anew below */ }
  let list = kept.day === today ? kept.ids.map((id) => card(String(id))).filter(Boolean) : [];
  const open = (c) => c.first === null || c.due <= today;
  // Not on a tap: the card that shows may be turned, and another in its place would show its answer first.
  if (!list.length || (started !== "action" && !list.some(open))) {
    list = dueCards(HOME);
    store.set("home", JSON.stringify({ day: today, ids: list.map((c) => c.id) }));
  }
  const openPage = { args: "", page: "plugin", label: "Open Flashcards" };
  const menu = [addTap("main"), ...(canUndo() ? [{ label: "Undo", args: "undo" }] : []), { ...openPage, label: "Decks" }];
  const spec = { title: "Flashcards", icon: "style", menu, staleAfter: Math.min(1800, toMidnight) };
  if (list.length) {
    spec.kind = "deck";
    spec.items = list.map((c) =>
      open(c)
        ? { title: cut(c.front, 80), back: cut(c.back, 120), button: { icon: "check", tap: { args: `knew ${c.id}`, label: "I knew it" } } }
        : { title: cut(c.front, 80), text: `Known, again ${inDays(daysTo(c.due))}` },
    );
  } else {
    // A deck takes no tap of its own, so this is a text.
    spec.kind = "text";
    spec.text = total() ? "All done for today" : "No cards yet";
    spec.caption = total() ? nextWords() || undefined : "Tap to add some";
    spec.tap = openPage;
  }
  widget.show(spec);
}

// ---- the log -----------------------------------------------------------------------------------------------

function logDecks() {
  const all = decks(), due = dueCount();
  if (!all.length) return log("No flashcards yet", "To add one: cards add hola = hello", { copy: "cards add hola = hello" });
  const rows = [["Deck", "Cards", "Known", "New", "Due"], ...all.slice(0, 49).map((d) => [d.name, d.cards, d.known, d.fresh, d.due])];
  log(due ? `${count(due, "card")} due today` : "No cards due today", fmt.table(rows, { header: true, align: "lrrrr" }) + (due ? "" : `\n${nextWords()}`),
    due ? { actions: [{ label: "Ask me", args: "ask" }] } : undefined);
}
// Asks the next card that is due, but the one just answered last. [before] is what became of that one.
function ask(before, not) {
  const list = dueCards(HOME), c = list.find((x) => x.id !== not) || list[0];
  if (!c) return log(total() ? "All done for today" : "No flashcards yet", [before, total() ? nextWords() : "To add one: cards add hola = hello"].filter(Boolean).join("\n"));
  log(c.front, before || one("SELECT name FROM decks WHERE id = ?", [c.deck]).name, { actions: [{ label: "Show answer", args: `show ${c.id}` }] });
}
function listDeck(name) {
  const all = decks();
  const d = name ? all.find((x) => key(x.name) === key(name)) : all.length === 1 ? all[0] : null;
  if (!d) {
    if (name) log(`No deck called ${name}`, all.length ? `Decks: ${all.map((x) => x.name).join(", ")}` : undefined);
    else logDecks();
    return;
  }
  const rows = db.query("SELECT * FROM cards WHERE deck = ? ORDER BY front COLLATE NOCASE, id LIMIT 50", [d.id]);
  log(`${d.name}: ${count(d.cards, "card")}`,
    fmt.table(rows.map((c) => [cut(c.front, 80), cut(c.back, 80), c.first === null ? "new" : inDays(daysTo(c.due))])) +
      (d.cards > 50 ? `\nThe first 50. gui cards has them all` : ""));
}
function exportText(name) {
  const d = name ? findDeck(name) : null;
  if (name && !d) return listDeck(name);
  const text = asText(d && d.id);
  if (!text) return logDecks();
  // A log line holds less than a big collection, and the clipboard takes 100000 characters.
  const copied = allowed("clipboard") && text.length <= 100000 && clipboard.set(text) !== false;
  if (text.length > 200000) return log("Too much for one export", `Export one deck: cards export ${decks()[0].name}`);
  log(copied ? "Copied your cards" : "Your cards as text", text, { copy: text });
}
function paste(name) {
  if (!allowed("clipboard")) return log("Paste needs the clipboard", "Turn it on on this plugin's sheet, or share the text with Flashcards from another app");
  const text = clipboard.get();
  if (!text || !text.trim()) return log("The clipboard has no text", "Copy a list first, one card a line: hola = hello");
  const r = take(text, cleanName(name) || lastDeck());
  tellTaken(r);
  return r.did;
}

// ---- what to do --------------------------------------------------------------------------------------------

const [word, arg, third] = [String(args[0] ?? "").toLowerCase(), args[1], args[2]];
const rest = args.slice(1).join(" ");
const onPage = started === "page";

if (started === "share") {
  tellTaken(take(event.text || "", "Cards"));
} else if (started === "widget") {
  // only its card, below
} else if (word === "") {
  show();
} else if (word === "add") {
  const m = /^#(\S+)\s+(.*)$/.exec(rest);
  const line = m ? m[2] : rest;
  if (!readCard(line)) log("Write a card as front = back", "cards add hola = hello", { copy: "cards add hola = hello" });
  else tellTaken(take(line, (m && cleanName(m[1]).replace(/^./, (c) => c.toUpperCase())) || lastDeck()));
} else if (word === "new" && values.front) {
  // The form: each side as it was written, also with a = in it.
  const r = take(`${clean(values.front)}\t${clean(values.back)}`, cleanName(values.deck) || lastDeck());
  if (r.same) form.error("The deck has this card already", "front");
  else if (r.full) form.error(`${MAX_CARDS} cards is the most`);
  else if (onPage) show(arg);
} else if (word === "paste") {
  paste(rest);
} else if (word === "paste-to") {
  if (paste(values.deck)) show(arg);
} else if (word === "ask") {
  ask();
} else if (word === "show") {
  const c = card(arg);
  if (!c) log("That card is gone");
  else {
    log(c.front, c.back, { actions: [
      { label: "Again", args: `again ${c.id}` },
      { label: "I knew it", args: `knew ${c.id}` },
    ] });
  }
} else if (word === "knew" || word === "again") {
  const c = answerOne(arg, word === "knew");
  if (!event || !event.widget) ask(c ? `${cut(c.front, 40)}: again ${inDays(daysTo(c.due))}` : "That card is gone", c && c.id);
} else if (word === "got") {
  takeAnswers(args);
  show();
} else if (word === "deck") {
  const p = deckPage(Number(arg) || 0, Number(third) || 0);
  if (!page.show(p)) page.log(p);
} else if (word === "edit" && values.front) {
  const c = card(arg), front = clean(values.front), back = clean(values.back);
  const twin = c && one("SELECT id FROM cards WHERE deck = ? AND front = ? AND id <> ?", [c.deck, front, c.id]);
  if (!c) log("That card is gone");
  else if (twin) form.error("The deck has a card with this front", "front");
  else {
    change((batch, keep) => {
      if (front === c.front && back === c.back) return null;
      keep("id = ?", [c.id]);
      db.exec("UPDATE cards SET front = ?, back = ? WHERE id = ?", [front, back, c.id]);
      return `Changed ${cut(front, 40)}`;
    });
    show(third);
  }
} else if (word === "rm") {
  const c = card(arg);
  if (c) {
    change((batch, keep) => {
      keep("id = ?", [c.id]);
      db.exec("DELETE FROM cards WHERE id = ?", [c.id]);
      return `Deleted ${cut(c.front, 40)}`;
    });
  }
  show(third);
} else if (word === "rename" && values.deck) {
  const id = Number(arg), name = cleanName(values.deck), other = findDeck(name);
  if (!name || (other && other.id !== id)) form.error(name ? "Another deck has this name" : "Write a name", "deck");
  else {
    change((batch, keep, extra) => {
      const d = one("SELECT name FROM decks WHERE id = ?", [id]);
      if (!d || d.name === name) return null;
      extra.deck = id;
      extra.name = d.name;
      db.exec("UPDATE decks SET name = ? WHERE id = ?", [name, id]);
      if (key(lastDeck()) === key(d.name)) setMeta("deck", name);
      return `Renamed ${d.name}`;
    });
    show();
  }
} else if (word === "drop") {
  const d = decks().find((x) => x.id === Number(arg));
  if (d) {
    change((batch, keep) => {
      keep("deck = ?", [d.id]);
      db.exec("DELETE FROM cards WHERE deck = ?", [d.id]);
      return `Deleted ${d.name}, ${count(d.cards, "card")}`;
    });
    log(`Deleted ${d.name}, ${count(d.cards, "card")}`, UNDO);
  }
  show();
} else if (word === "copy") {
  const text = asText(Number(arg)), n = text.split("\n").length - 1;
  if (text.length > 100000) log("Too long for the clipboard", "cards export writes it to the log");
  else if (!text) log("That deck is gone");
  else { clipboard.set(text); log(`Copied ${count(n, "card")}`); }
} else if (word === "list") {
  listDeck(rest);
} else if (word === "export") {
  exportText(rest);
} else if (word === "undo") {
  const did = undo();
  if (onPage) show(arg);
  else if (!event || !event.widget) log(did ? "Undone" : "Nothing to undo", did || undefined);
} else {
  log("Usage: cards [add|paste|ask|list|export|undo]", "cards add hola = hello", { copy: "cards add hola = hello" });
}

fillWidget();
