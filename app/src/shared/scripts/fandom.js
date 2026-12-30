// fandom.js — summary of an article from a Fandom wiki (the wiki's own API, no key).
// @command
// @desc Fandom wiki summary: fandom [<wiki>] <topic> (no topic: a random article); gui fandom opens a page to read whole articles
// @usage [<wiki>] [<topic>]
// @title Fandom
// @icon book
// @author Kolahal
// @version 1.4
// @requires 1.24.0
// @page
// @tags wiki, books, films, games
// @option wikis "dune, three-body-problem" The wikis you read, by the first part of their address (dune in dune.fandom.com). The first one is used when you name none. The plugin's page adds more
// @option facts 6 How many facts from the article's info box to show, 0 for none
// @option pictures on|off The article's picture under its title; off saves data
// @uses internet
// @connects *.fandom.com static.wikia.nocookie.net
// @service Fandom
// @terms https://www.fandom.com/terms-of-use
// @content people
//
// Usage:
//   fandom arrakis          from the first wiki in the option wikis
//   fandom three luo ji     from another one of them; the start of its name is enough
//   fandom starwars: yoda   from any wiki, with a colon after its name
//   fandom                  a random article
//   gui fandom              the page: what you read lately, Search, Random and Add wiki
//   gui fandom arrakis      that article's page (a wiki's name goes before it, as above)
//   gui fandom three        that wiki's page
//
// The summary is the article's opening text. When that is very short, its first section follows.
// The article's picture shows under its title; tap the title to open the article.
//
// An article's page has its whole opening text, the info box's facts, its sections and related articles; a section
// opens over it. Tables and pictures inside a section are left out: the page says where a table was, or that a part has
// only pictures.
// Add wiki takes a wiki's name, its address or a link to one of its articles. Long-press a wiki under Your wikis to remove
// it, also one from the option. The commands use the same wikis. Changing the option brings back those it names.
// Long-press an article under Read lately to remove it, or all of that wiki's.
//
// An article is one request, and one more for its picture. Its text is kept for a day, so its sections need none, and
// the last 20 articles open without internet too.
//
// The text on Fandom's wikis is CC BY-SA. A picture has its own license, on its page in the wiki.

const MAX_CHARS = 700;
const SHORT = 250; // an opening shorter than this gets the first section after it
const MAX_FACT = 90;

// Whether this run fills the page: a tap on it does, and gui fandom, which is found out further down.
let paging = Boolean(event) && event.name === "page";

// A failure: what didn't work, in the theme's bad colour, and why under it.
const fail = (what, why) => log(fmt.color("bad", what), why);
const cut = (t, max) => (t.length > max ? t.slice(0, max).replace(/[\s,;]+\S*$/, "") + "…" : t);
// What the store has under [key], or [none].
const load = (key, none) => {
  try {
    return JSON.parse(store.get(key)) || none;
  } catch (e) {
    return none;
  }
};

// ---- Which wiki, and which topic ----

const WIKI = /^[a-z0-9][a-z0-9-]*$/;
const listed = (options.wikis || "").toLowerCase().split(/[\s,]+/).filter(Boolean);

// The option's wikis, with those added on the page and without those removed there. Once the option is changed,
// it says what it has: the ones removed before come back.
function changes() {
  const c = load("wikis", { added: [], removed: [] });
  return c.option === (options.wikis || "") ? c : { added: c.added, removed: [], option: options.wikis || "" };
}
function wikis() {
  const c = changes();
  return [...new Set([...listed, ...c.added])].filter((w) => !c.removed.includes(w));
}

// The wiki and the topic in what was typed. named: it says which wiki. Without any wiki left, wiki is "".
function which(typed) {
  const mine = wikis();
  const named = /^([a-z0-9][a-z0-9-]*)\s*:\s*/i.exec(typed);
  if (named) return { wiki: named[1].toLowerCase(), topic: typed.slice(named[0].length).trim(), named: true };
  const first = typed.split(/\s+/)[0].toLowerCase();
  const found = mine.find((w) => w === first) || (first.length >= 3 && mine.find((w) => w.startsWith(first)));
  if (found) return { wiki: found, topic: typed.slice(first.length).trim(), named: true };
  return { wiki: mine[0] || (changes().removed.length ? "" : "dune"), topic: typed, named: false };
}

const line = (argline || "").trim();
let { wiki, topic } = which(line);
const address = () => `https://${wiki}.fandom.com`;
const link = (title) => `${address()}/wiki/${encodeURIComponent(title.replace(/ /g, "_"))}`;

async function api(params) {
  const query = Object.entries({ ...params, format: "json", formatversion: 2 })
    .map(([k, v]) => `${k}=${encodeURIComponent(v)}`)
    .join("&");
  let r;
  try {
    r = await http.get(`${address()}/api.php?${query}`);
  } catch (e) {
    throw paging ? new Error(`Can't reach ${wiki}.fandom.com\n${(e && e.message) || e}`) : e;
  }
  if (r.status === 404) throw noWiki(`Fandom has no wiki named '${wiki}'`);
  if (r.status === 403) throw new Error("Fandom refused the request (HTTP 403)");
  if (!r.ok) throw new Error(`Fandom answered HTTP ${r.status}`);
  try {
    return JSON.parse(r.body);
  } catch (e) {
    throw noWiki("Fandom sent a web page instead of data");
  }
}
// An error that a wiki that doesn't exist gives.
const noWiki = (message) => Object.assign(new Error(message), { noWiki: true });

// ---- From the article's HTML to text ----

const letter = (n) => (n > 0 && n <= 0x10ffff ? String.fromCodePoint(n) : "");

function decode(t) {
  return t
    .replace(/&#(\d{1,7});/g, (_, n) => letter(parseInt(n, 10)))
    .replace(/&#x([\da-f]{1,6});/gi, (_, n) => letter(parseInt(n, 16)))
    .replace(/&quot;/g, '"')
    .replace(/&apos;/g, "'")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/&nbsp;/g, " ")
    .replace(/&amp;/g, "&");
}

function text(html) {
  return decode(html.replace(/<[^>]*>/g, ""))
    .replace(/\s+/g, " ")
    .replace(/ ([,.;:)])/g, "$1")
    .trim();
}

// The HTML without its <tag> parts, the ones inside each other too. put: what goes in a part's place, by its first tag.
// One that never ends takes the rest with it in the summary; on the page only the tag goes.
function without(html, tag, put) {
  const marks = new RegExp(`<(/?)${tag}\\b[^>]*>`, "gi");
  let out = "";
  let depth = 0;
  let from = 0;
  let opened = 0;
  for (let m; (m = marks.exec(html)); ) {
    if (!m[1]) {
      if (depth === 0) {
        out += html.slice(from, m.index) + (put ? put(m[0]) : "");
        opened = marks.lastIndex;
      }
      depth++;
    } else if (depth > 0) {
      depth--;
      if (depth === 0) from = marks.lastIndex;
    }
  }
  return depth === 0 ? out + html.slice(from) : out + (paging ? html.slice(opened) : "");
}

// The paragraphs of a page's HTML: no info box, notices, quotes, pictures or footnote numbers.
function paragraphs(html) {
  const plain = ["aside", "table", "figure", "blockquote", "style", "script", "sup"].reduce((h, tag) => without(h, tag), html);
  const all = [...plain.matchAll(/<p\b[^>]*>([\s\S]*?)<\/p>/gi)].map((m) => text(m[1]))
    .filter((t) => t.length > 1 && !/^(This article is about|For other uses)\b/i.test(t));
  // Short lines before the text are the wiki's own notices, such as "This page was made a Featured Article".
  const start = all.findIndex((t) => t.length >= 60);
  return start > 0 ? all.slice(start) : all;
}

// The info box's facts: [label, value], several values with commas between them.
function facts(html) {
  const found = [];
  const box = /<aside\b[\s\S]*?<\/aside>/i.exec(html);
  if (!box) return found;
  const rows = /pi-data-label[^>]*>([\s\S]*?)<\/h3>\s*<div[^>]*pi-data-value[^>]*>([\s\S]*?)<\/div>/gi;
  for (const m of box[0].matchAll(rows)) {
    const value = without(without(m[2], "sup"), "style")
      .replace(/<br\b[^>]*>|<\/?(li|p)\b[^>]*>|\n/gi, "\n")
      .split("\n")
      .map(text)
      .filter(Boolean)
      .join(", ")
      .replace(/([,;:]),/g, "$1");
    const label = text(m[1]).replace(/:$/, "");
    if (label && value) found.push([label, cut(value, MAX_FACT)]);
  }
  return found;
}

// ---- The article ----

// The best title for a topic: one that starts with it, else the first that mentions it.
async function find(query) {
  const titles = (await api({ action: "opensearch", search: query, limit: 5, namespace: 0 }))[1] || [];
  const same = titles.find((t) => t.toLowerCase() === query.toLowerCase());
  if (same || titles.length) return same || titles[0];
  const found = await api({ action: "query", list: "search", srsearch: query, srlimit: 1, srnamespace: 0 });
  const first = ((found.query || {}).search || [])[0];
  return first ? first.title : null;
}

// The page asks for the wiki's own name along with a query, which costs no request more.
const named = () => (paging ? { meta: "siteinfo", siprop: "general" } : {});

async function random() {
  const found = await api({ action: "query", list: "random", rnnamespace: 0, rnlimit: 1, ...named() });
  learn(found);
  const first = ((found.query || {}).random || [])[0];
  return first ? first.title : null;
}

// A page's section as HTML with its title; 0 is what comes before the first heading.
async function section(title, number) {
  const r = await api({
    action: "parse", page: title, prop: "text", section: number, redirects: 1, disableeditsection: 1, disabletoc: 1,
  });
  return r.parse || null;
}

// The article's main picture, about as wide as the log, or null. An article is fine without one.
async function picture(title) {
  if (options.pictures === "off") return null;
  try {
    const r = await api({
      action: "query", prop: "pageimages", piprop: "thumbnail", pithumbsize: 960, titles: title, redirects: 1, ...named(),
    });
    learn(r);
    const first = ((r.query || {}).pages || [])[0];
    return (first && first.thumbnail && first.thumbnail.source) || null;
  } catch (e) {
    return paging ? undefined : null;
  }
}

// ---- An article for the page: its whole text, by section ----

const DAY = 86400000;
const KEEP = 20; // articles kept in the store, and rows under Read lately
const ENOUGH = 14000; // the most text a section keeps: about what a page of 7 cards holds
const TABLE = "\u0001"; // in the place of a table

// Pages of the wiki that aren't articles.
const OTHER = new RegExp("^(File|Image|Media|Category|Special|User|User blog|Blog|Template|Help|Forum|Thread|Board|Message Wall|"
  + "MediaWiki|Module|Map|Project|Property|([^:]* )?talk|[^:]* wiki):\\S", "i");

// The articles of this wiki that a piece of HTML links to.
function linksIn(html) {
  const found = [];
  for (const m of html.matchAll(/<a\b([^>]*)>/gi)) {
    if (/\bclass\s*=\s*["'][^"']*\b(new|image|external)\b/i.test(m[1])) continue;
    const href = /\bhref\s*=\s*(?:"([^"]*)"|'([^']*)')/i.exec(m[1]);
    if (!href) continue;
    const path = decode(href[1] || href[2] || "").replace(/^https?:/i, "").replace(`//${wiki}.fandom.com`, "");
    const to = /^\/wiki\/([^?#]+)(#.*)?$/.exec(path);
    if (!to) continue;
    let title = to[1];
    try {
      title = decodeURIComponent(title);
    } catch (e) {
      // A lone % in it: the title as it is written.
    }
    title = title.replace(/_/g, " ").trim();
    if (title && !OTHER.test(title)) found.push(title);
  }
  return found;
}

// The text of a part without headings: its paragraphs and list items in order, and the articles they link to.
// A table, or pictures with no text beside them, leave a note: { note }.
function part(html, opening) {
  let h = ["figure", "sup"].concat(opening ? "blockquote" : []).reduce((t, tag) => without(t, tag), html);
  h = h.replace(/<ul\b[^>]*\bgallery\b[^>]*>[\s\S]*?<\/ul>/gi, "").replace(/<ol\b[^>]*\breferences\b[^>]*>[\s\S]*?<\/ol>/gi, "");
  const blocks = [];
  const links = [];
  let kind = "";
  let item = false;
  let lists = 0;
  let from = 0;
  const flush = (to) => {
    const raw = kind ? h.slice(from, to).replace(/<br\b[^>]*>/gi, " ") : "";
    const t = text(raw).split(TABLE).join("");
    if (t && (kind === "item" || t.length > 1) && !/^(This article is about|For other uses)\b/i.test(t)) {
      blocks.push(kind === "item" ? `• ${t}` : t);
      links.push(...linksIn(raw));
    }
    kind = "";
  };
  for (const m of h.matchAll(/<(\/?)(p|li|dt|dd|ul|ol|dl)\b[^>]*>/gi)) {
    flush(m.index);
    const tag = m[2].toLowerCase();
    from = m.index + m[0].length;
    if (/l$/.test(tag)) {
      lists = Math.max(0, lists + (m[1] ? -1 : 1));
      if (!lists) item = false;
    } else if (tag === "li") {
      item = !m[1];
      kind = item ? "item" : "";
    } else if (!m[1]) {
      kind = item ? "item" : "text";
    }
  }
  flush(h.length);
  if (!opening) {
    if (h.includes(TABLE)) blocks.push({ note: "The table here is on Fandom" });
    else if (!blocks.length && /<(img|iframe|video|figure)\b/i.test(html)) blocks.push({ note: "The pictures here are on Fandom" });
  }
  return { blocks, links };
}

const unique = (titles, but) => [...new Set(titles)].filter((t) => t !== but);

// What the pages need of an article: its opening text, its facts, its sections with their subsections in them, and
// related articles, which are those under See also and those in the opening text.
function digest(title, html) {
  let body = html.replace(/<!--[\s\S]*?-->/g, "");
  const found = facts(body);
  body = ["aside", "style", "script", "nav"].reduce((t, tag) => without(t, tag), body);
  body = without(body, "table", (tag) => (/navbox|notice|mbox/i.test(tag) ? "" : TABLE));
  const heads = [...body.matchAll(/<h([1-6])\b([^>]*)>([\s\S]*?)<\/h\1>/gi)].filter((m) => text(m[3]) && !/mw-toc/.test(m[2]));
  const top = Math.min(...heads.map((m) => Number(m[1])));
  const opening = part(body.slice(0, heads.length ? heads[0].index : body.length), true);
  // Short lines before the text are the wiki's own notices, as in paragraphs(); one before a list belongs to it.
  const item = opening.blocks.findIndex((t) => t.startsWith("• "));
  const long = opening.blocks.findIndex((t) => t.length >= 60);
  const start = item >= 0 && item <= long ? 0 : long;
  const sections = [];
  heads.forEach((m, i) => {
    const name = cut(text(m[3]), 100);
    const more = part(body.slice(m.index + m[0].length, i + 1 < heads.length ? heads[i + 1].index : body.length));
    if (!sections.length || Number(m[1]) <= top) {
      // The heading's own id, or its headline's: in a heading that isn't in Latin letters, another one is before it.
      const id = [...`${m[2]} ${m[3]}`.matchAll(/\bid\s*=\s*["']([^"']*)["']/gi)].pop();
      sections.push({ name, id: id ? decode(id[1]) : "", blocks: [], links: [], size: 0 });
    } else {
      more.blocks.unshift({ head: name });
    }
    const s = sections[sections.length - 1];
    s.links.push(...more.links);
    for (const b of more.blocks) {
      if (s.size > ENOUGH) s.cut = true;
      else s.blocks.push(b);
      s.size += (b.head || b.note || b).length;
    }
  });
  const also = sections.filter((s) => /^(see also|related)\b/i.test(s.name)).flatMap((s) => s.links);
  return {
    title,
    at: Date.now(),
    facts: found.slice(0, 50),
    opening: opening.blocks.slice(Math.max(0, start)),
    related: unique([...also, ...opening.links], title).slice(0, 10),
    sections: sections.filter((s) => s.blocks.some((b) => !b.head))
      .map((s) => ({ name: s.name, id: s.id, blocks: s.blocks, links: unique(s.links, title).slice(0, 20), cut: s.cut })),
  };
}

// Keeps an article, and drops the oldest ones. One too large for the store is fetched again for each section.
function keep(a) {
  const key = `page:${wiki}/${a.title}`;
  const keys = [key, ...load("pages", []).filter((k) => k !== key)];
  for (const old of keys.splice(KEEP)) store.set(old, null);
  try {
    store.set(key, JSON.stringify(a));
    store.set("pages", JSON.stringify(keys));
  } catch (e) {
    store.set(key, null);
  }
}

// An article, from the store when it was fetched within a day. Without internet, an older one does too: { old }.
async function whole(title) {
  const kept = load(`page:${wiki}/${title}`, null);
  const wanted = options.pictures !== "off";
  const fresh = kept && Date.now() - kept.at < DAY;
  if (fresh && !(wanted && kept.picture === undefined)) return kept;
  try {
    const [r, image] = await Promise.all([
      fresh ? null : api({
        action: "parse", page: title, prop: "text", redirects: 1, disableeditsection: 1, disabletoc: 1, disablelimitreport: 1,
      }),
      wanted ? picture(title) : undefined,
    ]);
    if (r && !r.parse) throw new Error((r.error && r.error.info) || `The ${wiki} wiki didn't send '${title}'`);
    const a = fresh ? kept : digest(r.parse.title || title, r.parse.text || "");
    if (image !== undefined) a.picture = image;
    keep(a);
    return a;
  } catch (e) {
    if (kept) return { ...kept, old: !fresh };
    throw e;
  }
}

// ---- The page ----

const capital = (t) => t.charAt(0).toUpperCase() + t.slice(1);

// Keeps the wiki's own name, such as "Dune Wiki" or "Wookieepedia", from an answer that has it.
function learn(r) {
  const site = (r.query || {}).general;
  const names = load("names", {});
  if (!site || !site.sitename || names[wiki] === site.sitename) return;
  store.set("names", JSON.stringify({ ...names, [wiki]: cut(text(String(site.sitename)), 60) }));
}

// A wiki's name alone ("Dune"), under a title ("Dune wiki") and in a sentence ("the Dune wiki"). Until its own name
// is known it is made from its address. A name without "wiki" in it, such as Wookieepedia, stays as it is.
function nameOf(w) {
  const full = load("names", {})[w] || `${w.split("-").filter(Boolean).map(capital).join(" ")} Wiki`;
  const short = full.replace(/^the\s+(?=.*\swiki$)/i, "").replace(/\s+(fandom\s+)?wiki$/i, "");
  return short === full ? { short, title: full, words: full } : { short, title: `${short} wiki`, words: `the ${short} wiki` };
}

// The name on a tab: up to 16 characters, whole words where they fit.
function tab(w) {
  let t = nameOf(w).short;
  while (t.length > 16 && t.includes(" ")) t = t.slice(0, t.lastIndexOf(" "));
  return t;
}

const show = (p) => {
  if (!page.show(p)) page.log(p);
};

// A tap's words hold 200 characters: a title too long for them opens on Fandom instead.
const opens = (verb, title, more, act) => {
  const words = `@${verb} ${wiki}/${title.replace(/\s+/g, "_")}${more}`;
  return words.length <= 200 ? { args: words, ...act } : { url: link(title) };
};
const rows = (titles) => titles.map((t) => ({ title: t, tap: opens("read", t, "", { page: "plugin" }) }));

// Search is a page's main button; others show only their icons beside it.
function searchButton(typed) {
  const title = `Search ${nameOf(wiki).words}`;
  const field = { name: "topic", kind: "text", label: "Topic", max: 100 };
  if (typed) field.value = typed.slice(0, 100);
  return {
    label: "Search", icon: "search", args: `@find ${wiki}`, page: "plugin", main: true,
    form: { title: title.length <= 40 ? title : "Search this wiki", button: "Search", fields: [field] },
  };
}

const addButton = () => ({
  label: "Add wiki", icon: "add", args: "@add",
  form: { title: "Add a wiki", button: "Add", fields: [
    { name: "wiki", kind: "text", label: "Name, address or link", hint: "starwars or starwars.fandom.com", max: 200 },
  ] },
});

// A page that says what went wrong, with a way on.
function problem(what, why, { again, title, typed } = {}) {
  const buttons = [];
  if (again && again.length <= 200) buttons.push({ label: "Try again", icon: "refresh", args: again });
  if (title) buttons.push({ label: "Open on Fandom", url: link(title) });
  buttons.push(WIKI.test(wiki) ? searchButton(typed) : addButton());
  return {
    title: "Fandom",
    subtitle: WIKI.test(wiki) ? nameOf(wiki).title : undefined,
    cards: [{ kind: "text", text: `${fmt.color("bad", what)}\n\n${why}` }],
    buttons,
  };
}

// Where a long text is cut: after a sentence, else between words, at 1,800 characters at most.
function cutPlace(t) {
  if (t.length <= 1800) return t.length;
  const sentence = t.lastIndexOf(". ", 1798) + 1;
  const word = t.lastIndexOf(" ", 1800);
  return sentence > 900 ? sentence : word > 900 ? word : 1800;
}

// Text as cards, at most [room] of them. Each has about 900 characters, or up to 1,800 where they would be too many.
// A subsection's heading is bold and stays with what follows. What doesn't fit is said at the end.
function texts(blocks, room, more) {
  const pieces = [];
  let head = "";
  for (const b of blocks) {
    if (b.head) {
      head += `${fmt.bold(b.head)}\n`;
      continue;
    }
    let left = b.note || b;
    do {
      const end = cutPlace(left);
      const t = left.slice(0, end).trim();
      pieces.push({ text: head + (b.note ? fmt.color("muted", t) : t), size: head.length + t.length, item: !b.note && t.startsWith("• ") });
      head = "";
      left = left.slice(end).trim();
    } while (left);
  }
  const fill = (most) => {
    const cards = [];
    let last = null;
    for (const p of pieces) {
      if (last && last.size + p.size + 2 <= most) {
        last.text += (last.item && p.item ? "\n" : "\n\n") + p.text;
        last.size += p.size + 2;
        last.item = p.item;
      } else {
        cards.push((last = { ...p }));
      }
    }
    return cards;
  };
  let cards = fill(900);
  if (cards.length > room) cards = fill(1800);
  if (cards.length > room || more) {
    cards = cards.slice(0, room);
    if (cards.length) cards[cards.length - 1].text += `\n\n${fmt.color("muted", "The rest is on Fandom")}`;
  }
  return cards.map((c) => ({ kind: "text", text: c.text }));
}

// Where the text is from, under the last list, or under the last text of a page without one.
function credited(cards) {
  const list = cards.filter((c) => c.kind === "list").pop();
  const words = `Text from ${nameOf(wiki).words} on Fandom, CC BY-SA`;
  const credit = words.length <= 60 ? words : "Text from Fandom, CC BY-SA";
  if (list) list.footer = credit;
  else cards.filter((c) => c.kind === "text").pop().caption = credit;
  return cards;
}

function articlePage(a) {
  const cards = [];
  if (a.picture && options.pictures !== "off") cards.push({ kind: "image", image: a.picture.replace(/^http:/, "https:"), alt: a.title, fit: "fit" });
  cards.push(...texts(a.opening, 4));
  const count = parseInt(options.facts, 10);
  const table = a.facts.slice(0, count >= 0 ? count : 6);
  if (table.length) cards.push({ kind: "table", rows: table });
  if (a.sections.length) {
    const list = { kind: "list", title: "Sections" };
    list.items = a.sections.slice(0, 60).map((s, i) => ({ title: s.name, tap: opens("part", a.title, `#${i + 1}`, { page: "plugin" }) }));
    if (a.sections.length > 60) list.note = `+${a.sections.length - 60} more`;
    cards.push(list);
  }
  if (a.related.length) cards.push({ kind: "list", title: "Related articles", items: rows(a.related) });
  if (!cards.some((c) => c.kind === "text" || c.kind === "list")) {
    cards.push({ kind: "text", text: "This article has no text to show here" });
  }
  show({
    title: a.title,
    subtitle: nameOf(wiki).title + (a.old ? `, as of ${fmt.day(a.at / 1000)}` : ""),
    cards: credited(cards),
    buttons: [{ label: "Open on Fandom", url: link(a.title) }, searchButton()],
    staleAfter: 604800,
  });
}

function sectionPage(a, n) {
  const s = a.sections[n - 1];
  const cards = texts(s.blocks, 7, s.cut);
  if (s.links.length) cards.push({ kind: "list", title: "Articles in this section", items: rows(s.links) });
  const p = {
    title: s.name,
    subtitle: `${cut(a.title, 50)}, ${n} of ${a.sections.length}${a.old ? `, as of ${fmt.day(a.at / 1000)}` : ""}`,
    cards: credited(cards),
    buttons: [{ label: "Open on Fandom", url: link(a.title) + (s.id ? `#${encodeURIComponent(s.id)}` : "") }],
    staleAfter: 604800,
  };
  const turn = (to) => {
    const act = a.sections[to - 1] && opens("part", a.title, `#${to}`);
    return act && act.args ? { label: a.sections[to - 1].name, args: act.args } : undefined;
  };
  if (turn(n - 1)) p.previous = turn(n - 1);
  if (turn(n + 1)) p.next = turn(n + 1);
  show(p);
}

// The start page: a wiki's last articles, and the wikis. Two to four wikis are tabs too. Search and Random need a wiki.
function home(w) {
  const mine = wikis().filter((x) => WIKI.test(x));
  const last = store.get("at");
  wiki = w || (mine.includes(last) ? last : mine[0]) || "";
  if (!wiki) {
    return show({
      title: "Fandom",
      cards: [{ kind: "list", title: "Your wikis", items: [], empty: "No wikis yet. Tap Add wiki to add one" }],
      buttons: [addButton()],
    });
  }
  const tabs = mine.length >= 2 && mine.length <= 4 && mine.includes(wiki);
  if (mine.includes(wiki)) store.set("at", wiki);
  // From the fifth wiki on, fewer articles, so that Your wikis stays near.
  const all = load(`read:${wiki}`, []);
  const read = all.slice(0, mine.length > 4 ? 5 : KEEP);
  const cards = [{
    kind: "list", title: "Read lately", empty: "Nothing read yet. Tap Search to find an article",
    items: read.map((r) => ({
      title: r.t, detail: r.d || undefined, tap: opens("read", r.t, "", { page: "plugin" }), menu: forget(r.t, all.length),
    })),
    footer: read.length ? "Long-press an article to remove it" : undefined,
  }];
  if (mine.length) {
    cards.push({
      kind: "list", title: "Your wikis", footer: "Long-press a wiki to remove it",
      items: mine.slice(0, 60).map((x) => {
        const row = {
          title: x === wiki ? fmt.color("accent", nameOf(x).title) : nameOf(x).title,
          detail: `${x}.fandom.com`,
          menu: [{ label: "Remove", args: `@drop ${x} ${wiki}`, danger: true }],
        };
        if (x !== wiki) row.tap = { args: `@home ${x}`, page: "plugin" };
        return row;
      }),
    });
  }
  const p = {
    title: "Fandom",
    subtitle: tabs ? `${mine.length} wikis` : nameOf(wiki).title,
    cards,
    buttons: [
      searchButton(),
      { label: "Random", icon: "shuffle", args: `@random ${wiki}`, page: "plugin" },
      addButton(),
    ],
    // Back from an article runs it again, so that the article is in the list.
    refresh: { args: `@home ${wiki}` },
    staleAfter: 60,
  };
  if (tabs) p.views = mine.map((x) => ({ label: tab(x), args: `@home ${x}`, on: x === wiki }));
  show(p);
}

// A long-press on an article under Read lately: remove it, or all of them once asked.
function forget(title, count) {
  const one = opens("forget", title, "", { label: "Remove", danger: true });
  const menu = one.args ? [one] : [];
  if (count > 1) {
    menu.push({ label: "Remove all", args: `@clear ${wiki}`, danger: true, form: { title: `Remove all ${count} articles?`, button: "Remove all" } });
  }
  return menu;
}

// Takes the articles that gone says off a wiki's Read lately, with the texts kept of them.
function unread(w, gone) {
  store.set(`read:${w}`, JSON.stringify(load(`read:${w}`, []).filter((r) => !gone(r.t))));
  const at = `page:${w}/`;
  const keys = load("pages", []);
  const old = keys.filter((k) => k.startsWith(at) && gone(k.slice(at.length)));
  for (const k of old) store.set(k, null);
  if (old.length) store.set("pages", JSON.stringify(keys.filter((k) => !old.includes(k))));
}

function change(edit) {
  const c = changes();
  edit(c);
  store.set("wikis", JSON.stringify(c));
}

function remove(w) {
  change((c) => {
    c.added = c.added.filter((x) => x !== w);
    if (listed.includes(w) && !c.removed.includes(w)) c.removed.push(w);
  });
}

// Adds a wiki from what was typed: a name, an address, or a link to anything on it. The wiki is asked for its name,
// which also says that it exists. A name of several words is tried as one word, then with hyphens.
async function add(typed) {
  const refuse = (why) => form.error(why, "wiki");
  const t = typed.trim().toLowerCase().replace(/^(https?:)?\/\//, "");
  const host = t.split(/[/?#]/)[0];
  const at = /^([a-z0-9][a-z0-9-]*)\.(fandom\.com|wikia\.com|wikia\.org)$/.exec(host.replace(/^www\.(?=.*\..*\.)/, ""));
  let names = [];
  if (at && at[1] !== "www") {
    names = [at[1]];
    const language = /^\/([a-z]{2}|[a-z]{2,3}-[a-z]+)(\/|$)/.exec(t.slice(host.length));
    if (language) return refuse(`Wikis in other languages (/${language[1]}) don't work here`);
  } else if (!/[./:?#]/.test(t)) {
    const words = t.replace(/\s+wiki$/, "").replace(/[^a-z0-9\s-]/g, "").trim();
    names = [...new Set([words.replace(/\s+/g, ""), words.replace(/\s+/g, "-")])].filter((w) => WIKI.test(w));
  }
  if (!names.length) return refuse("Type a name such as starwars, or an address such as starwars.fandom.com");
  for (const name of names) {
    if (wikis().includes(name)) return home(name);
    wiki = name;
    let found;
    try {
      found = await api({ action: "query", meta: "siteinfo", siprop: "general" });
    } catch (e) {
      if (e.noWiki) continue;
      return refuse(e.message.split("\n")[0]);
    }
    const site = (found.query || {}).general;
    if (!site) continue;
    // A wiki that has moved answers from its new address.
    const moved = /^(?:https?:)?\/\/([a-z0-9][a-z0-9-]*)\.fandom\.com$/i.exec(site.server || "");
    if (moved) wiki = moved[1].toLowerCase();
    learn(found);
    change((c) => {
      c.removed = c.removed.filter((x) => x !== wiki);
      if (!listed.includes(wiki) && !c.added.includes(wiki)) c.added.push(wiki);
    });
    return home(wiki);
  }
  return refuse(`No wiki at ${names.map((n) => `${n}.fandom.com`).join(" or ")}`);
}

// Opens the article whose title [get] gives, and puts it first under Read lately.
async function open(get, again, title, typed) {
  try {
    const name = await get();
    if (!name) {
      const what = `${capital(nameOf(wiki).words)} has nothing for '${cut(typed || "", 100)}'`;
      return show(problem(what, "Check the spelling, or try fewer words", { typed }));
    }
    title = name;
    const a = await whole(name);
    const first = a.opening.find((t) => !t.startsWith("• ")) || "";
    const about = cut((/^.{20,}?[.!?](?=\s|$)/.exec(first) || [first])[0], 80);
    const read = load(`read:${wiki}`, []).filter((r) => r.t !== a.title && r.t !== name);
    store.set(`read:${wiki}`, JSON.stringify([{ t: a.title, d: about }, ...read].slice(0, KEEP)));
    articlePage(a);
  } catch (e) {
    const what = title ? `Can't open '${title}'` : typed ? `Can't search ${nameOf(wiki).words}` : "Can't open an article";
    show(problem(what, `${(e && e.message) || e}`, { again, title, typed }));
  }
}

// What the page's taps run: @ and a word, then the wiki, then what it is about. gui fandom comes with plain words.
async function pages() {
  const tap = /^@(\w+)\s*(.*)$/.exec(line);
  if (!tap) {
    const asked = which(line);
    if (!asked.topic) return home(asked.named ? asked.wiki : "");
    if (!wiki) return home("");
    if (!WIKI.test(wiki)) return show(problem("No article", `'${wiki}' isn't a wiki's name, such as dune`));
    return open(() => find(topic), line, "", topic);
  }
  const [, verb, rest] = tap;
  const [, w = "", about = ""] = /^([a-z0-9][a-z0-9-]*)[/ ]?(.*)$/.exec(rest) || [];
  const values = (event && event.values) || {};
  if (verb === "add" && values.wiki) return add(values.wiki);
  if (verb === "drop") {
    remove(w);
    return home(about === w ? "" : about);
  }
  if (w && (verb === "forget" || verb === "clear")) {
    unread(w, (title) => verb === "clear" || title.replace(/\s+/g, "_") === about);
    return home(w);
  }
  if (!w || verb === "home" || verb === "add") return home(w);
  wiki = w;
  if (verb === "random") return open(random, `@random ${w}`);
  if (verb === "find") {
    const typed = values.topic || about;
    return typed ? open(() => find(typed), `@find ${w} ${typed}`, "", typed) : home(w);
  }
  const [, title, n] = /^([^#]*)#?(\d*)$/.exec(about.replace(/_/g, " ")) || [];
  if (!title) return home(w);
  if (verb !== "part") return open(async () => title, `@read ${rest}`, title);
  // Where this fails, the line it logs is what the page says, with Try again.
  try {
    const a = await whole(title);
    if (!a.sections.length) return fail("No such section", `'${title}' has changed on Fandom. Open it again`);
    sectionPage(a, Math.min(Math.max(1, Number(n) || 1), a.sections.length));
  } catch (e) {
    fail("Can't open the section", `${(e && e.message) || e}`);
  }
}

// gui fandom and a typed command run the plugin alike, but only the first may open a page: showing one says which it
// is. This page is what shows if the run is stopped before the real one takes its place.
if (event == null) paging = page.show(problem("This took too long", "Fandom didn't answer in time", { again: line || "@home" }));
if (paging) {
  await pages();
  return;
}

// ---- The command ----

if (!wiki) return fail("No wiki", "Add one on the plugin's page: gui fandom");
if (!WIKI.test(wiki)) return fail("No article", `'${wiki}' isn't a wiki's name, such as dune`);

let title;
let image;
let article;
let words;
try {
  title = topic ? await find(topic) : await random();
  if (!title) return log(fmt.color("muted", `The ${wiki} wiki has nothing for '${topic}'`));
  [article, image] = await Promise.all([section(title, 0), picture(title)]);
  if (!article) return fail("No article", `The ${wiki} wiki didn't send '${title}'`);
  words = paragraphs(article.text).join("\n\n");
  if (words.length < SHORT) {
    const next = await section(title, 1);
    if (next) words = [words, ...paragraphs(next.text)].filter(Boolean).join("\n\n");
  }
} catch (e) {
  return fail("No article", `${e.message || e}`);
}

const url = link(article.title);
const credit = fmt.color("muted", `From the ${wiki} wiki on Fandom, CC BY-SA`);
const summary = cut(words, MAX_CHARS) || "This article has no opening text";
const ctx = { url, copy: `${article.title}\n${words}\n${url}` };
if (image) ctx.image = image;
log(article.title, `${summary}\n${credit}`, ctx);

const most = parseInt(options.facts, 10);
const shown = facts(article.text).slice(0, most >= 0 ? most : 6);
if (shown.length) log(fmt.color("muted", "Facts"), fmt.table(shown), { url });
