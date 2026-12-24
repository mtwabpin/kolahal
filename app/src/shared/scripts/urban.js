// @title Urban Dictionary
// @icon dictionary
// @desc Slang from Urban Dictionary, written by anyone and sometimes crude: urban <term>
// @author Kolahal
// @version 1.5
// @command
// @usage <term>
// @tags dictionary, slang, words
// @requires 1.10.0
// @uses internet
// @connects api.urbandictionary.com
// @service Urban Dictionary
// @terms https://urbandictionary.help/tos/
// @content people
//
// Talks to: api.urbandictionary.com (Urban Dictionary's public API, no key).
// `urban no cap`: the term, its most liked definition with an example muted under it, then its
// votes, who wrote it and which definition it is of how many ("1 of 10"). Tap a line to open the
// definition on Urban Dictionary. Next definition, a link under it, shows the next most liked one: it
// runs this plugin again as `urban --next 2 no cap` (a link button, from Kolahal 1.10.0).

// A failure: what didn't work, in the theme's bad colour, and why under it.
const fail = (what, why) => log(fmt.color("bad", what), why);

// Urban Dictionary marks links to other entries as [word]: keep the words, drop the brackets.
const clean = (s) => (s || "").replace(/\r\n?/g, "\n").replace(/\[([^\]]*)\]/g, "$1").trim();
// 1204 → "1,204".
const count = (n) => String(Math.max(0, Math.floor(Number(n) || 0))).replace(/\B(?=(\d{3})+(?!\d))/g, ",");

// `--next <n>` before the term: the n-th most liked definition, which Next definition asks for.
let line = (argline || "").trim().replace(/\s+/g, " ");
let place = 1;
const next = /^--next (\d{1,2}) (.+)$/.exec(line);
if (next) {
  place = Math.max(1, Number(next[1]));
  line = next[2];
}
const term = line;
if (!term) return log(fmt.color("muted", "Usage: urban <term>"));
if (term.length > 100) return fail("No definition", "The term is too long: at most 100 characters");

// The last term's definitions are kept, so Next definition goes on in the same list without asking again.
let list;
if (next) {
  try {
    const last = JSON.parse(store.get("last") || "null");
    if (last && last.term === term) list = last.list;
  } catch (e) {
    // Unreadable: ask again.
  }
}
if (!list) {
  let r;
  try {
    r = await http.get(`https://api.urbandictionary.com/v0/define?term=${encodeURIComponent(term)}`);
  } catch (e) {
    return fail("No definition", `Network error: ${e.message || e}`);
  }
  if (!r.ok) return fail("No definition", `Urban Dictionary answered HTTP ${r.status}`);
  try {
    list = JSON.parse(r.body).list;
  } catch (e) {
    return fail("No definition", "Urban Dictionary sent something unexpected");
  }
  if (Array.isArray(list) && list.length > 0) store.set("last", JSON.stringify({ term, list }));
}
if (!Array.isArray(list) || list.length === 0) return log(fmt.color("muted", `No Urban Dictionary entry for '${term}'`));

// Most liked first; on a tie, the one Urban Dictionary lists first.
const liked = list
  .map((d, i) => ({ d, i }))
  .sort((a, b) => (Number(b.d.thumbs_up) || 0) - (Number(a.d.thumbs_up) || 0) || a.i - b.i)
  .map((x) => x.d);
if (place > liked.length) {
  return log(fmt.color("muted", `No more definitions of '${term}'`), `Urban Dictionary gave ${liked.length}`);
}
const shown = liked[place - 1];
const headword = clean(shown.word) || term;
const url = shown.permalink || `https://www.urbandictionary.com/define.php?term=${encodeURIComponent(term)}`;
const definition = clean(shown.definition);
const example = clean(shown.example);

// The next most liked one, while there is one: a link under the last line, which then always says
// which one this is ("2 of 10").
const more = place < liked.length ? { actions: [{ label: "Next definition", args: `--next ${place + 1} ${term}`, style: "link" }] } : {};

log(fmt.bold(headword), null, { url, copy: headword });
// Votes, when it has any, then who wrote it and when, then which one it is:
// "1,204 up · 98 down · by someone, 2018 · 2 of 10".
const up = Number(shown.thumbs_up) || 0;
const down = Number(shown.thumbs_down) || 0;
const year = /^\d{4}/.test(shown.written_on || "") ? shown.written_on.slice(0, 4) : "";
const author = (shown.author || "").trim();
const parts = [];
if (up > 0 || down > 0) parts.push(`${count(up)} up · ${count(down)} down`);
if (author) parts.push(`by ${author}` + (year ? `, ${year}` : ""));
if (liked.length > 1) parts.push(`${place} of ${liked.length}`);
// A small space above the definition (gap, from Kolahal 0.5.0).
log(definition, example ? `“${example}”` : null, { url, copy: definition, gap: true });
if (parts.length > 0) log(fmt.color("muted", parts.join(" · ")), null, { url, ...more });
