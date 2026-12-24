// @title On this day
// @icon history
// @desc What happened on this day in history, from Wikipedia: someone born today on a card, and a page with the day's births, events and deaths by year
// @author Kolahal
// @version 1.1
// @command
// @usage [births|top|events|deaths]
// @widget text 4x2
// @page open
// @every 1d
// @tags history, wikipedia, daily, today
// @requires 1.16.0
// @option list births|top|events What the card shows and the page opens with. Top is the few events that Wikipedia's editors chose. Both it and events have many wars and disasters
// @option lang en The Wikipedia to read, by its code: en, de, fr, es, it, pt, ru, sv, ar… Not every one has this list
// @uses internet
// @connects *.wikipedia.org
// @service Wikipedia
// @terms https://foundation.wikimedia.org/wiki/Policy:Terms_of_Use
// @content people
//
// Talks to: <lang>.wikipedia.org, /api/rest_v1/feed/onthisday (free, no key). A day's list is asked for once and
// kept: the births for the card, and the top events, all events and deaths when the page shows them.
//
// The card shows someone born today: many a day's events are wars and disasters, and no list says which. The list
// option has it show an event instead, and the page open with that list; the page always has all four. A tap opens the
// page; Another one and Read the article are in its menu (a long-press). On the page, Top is the few events that
// Wikipedia's editors chose (not every language has them). A tap on an
// event or a person opens the article, and a long-press shows the other articles it names. Long lists come in parts.
//
// The texts are by Wikipedia's contributors, under CC BY-SA 4.0 (https://creativecommons.org/licenses/by-sa/4.0/). The
// page says so and links it, and every entry links its article. Long ones are shortened.

const LICENSE = "https://creativecommons.org/licenses/by-sa/4.0/";
const FIRST = { births: "births", top: "selected", events: "events" }[options.list] || "births"; // what it opens with
const TYPES = [FIRST, ...["births", "selected", "events", "deaths"].filter((t) => t !== FIRST)];
const word = (type) => (type === "selected" ? "top" : type); // as it is typed
const TITLES = { selected: "Top events", events: "Events", births: "Births", deaths: "Deaths" };
const MONTHS = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"];
const PART = 50; // rows in one part of a long list
// What an event's own article has in its title.
const EVENT = /\b(battle|siege|massacre|bombing|crash|collision|disaster|earthquake|eruption|cyclone|hurricane|riot|revolt|rebellion|revolution|invasion|treaty|hijacking|assassination|coup|expedition|flight \d+|apollo \d+)\b/i;

const started = event && event.name;
const words = (argline || "").trim().toLowerCase().split(/\s+/).filter(Boolean);
const lang = (options.lang || "").trim().toLowerCase() || "en";
if (!/^[a-z][a-z-]{1,14}$/.test(lang)) throw new Error(`'${lang}' isn't a Wikipedia language, such as en or de`);

const now = new Date();
const pad = (n) => String(n).padStart(2, "0");
const today = `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
const dayName = (iso) => `${Number(iso.slice(8))} ${MONTHS[Number(iso.slice(5, 7)) - 1]}`;
// Seconds until just after midnight, when another day's events are due.
const untilMidnight = Math.max(60, Math.ceil((new Date(now.getFullYear(), now.getMonth(), now.getDate() + 1).getTime() - now.getTime()) / 1000) + 60);

// ---- the day's lists ----

const KEY = `day.${lang}`;
function read() {
  try {
    return JSON.parse(store.get(KEY) || "null");
  } catch (e) {
    return null;
  }
}

// An entry as it is kept: its year, its text, and the articles it names, the one it is about first.
function entry(e, person) {
  const text = String(e.text || "")
    .replace(/\u00ad/g, "") // soft hyphens
    .replace(/\s*\([^()]*\b(?:pictured|shown|audio featured|im Bild|Bild)\b[^()]*\)/gi, "") // its picture or sound isn't here
    .replace(/\s+/g, " ")
    .trim();
  const articles = (e.pages || []).map((p) => ({
    t: String((p.titles && p.titles.normalized) || p.title || "").replace(/_/g, " "),
    k: String((p.titles && p.titles.canonical) || p.title || ""),
  })).filter((a) => a.k && !/^\d{1,4}(\s\p{L}{1,5}\.?)?$/u.test(a.t)); // not the article of the year itself, such as 1990 or 1990 год
  if (!person && e.year != null) {
    // The article about the event itself: the one with its year in the title, else (in English) one named as events are,
    // such as "Siege of Edessa" or "Apollo 8". Else the first one the text names.
    let at = articles.findIndex((a) => new RegExp(`(^|\\D)${Math.abs(e.year)}(\\D|$)`).test(a.t));
    if (at < 0) at = articles.findIndex((a) => EVENT.test(a.t));
    if (at > 0) articles.unshift(articles.splice(at, 1)[0]);
  }
  return { y: e.year == null ? null : e.year, x: text, a: articles.slice(0, 5) };
}

async function fetchList(type) {
  let r;
  try {
    r = await http.get(`https://${lang}.wikipedia.org/api/rest_v1/feed/onthisday/${type}/${today.slice(5, 7)}/${today.slice(8)}`);
  } catch (e) {
    throw new Error(`Can't reach Wikipedia\n${(e && e.message) || e}`);
  }
  if (r.status === 429) throw new Error("Too many requests to Wikipedia\nTry again in a few minutes");
  if (r.status === 404) return [];
  if (!r.ok) throw new Error(`Wikipedia sent an error\nHTTP ${r.status}`);
  const person = type === "births" || type === "deaths";
  let sent;
  try {
    sent = JSON.parse(r.body)[type];
  } catch (e) {
    throw new Error("Wikipedia sent something other than its list\nTry again later");
  }
  const list = (sent || []).map((e) => entry(e, person)).filter((e) => e.x);
  // By year, the latest first. The top events keep the order they come in.
  return type === "selected" ? list : list.sort((a, b) => (b.y == null ? -99999 : b.y) - (a.y == null ? -99999 : a.y));
}

// Today's lists, with those of [types] that aren't there yet. Without internet, the last day there is, if it
// has them, marked as late.
async function load(types) {
  const old = read();
  const day = old && old.day === today ? old : { day: today };
  for (const type of types) {
    if (day[type]) continue;
    let list;
    try {
      list = await fetchList(type);
    } catch (e) {
      if (day !== old && old && types.every((t) => old[t])) return { ...old, late: true };
      throw e;
    }
    day[type] = list;
    store.set(KEY, JSON.stringify(day));
  }
  return day;
}

// The list the card shows: the one you chose, or all events in a language without top events.
async function first() {
  if (FIRST !== "selected") return load([FIRST]);
  const day = await load(["selected"]);
  if ((day.selected || []).length || day.late) return day;
  return load(["selected", "events"]);
}
const chosen = (day) => (FIRST !== "selected" ? day[FIRST] : (day.selected || []).length ? day.selected : day.events) || [];

// ---- an entry in words ----

const yearOf = (e) => (e.y == null ? "" : e.y < 0 ? `${-e.y} BC` : String(e.y));
const link = (a) => `https://${lang}.wikipedia.org/wiki/${encodeURIComponent(a.k)}`;
function cut(text, most) {
  if (text.length <= most) return text;
  const short = text.slice(0, most - 1);
  const space = short.lastIndexOf(" ");
  return `${(space > most * 0.6 ? short.slice(0, space) : short).replace(/[\s,;:]+$/, "")}…`;
}

// A row of a list. An event is what happened, with its year at the end; a person their name, with who they were under it.
function row(e, person) {
  const main = e.a[0];
  let title;
  let detail;
  if (person) {
    // "Name, who they were": the article's title says where a name with a comma of its own ends.
    const name = main ? main.t.replace(/\s*\([^)]*\)$/, "") : "";
    const at = name && e.x.startsWith(`${name},`) ? name.length : e.x.indexOf(",");
    title = at > 0 ? e.x.slice(0, at) : e.x;
    // Many languages write it small ("actrice française"). A name such as "iPhone" stays.
    detail = at > 0 ? e.x.slice(at + 1).trim().replace(/^\p{Ll}(?!\p{Ll}*\p{Lu})/u, (c) => c.toUpperCase()) : "";
  } else {
    title = e.x;
  }
  const r = { title: cut(title, 80) };
  if (detail) r.detail = cut(detail, 120);
  if (yearOf(e)) r.trailing = yearOf(e);
  if (main) r.tap = { url: link(main), label: "Open the article" };
  if (e.a.length > 1) r.menu = e.a.map((a) => ({ label: cut(a.t, 24), url: link(a) }));
  return r;
}

// ---- the card ----

// Which of the list a card shows: the one Another came to, or the first. Births start in the middle of the list, as the
// first ones are the youngest, of whom few are known for long.
const PICK = `pick${event && event.instance ? `.${event.instance}` : ""}`;
function picked(day, count) {
  const [d, n] = (store.get(PICK) || "").split("|");
  if (d === day.day && count) return (Number(n) || 0) % count;
  return FIRST === "births" ? Math.floor(count / 2) : 0;
}

function showCard(day) {
  const list = chosen(day);
  const e = list[picked(day, list.length)];
  if (!e) {
    widget.show({
      kind: "text", title: "On this day", text: `Wikipedia has no ${FIRST === "births" ? "births" : "events"} for ${dayName(day.day)}`,
      caption: `In the language ${lang}`, tap: { args: "open", page: "plugin", label: "Open the day" }, staleAfter: untilMidnight,
    });
    return;
  }
  const year = yearOf(e);
  const menu = [];
  if (list.length > 1) menu.push({ label: FIRST === "births" ? "Another person" : "Another event", args: "another" });
  if (e.a[0]) menu.push({ label: "Read the article", url: link(e.a[0]) });
  widget.show({
    kind: "text",
    title: FIRST === "births" ? "Born on this day" : "On this day",
    text: (year ? `${fmt.color("accent", year)}  ` : "") + cut(e.x, 480),
    caption: `${dayName(day.day)}, from Wikipedia`,
    tap: { args: "open", page: "plugin", label: "Open the day" },
    menu,
    staleAfter: day.late ? 1800 : untilMidnight,
  });
}

// ---- the page ----

const source = (day) => ({
  kind: "list",
  title: "Source",
  items: [{ title: "Wikipedia", detail: "CC BY-SA 4.0, long texts shortened", icon: "book", tap: { url: LICENSE, label: "Open the license" } }],
  ...(day.late ? { footer: "Can't reach Wikipedia: this is the last day kept" } : {}),
});

function showPage(day, type, part) {
  const list = day[type] || [];
  const views = TYPES.filter((t) => t !== "selected" || (day.selected || []).length)
    .map((t) => ({ label: t === "selected" ? "Top" : TITLES[t], args: word(t), on: t === type }));
  const spec = {
    title: "On this day",
    subtitle: `${dayName(day.day)}${type === "selected" ? "" : `, ${list.length} ${list.length === 1 ? TITLES[type].toLowerCase().slice(0, -1) : TITLES[type].toLowerCase()}`}`,
    cards: [],
    views,
    refresh: { args: word(type) },
    staleAfter: day.late ? 1800 : untilMidnight,
  };
  if (type === "selected") {
    // The first ones have room for their whole text, and the rest are rows. A page holds 8 cards.
    const whole = list.length > 7 ? 6 : 7;
    for (const e of list.slice(0, whole)) {
      const card = { kind: "text", text: cut(e.x, 1900) };
      if (yearOf(e)) card.title = yearOf(e);
      if (e.a[0]) {
        card.caption = cut(e.a[0].t, 60);
        card.tap = { url: link(e.a[0]), label: "Open the article" };
      }
      if (e.a.length > 1) card.menu = e.a.map((a) => ({ label: cut(a.t, 24), url: link(a) }));
      spec.cards.push(card);
    }
    if (list.length > whole) spec.cards.push({ kind: "list", title: "More", items: list.slice(whole, whole + PART).map((e) => row(e, false)) });
  } else {
    const parts = Math.max(1, Math.ceil(list.length / PART));
    const here = Math.min(Math.max(part, 1), parts);
    const years = (n) => {
      const some = list.slice((n - 1) * PART, n * PART).filter((e) => e.y != null);
      return some.length ? `${yearOf(some[0])} to ${yearOf(some[some.length - 1])}` : `Part ${n}`;
    };
    spec.cards.push({
      kind: "list",
      title: parts > 1 ? years(here) : TITLES[type],
      items: list.slice((here - 1) * PART, here * PART).map((e) => row(e, type !== "events")),
      empty: `Wikipedia has none for this day`,
    });
    if (here > 1) spec.previous = { label: years(here - 1), args: `${type} ${here - 1}` };
    if (here < parts) spec.next = { label: years(here + 1), args: `${type} ${here + 1}` };
    spec.refresh.args = `${type} ${here}`;
  }
  spec.cards.push(source(day));
  return page.show(spec);
}

// ---- the run ----

// On its timer it only fetches for a card: with none on the widgets page there is nothing to keep it for.
if (started === "every" && !allowed("widget")) return;

const act = words[0] || "";
if (act && !["open", "top", "events", "births", "deaths", "another"].includes(act)) {
  return log(fmt.color("muted", "Usage: onthisday [births|top|events|deaths]"));
}

if (started === "widget" || started === "every" || act === "another") {
  const day = await first();
  const count = chosen(day).length;
  if (act === "another" && count) store.set(PICK, `${day.day}|${(picked(day, count) + 1) % count}`);
  return showCard(day);
}

let type = act === "top" ? "selected" : TYPES.includes(act) ? act : FIRST;
// The top events too, which say whether this language has their tab. Without any, all events.
let day = await load(["selected", ...(type === "selected" ? [] : [type])]);
if (type === "selected" && !(day.selected || []).length && !day.late) day = await load(["selected", "events"]);
if (type === "selected" && !(day.selected || []).length) type = "events";
if (showPage(day, type, parseInt(words[1], 10) || 1)) return;

// Typed, or where no page opens: in the log.
const list = day[type] || [];
if (!list.length) return log(`Wikipedia has no ${TITLES[type].toLowerCase()} for ${dayName(day.day)}`, `Its language is ${lang}: plugin set onthisday lang en`);
const some = list.slice(0, 12);
log(fmt.bold(`On this day, ${dayName(day.day)}`), day.late ? "Can't reach Wikipedia: this is the last day kept" : undefined);
for (const e of some) {
  log(`${fmt.color("accent", yearOf(e))}  ${e.x}`, null, e.a[0] ? { url: link(e.a[0]), copy: e.x } : { copy: e.x });
}
log(fmt.color("muted", `${list.length > some.length ? `${list.length - some.length} more on its page: gui onthisday. ` : ""}From Wikipedia, CC BY-SA 4.0`), null, { url: LICENSE });
