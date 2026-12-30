// @title Wiktionary
// @icon dictionary
// @desc A word's pronunciation and meanings from Wiktionary, in any language: wiktionary <word>
// @author Kolahal
// @version 1.4
// @command
// @usage <word>
// @tags dictionary, define, words, languages
// @option lang English The language to show, as Wiktionary names it (English, German, Hindi…), or all
// @requires 0.4.7
// @uses internet
// @connects en.wiktionary.org
// @service Wiktionary
// @terms https://foundation.wikimedia.org/wiki/Policy:Terms_of_Use
// @content people
//
// Talks to: en.wiktionary.org (Wikimedia's APIs, no key).
// `wiktionary serendipity`: the word, how it sounds and its language, then one line per meaning with
// its part of speech first and an example muted under it. Tap a line to open the entry on Wiktionary.
// A word with no entry in your language (`wiktionary Hund`) shows the languages that have one.

const MAX_LANGS = 3; // languages shown when yours has no entry, or with lang set to all
const PER_POS = 3; // meanings per part of speech
const MAX_DEFS = 8; // meanings per language

// A quoted example, without doubling quotes it already has.
const quote = (t) => (/^["“]/.test(t) ? t : `“${t}”`);

// A failure: what didn't work, in the theme's bad colour, and why under it.
const fail = (what, why) => log(fmt.color("bad", what), why);

// A phone's keyboard may type ’ for ': Wiktionary has "don't" by the plain one.
const word = (argline || "").trim().replace(/[‘’]/g, "'");
if (!word) return log(fmt.color("muted", "Usage: wiktionary <word>"));
if (word.length > 60) return fail("No entry", "That's too long for a word");
const lang = (options.lang || "").trim() || "English";

// The letter of a number, above 65,535 too; nothing for a number that is none.
const letter = (n) => (n > 0 && n <= 0x10ffff ? String.fromCodePoint(n) : "");

// Wiktionary sends meanings as HTML: keep the text, decode the few entities it uses.
// A meaning's sub-meanings come nested in it as a list, often left open; they follow as meanings
// of their own.
function text(html) {
  return (html || "")
    // Some meanings carry the page's style sheet, which is no text.
    .replace(/<style[\s>][\s\S]*?<\/style>/gi, "")
    .replace(/<(ol|ul|dl)[\s>][\s\S]*/, "")
    .replace(/<[^>]*>/g, "")
    .replace(/&#(\d{1,7});/g, (_, n) => letter(parseInt(n, 10)))
    .replace(/&#x([\da-f]{1,6});/gi, (_, n) => letter(parseInt(n, 16)))
    .replace(/&quot;/g, '"')
    .replace(/&#39;|&apos;/g, "'")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/&nbsp;/g, " ")
    .replace(/&amp;/g, "&")
    .replace(/\s+/g, " ")
    .trim();
}

// Every entry for a title, or null when Wiktionary has none.
async function lookup(title) {
  const r = await http.get(`https://en.wiktionary.org/api/rest_v1/page/definition/${encodeURIComponent(title)}`);
  if (r.status === 404) return null;
  if (!r.ok) throw new Error(`Wiktionary answered HTTP ${r.status}`);
  const data = JSON.parse(r.body);
  // The answer groups entries by language code; "other" holds the languages without one, and
  // goes last so that German comes before Alemannic German.
  const codes = Object.keys(data).sort((a, b) => (a === "other") - (b === "other"));
  const entries = codes.flatMap((c) => data[c]).filter((e) => e && e.language);
  return entries.length ? entries : null;
}

// How a word sounds in a language, such as "/ˌsɛɹ.ənˈdɪp.ɪ.ti/": the first one its entry gives, one
// between slashes before a closer one in brackets. "" when the entry has none, or Wiktionary doesn't
// answer: the meanings show without it.
async function parse(title, what) {
  const r = await http.get(`https://en.wiktionary.org/w/api.php?action=parse&page=${encodeURIComponent(title)}&${what}&format=json&formatversion=2`);
  return r.ok ? JSON.parse(r.body).parse : null;
}
let sections;
async function sound(title, language) {
  try {
    if (!sections) sections = (await parse(title, "prop=sections"))?.sections || [];
    // The entry's headings run from its language's, a top one, to the next top one.
    const start = sections.findIndex((s) => s.level === "2" && text(s.line) === language);
    if (start < 0) return "";
    const rest = sections.slice(start + 1);
    const end = rest.findIndex((s) => s.level === "2");
    const part = (end < 0 ? rest : rest.slice(0, end)).find((s) => /^Pronunciation/.test(text(s.line)));
    if (!part) return "";
    const html = (await parse(title, `prop=text&section=${encodeURIComponent(part.index)}`))?.text || "";
    const all = [...html.matchAll(/<span class="IPA[^"]*"[^>]*>([\s\S]*?)<\/span>/g)].map((m) => text(m[1]));
    return all.find((t) => /^\/.+\/$/.test(t)) || all.find((t) => /^\[.+\]$/.test(t)) || "";
  } catch (e) {
    return "";
  }
}

let title = word;
let entries;
try {
  entries = await lookup(word);
  // "Serendipity" has no entry of its own, "serendipity" does.
  if (!entries && word.toLowerCase() !== word) {
    title = word.toLowerCase();
    entries = await lookup(title);
  }
} catch (e) {
  return fail("No entry", e instanceof SyntaxError ? "Wiktionary sent something unexpected" : `${e.message || e}`);
}
if (!entries) return log(fmt.color("muted", `Wiktionary has no entry for '${word}'`));

// The entries of each language, in the order Wiktionary lists them.
const byLang = new Map();
for (const e of entries) {
  if (!byLang.has(e.language)) byLang.set(e.language, []);
  byLang.get(e.language).push(e);
}

let langs;
if (lang.toLowerCase() === "all") {
  langs = [...byLang.keys()].slice(0, MAX_LANGS);
} else {
  const mine = [...byLang.keys()].find((l) => l.toLowerCase() === lang.toLowerCase());
  if (mine) {
    langs = [mine];
  } else {
    langs = [...byLang.keys()].slice(0, MAX_LANGS);
    log(fmt.color("muted", `No ${lang} entry for '${title}'. Other languages:`));
  }
}

for (const language of langs) {
  const url = `https://en.wiktionary.org/wiki/${encodeURIComponent(title)}#${encodeURIComponent(language.replace(/ /g, "_"))}`;
  const ipa = await sound(title, language);
  log(`${fmt.bold(title)}  ${fmt.color("muted", ipa ? `${ipa}  ${language}` : language)}`, null, { url, copy: title });

  let shown = 0;
  for (const entry of byLang.get(language)) {
    const pos = (entry.partOfSpeech || "").toLowerCase();
    let inPos = 0;
    for (const d of entry.definitions || []) {
      if (shown >= MAX_DEFS || inPos >= PER_POS) break;
      const meaning = text(d.definition);
      if (!meaning) continue;
      // The examples of a meaning with sub-meanings are theirs: they show with them.
      const nested = /<(ol|ul|dl)[\s>]/.test(d.definition || "");
      const ex = d.parsedExamples && d.parsedExamples[0];
      let example = null;
      if (nested) example = null;
      else if (ex) example = quote(text(ex.example)) + (ex.translation ? ` (${text(ex.translation)})` : "");
      else if (d.examples && d.examples[0]) example = quote(text(d.examples[0]));
      // A small space above each meaning (gap, from Kolahal 0.5.0; older ones ignore it) keeps it
      // apart from the example above it.
      log(`${fmt.color("accent", pos)}  ${meaning}`, example, { url, copy: meaning, gap: true });
      shown++;
      inPos++;
    }
  }
}

// The rest, when there's more than fits: tap to see them all.
if (langs.length < byLang.size) {
  const more = byLang.size - langs.length;
  const url = `https://en.wiktionary.org/wiki/${encodeURIComponent(title)}`;
  log(fmt.color("muted", `${more} more ${more === 1 ? "language" : "languages"} on Wiktionary`), null, { url, gap: true });
}
