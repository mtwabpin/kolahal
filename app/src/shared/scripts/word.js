// @title Word of the day
// @icon match_case
// @desc The word of the day from Wiktionary, with its meanings and an example: English, or the German word of the week
// @author Kolahal
// @version 1.0
// @command
// @usage
// @widget text 4x2
// @page day
// @every 1d
// @tags dictionary, words, language, daily
// @requires 1.16.0
// @option language English|German The dictionary's language: English has a word for each day, German one for each week
// @uses internet
// @connects *.wiktionary.org
// @service Wiktionary
// @terms https://foundation.wikimedia.org/wiki/Policy:Terms_of_Use
// @content people
//
// Talks to: en.wiktionary.org or de.wiktionary.org (Wikimedia's API, no key). English and German are the two that offer
// their word to programs. It is asked for once a day, in two requests, and kept, so it is there without internet too.
//
// The card shows the word, its first meaning and an example. A tap opens the page with all its meanings, and there
// the arrows go to the days before. Open on Wiktionary is on the page and in the card's menu (a long-press).
//
// The texts are by Wiktionary's contributors, under CC BY-SA 4.0 (https://creativecommons.org/licenses/by-sa/4.0/). The
// page says so and links it.

const LICENSE = "https://creativecommons.org/licenses/by-sa/4.0/";
const german = options.language === "German";
const HOST = german ? "https://de.wiktionary.org" : "https://en.wiktionary.org";
const TITLE = german ? "Word of the week" : "Word of the day";
const DAYS_BACK = 30; // how far the arrows go
const MONTHS = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"];
// How the word of the day shortens a part of speech.
const PARTS = {
  n: "noun", v: "verb", adj: "adjective", adv: "adverb", "proper n": "proper noun", interj: "interjection", prep: "preposition",
  conj: "conjunction", pron: "pronoun", num: "numeral", det: "determiner", "prep phr": "prepositional phrase", "n pl": "plural noun",
};

const started = event && event.name;
const words = (argline || "").trim().split(/\s+/).filter(Boolean);
const now = new Date();
const pad = (n) => String(n).padStart(2, "0");
const iso = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
const dateOf = (day) => new Date(Number(day.slice(0, 4)), Number(day.slice(5, 7)) - 1, Number(day.slice(8)), 12);
const today = iso(now);
const untilMidnight = Math.max(60, Math.ceil((new Date(now.getFullYear(), now.getMonth(), now.getDate() + 1).getTime() - now.getTime()) / 1000) + 60);

// ---- from HTML to text ----

const decode = (t) => t
  .replace(/&#x([0-9a-f]+);/gi, (_, n) => String.fromCodePoint(parseInt(n, 16)))
  .replace(/&#(\d+);/g, (_, n) => String.fromCodePoint(Number(n)))
  .replace(/&quot;/g, '"').replace(/&apos;/g, "'").replace(/&lt;/g, "<").replace(/&gt;/g, ">")
  .replace(/&nbsp;/g, " ").replace(/&amp;/g, "&");
const plain = (html) => decode(String(html || "")
  .replace(/<(style|sup|audio|video)\b[\s\S]*?<\/\1>/g, "")
  .replace(/<[^>]*>/g, ""))
  .replace(/\s+/g, " ")
  .replace(/\s*\[(?:\.\.\.|…)\]/g, " …")
  .trim();
const capital = (t) => t.charAt(0).toUpperCase() + t.slice(1);
function cut(text, most) {
  if (text.length <= most) return text;
  const short = text.slice(0, most - 1);
  const space = short.lastIndexOf(" ");
  return `${(space > most * 0.6 ? short.slice(0, space) : short).replace(/[\s,;:]+$/, "")}…`;
}

// ---- the word ----

// Whether this run is for a day before today: its word stays as it is, so the answers can be used again for a while.
const past = !german && /^\d{4}-\d\d-\d\d$/.test(words[1] || "") && words[1] < today;

async function get(path, missing) {
  let r;
  try {
    r = past ? await http.cached(HOST + path, 86400) : await http.get(HOST + path);
  } catch (e) {
    throw new Error(`Can't reach Wiktionary\n${(e && e.message) || e}`);
  }
  if (r.status === 404 && missing) return null;
  if (r.status === 429) throw new Error("Too many requests to Wiktionary\nTry again in a few minutes");
  if (!r.ok) throw new Error(`Wiktionary sent an error\nHTTP ${r.status}`);
  return r.body;
}
const rendered = async (title) => {
  const body = await get(`/w/api.php?action=parse&prop=text&disablelimitreport=1&redirects=1&format=json&formatversion=2&page=${encodeURIComponent(title)}`);
  let d;
  try {
    d = JSON.parse(body);
  } catch (e) {
    throw new Error("Wiktionary sent something other than its word\nTry again later");
  }
  return d && d.parse ? d.parse.text : null;
};
const quote = (t) => (/^["“„‘'«]/.test(t) ? t : `“${t}”`);

// The English word of [day]: its box on Wiktionary has the word, a group of meanings for each part of speech, and
// often a line on why it is that day's.
async function english(day) {
  const d = dateOf(day);
  const html = await rendered(`Wiktionary:Word of the day/${d.getFullYear()}/${MONTHS[d.getMonth()]} ${d.getDate()}`);
  const head = html && html.match(/<a href="\/wiki\/([^"#]+)[^"]*"[^>]*>\s*<span id="WOTD-rss-title">([\s\S]*?)<\/span>\s*<\/a>\s*<\/b>\s*(?:<i>([\s\S]*?)<\/i>)?/);
  const from = html ? html.indexOf('id="WOTD-rss-description">') : -1;
  if (!head || from < 0) throw new Error(`Wiktionary has no word for ${day === today ? "today" : fmt.day(d.getTime() / 1000)}`);
  const body = html.slice(from + 26, html.indexOf("</td>", from));
  const w = { day, page: decode(decodeURIComponent(head[1])).replace(/_/g, " "), word: plain(head[2]), groups: [], example: "", note: "" };
  let part = plain(head[3]);
  // The meanings under one part of speech. One with meanings of its own under it may be a label alone, such as
  // "(law)": the label goes before the first of them.
  let group = null;
  let label = "";
  for (const m of body.matchAll(/<p><b>[\s\S]*?<\/b>\s*<i>([\s\S]*?)<\/i>\s*<\/p>|<li[^>]*>([\s\S]*?)(?=<li|<ol|<\/ol>|<\/li>)/g)) {
    if (m[2] == null) {
      part = plain(m[1]);
      group = null;
      continue;
    }
    const text = plain(m[2]);
    if (/^\([^()]*\)$/.test(text)) label = `${text} `;
    else if (text) {
      if (!group) w.groups.push((group = { part: PARTS[part] || part, items: [] }));
      group.items.push(label + text);
      label = "";
    }
  }
  if (!w.groups.length) {
    const only = plain(body);
    if (!only) throw new Error("Wiktionary's word of the day has no meaning");
    w.groups.push({ part: PARTS[part] || part, items: [only] });
  } else {
    w.note = plain(body.slice(body.lastIndexOf("</ol>") + 5));
  }
  // The example comes from the word's own entry. Without one, the word is shown all the same.
  try {
    const entry = await get(`/api/rest_v1/page/definition/${encodeURIComponent(w.page)}`, true);
    const entries = (entry && JSON.parse(entry).en) || [];
    const same = entries.filter((e) => (e.partOfSpeech || "").toLowerCase() === w.groups[0].part);
    for (const e of [...same, ...entries]) {
      for (const def of e.definitions || []) {
        const ex = plain((def.parsedExamples && def.parsedExamples[0] && def.parsedExamples[0].example) || (def.examples && def.examples[0]) || "");
        if (ex && !w.example) w.example = quote(ex);
      }
    }
  } catch (e) {
    w.example = "";
  }
  return w;
}

// The German word of the week: its feed names it, and its entry has the meanings and the examples.
async function weekly(day) {
  const feed = await get("/w/api.php?action=featuredfeed&feed=wotd&feedformat=atom");
  const summary = decode((feed.split("<entry>").pop().match(/<summary[^>]*>([\s\S]*?)<\/summary>/) || [])[1] || "");
  const head = summary.match(/Wort:\s*<big>\s*<a href="\/wiki\/([^"#]+)[^"]*"[^>]*>([\s\S]*?)<\/a>/);
  if (!head) throw new Error("Wiktionary has no word for this week");
  const w = { day, page: decode(decodeURIComponent(head[1])).replace(/_/g, " "), word: plain(head[2]), groups: [], example: "", note: "" };
  const part = plain((summary.match(/Wortart:\s*<\/td>\s*<td[^>]*>([\s\S]*?)<\/td>/) || [])[1]);
  const html = (await rendered(w.page)) || "";
  // A section is its name in a paragraph, then a list whose entries start with the number of the meaning.
  const section = (name) => {
    const m = html.match(new RegExp(`>${name}:</p>\\s*<dl>([\\s\\S]*?)</dl>\\s*(?=<p|<h|<div|$)`));
    return m ? m[1].split(/<dd[^>]*>/).map(plain).filter(Boolean) : [];
  };
  const items = section("Bedeutungen").map((t) => t.replace(/^\[[^\]]*\]\s*/, "")).filter(Boolean);
  if (!items.length) throw new Error(`Wiktionary has no meaning for ${w.word}`);
  w.groups.push({ part, items });
  const example = (section("Beispiele")[0] || "").replace(/^\[[^\]]*\]\s*/, "");
  if (example) w.example = quote(example);
  return w;
}

// ---- kept for the day ----

const KEY = german ? "word.de" : "word.en";
function kept() {
  try {
    return JSON.parse(store.get(KEY) || "null");
  } catch (e) {
    return null;
  }
}

// Today's word: the one kept, or a new one. Without internet, the last one there is, marked as late.
async function load() {
  const old = kept();
  if (old && old.day === today) return old;
  try {
    const w = german ? await weekly(today) : await english(today);
    store.set(KEY, JSON.stringify(w));
    return w;
  } catch (e) {
    if (old) return { ...old, late: true };
    throw e;
  }
}

const link = (w) => `${HOST}/wiki/${encodeURIComponent(w.page.replace(/ /g, "_"))}`;

function showCard(w) {
  const g = w.groups[0];
  const lines = [`${fmt.color("accent", w.word)}${g.part ? `  ${fmt.color("muted", g.part)}` : ""}`, cut(capital(g.items[0]), 240)];
  if (w.example) lines.push(fmt.italic(cut(w.example, 160)));
  widget.show({
    kind: "text",
    title: TITLE,
    text: lines.join("\n"),
    caption: "From Wiktionary",
    tap: { args: "day", page: "plugin", label: "Open the word" },
    menu: [{ label: "Open on Wiktionary", url: link(w) }],
    staleAfter: w.late ? 1800 : untilMidnight,
  });
}

function showPage(w) {
  const cards = w.groups.slice(0, 4).map((g) => ({
    kind: "text",
    title: cut(g.part ? capital(g.part) : "Meaning", 40),
    text: cut(g.items.length > 1 ? g.items.map((t, i) => `${i + 1}. ${capital(t)}`).join("\n") : capital(g.items[0]), 1900),
  }));
  if (w.example) cards.push({ kind: "text", title: "Example", text: cut(w.example, 1900) });
  if (w.note) cards.push({ kind: "text", title: "Note", text: cut(w.note, 1900) });
  cards.push({
    kind: "list",
    title: "Source",
    items: [
      { title: "Open on Wiktionary", icon: "open_in_new", tap: { url: link(w) } },
      { title: "License", icon: "info", detail: "CC BY-SA 4.0", tap: { url: LICENSE } },
    ],
    ...(w.late ? { footer: "Can't reach Wiktionary: this is the last word kept" } : {}),
  });
  const at = dateOf(w.day);
  const spec = {
    title: cut(w.word, 50),
    subtitle: german ? "This week" : fmt.day(at.getTime() / 1000), // the app puts the plugin's name before it
    cards,
    refresh: { args: w.day === today || w.late ? "day" : `day ${w.day}` },
    staleAfter: w.late ? 1800 : w.day === today ? untilMidnight : 604800,
  };
  if (!german) {
    // The days before, each asked for when the page goes there.
    const turn = (by) => {
      const d = new Date(at.getFullYear(), at.getMonth(), at.getDate() + by, 12);
      const day = iso(d);
      return { label: fmt.day(d.getTime() / 1000), args: day === today ? "day" : `day ${day}` };
    };
    if ((now.getTime() - at.getTime()) / 86400000 < DAYS_BACK) spec.previous = turn(-1);
    if (w.day < today) spec.next = turn(1);
  }
  return page.show(spec);
}

// ---- the run ----

// On its timer it only fetches for a card: with none on the widgets page there is nothing to keep it for.
if (started === "every" && !allowed("widget")) return;

if (words.length && words[0] !== "day") return log(fmt.color("muted", "Usage: word"), "To look a word up: wiktionary, from Get plugins");

// Another day, from the page's arrows.
if (past) {
  const w = await english(words[1]);
  if (showPage(w)) return;
}

const w = await load();
showCard(w);
if (started === "widget" || started === "every") return;
if (words.length && showPage(w)) return;

// Typed, or where no page opens: in the log.
log(`${fmt.bold(w.word)}  ${fmt.color("muted", TITLE)}`, w.late ? "Can't reach Wiktionary: this is the last word kept" : undefined, { url: link(w), copy: w.word });
for (const g of w.groups.slice(0, 4)) {
  for (const t of g.items.slice(0, 5)) log(`${g.part ? `${fmt.color("accent", g.part)}  ` : ""}${t}`, null, { url: link(w), copy: t });
}
if (w.example) log(fmt.italic(w.example), null, { url: link(w), gap: true });
log(fmt.color("muted", "From Wiktionary, CC BY-SA 4.0"), null, { url: LICENSE, gap: true });
