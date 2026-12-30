// wikipedia.js — summary of a Wikipedia article (REST API, no key).
// @command
// @desc Wikipedia summary: wikipedia <topic> (no topic: a random article); gui wikipedia opens a page to read and search
// @usage [<topic>]
// @title Wikipedia
// @icon book
// @author Kolahal
// @version 1.8
// @requires 1.24.0
// @page
// @option lang en The language edition: en, de, hi, simple…
// @uses internet
// @connects *.wikipedia.org *.wikimedia.org
// @service Wikipedia
// @terms https://foundation.wikimedia.org/wiki/Policy:Terms_of_Use
// @content people
//
// Usage:
//   wikipedia Alan Turing
//   wikipedia             a random article
//   gui wikipedia         the page: what you read lately, Search and Random
//   gui wikipedia mercury that article's page
//
// Tries the exact title first, then falls back to a search for the best match.
// The article's picture shows under its title; tap the title to open the full article.
//
// An article's page has the middle of its picture (a tap shows all of it), its whole opening text and what else the
// search found; a tap on one of those opens it over the page. It keeps the last 20 articles you opened there, for each
// language, under Recent. Long-press one to remove it, or all of them.
// The start page has Wikipedia's featured article of the day, in the languages that have one: one request a day.
// A search is two requests, or three when no title fits, and any other article one.
// The texts on Wikipedia are CC BY-SA. A picture has its own license, on its page there.

const LANG = (options.lang || "").trim().toLowerCase() || "en";
const MAX_CHARS = 600;
const base = `https://${LANG}.wikipedia.org`;
// A failure: what didn't work, in the theme's bad colour, and why under it.
const fail = (what, why) => log(fmt.color("bad", what), why);

if (!/^[a-z][a-z0-9-]*$/.test(LANG)) return fail("No article", `'${LANG}' isn't a Wikipedia language, such as en or de`);

const topic = (argline || "").trim();

// ---- The page ----

const KEEP = 20; // rows under Recent
const RECENT = `recent:${LANG}`;
const CREDIT = "Text from Wikipedia, CC BY-SA";
const cut = (t, max) => (t.length > max ? t.slice(0, max).replace(/[\s,;]+\S*$/, "") + "…" : t);
const onWeb = (title) => `${base}/wiki/${encodeURIComponent(title.replace(/ /g, "_"))}`;

// Articles with their opening text, description and picture. params says which ones: titles, or a search.
async function articles(params) {
  const query = Object.entries({
    action: "query", format: "json", formatversion: 2, redirects: 1, prop: "extracts|pageimages|description|pageprops",
    exintro: 1, explaintext: 1, exlimit: "max", piprop: "thumbnail", pithumbsize: 960, pilimit: "max", pilicense: "any",
    ppprop: "disambiguation", ...params,
  }).map(([k, v]) => `${k}=${encodeURIComponent(v)}`).join("&");
  let r;
  try {
    r = await http.get(`${base}/w/api.php?${query}`);
  } catch (e) {
    throw new Error(`Can't reach ${LANG}.wikipedia.org\n${(e && e.message) || e}`);
  }
  if (!r.ok) throw new Error(`Wikipedia answered HTTP ${r.status}`);
  let found;
  try {
    found = JSON.parse(r.body);
  } catch (e) {
    throw new Error("Wikipedia sent a web page instead of data");
  }
  if (found.error) throw new Error(found.error.info || "Wikipedia sent an error");
  return ((found.query || {}).pages || []).filter((p) => !p.missing && !p.invalid)
    .sort((a, b) => (a.index || 0) - (b.index || 0));
}

const several = (p) => Boolean(p.pageprops) && p.pageprops.disambiguation !== undefined;

// The article for a topic, and what else the search found: the exact title first, then the best match that isn't a
// list of meanings. The search looks through titles, as the command's does. The one through whole texts comes only when
// no title fits: Wikipedia often answers an app that it is too busy.
async function look(typed) {
  const [exact, titles] = await Promise.all([
    // A | would ask for several titles.
    typed.includes("|") ? [] : articles({ titles: typed }),
    articles({ generator: "prefixsearch", gpssearch: typed, gpsnamespace: 0, gpslimit: 10 }),
  ]);
  let found = titles;
  if (!exact.length && !titles.length) {
    try {
      found = await articles({ generator: "search", gsrsearch: typed, gsrnamespace: 0, gsrlimit: 10 });
    } catch (e) {
      return { failed: e.message };
    }
  }
  const one = found.filter((p) => !several(p));
  const article = exact.find((p) => !several(p)) || one.find((p) => p.title.toLowerCase().startsWith(typed.toLowerCase()))
    || one[0] || exact[0] || found[0];
  const others = [...exact, ...found].filter((p, i, all) => p.title !== article.title && all.findIndex((q) => q.title === p.title) === i);
  return { article, others };
}

const show = (p) => {
  if (!page.show(p)) page.log(p);
};

// A tap that opens an article, or its picture, over the page. A tap's words hold 200 characters: a longer title opens on
// Wikipedia.
function opens(verb, title) {
  const words = `@${verb} ${title.replace(/\s+/g, "_")}`;
  return words.length <= 200 ? { args: words, page: "plugin" } : { url: onWeb(title) };
}
const row = (title, about) => ({ title, detail: about ? cut(about, 110) : undefined, tap: opens("read", title) });

// Search is the page's main button; the others show only their icons beside it.
function searchButton(typed) {
  const field = { name: "topic", kind: "text", label: "Topic", max: 100 };
  if (typed) field.value = typed.slice(0, 100);
  return {
    label: "Search", icon: "search", args: "@find", page: "plugin", main: true,
    form: { title: "Search Wikipedia", button: "Search", fields: [field] },
  };
}
const RANDOM = { label: "Random", icon: "shuffle", args: "@random", page: "plugin" };

// A page that says what went wrong, with a way on.
function problem(what, why, { again, title, typed } = {}) {
  const buttons = [];
  if (again && again.length <= 200) buttons.push({ label: "Try again", icon: "refresh", args: again });
  if (title) buttons.push({ label: "Open on Wikipedia", url: onWeb(title) });
  buttons.push(searchButton(typed));
  return { title: "Wikipedia", cards: [{ kind: "text", text: `${fmt.color("bad", what)}\n\n${why}` }], buttons };
}

// The opening text's paragraphs in cards of up to 1,800 characters, four at most. What doesn't fit is said at the end.
// Wikipedia leaves out how a name is said, and with it an empty pair of brackets or a lone "; " after the first one.
function texts(extract) {
  const cards = [];
  for (let left of (extract || "").replace(/\(\s*[,;]\s*/g, "(").replace(/\(\s*\)/g, "").replace(/[ \t]+/g, " ").split(/\s*\n\s*/)) {
    left = left.trim();
    while (left) {
      const stop = left.lastIndexOf(". ", 1798) + 1;
      const end = left.length <= 1800 ? left.length : stop > 900 ? stop : 1800;
      const t = left.slice(0, end).trim();
      const last = cards.length - 1;
      if (last >= 0 && cards[last].length + t.length + 2 <= 1800) cards[last] += `\n\n${t}`;
      else cards.push(t);
      left = left.slice(end).trim();
    }
  }
  if (cards.length > 4) cards[3] += `\n\n${fmt.color("muted", "The rest is on Wikipedia")}`;
  return cards.slice(0, 4).map((text) => ({ kind: "text", text }));
}

const recent = () => {
  try {
    return JSON.parse(store.get(RECENT)) || [];
  } catch (e) {
    return [];
  }
};

// A long-press on an article under Recent: remove it, or all of them once asked. Arguments hold 200 characters.
function forget(title, count) {
  const one = `@drop ${title.replace(/\s+/g, "_")}`;
  const menu = one.length <= 200 ? [{ label: "Remove", args: one, danger: true }] : [];
  if (count > 1) {
    menu.push({ label: "Remove all", args: "@clear", danger: true, form: { title: `Remove all ${count} articles?`, button: "Remove all" } });
  }
  return menu;
}

const FEATURED = `featured:${LANG}`;
const today = () => {
  const d = new Date();
  return [d.getFullYear(), d.getMonth() + 1, d.getDate()].map((n) => String(n).padStart(2, "0")).join("/");
};

// Today's featured article: its title, its first words and its picture. An empty title: this language has none today.
async function featured(day) {
  const r = await http.get(`${base}/api/rest_v1/feed/featured/${day}`);
  if (!r.ok && r.status !== 404) throw new Error(`HTTP ${r.status}`);
  const a = (r.ok && JSON.parse(r.body).tfa) || {};
  const image = picture(a);
  return {
    day, t: (a.titles && a.titles.normalized) || "", x: cut((a.extract || "").trim(), 130),
    image: image ? image.split("?")[0] : "", alt: a.description || "",
  };
}

// The day's article: its picture with its first words under it. A tap opens it.
function featuredCards(a) {
  if (!a || !a.t) return [];
  const { tap } = row(a.t);
  const title = a.day === today() ? "Today's article" : "Featured article";
  const words = { kind: "text", text: `${fmt.bold(a.t)}\n${a.x}`, tap };
  if (!a.image) return [{ ...words, title }];
  return [{ kind: "image", title, image: a.image, alt: cut(a.alt || a.t, 200), size: "4x2", tap }, words];
}

// The page shows at once, with the last day's article until today's is here.
async function home() {
  let a = null;
  try {
    a = JSON.parse(store.get(FEATURED));
  } catch (e) {
    // Nothing kept yet.
  }
  homePage(a);
  if (a && a.day === today()) return;
  try {
    a = await featured(today());
  } catch (e) {
    return; // Without internet the page is as it was. The next time asks again.
  }
  store.set(FEATURED, JSON.stringify(a));
  homePage(a);
}

function homePage(a) {
  const read = recent();
  show({
    title: "Wikipedia",
    subtitle: `${LANG}.wikipedia.org`,
    cards: [...featuredCards(a), {
      kind: "list", title: "Recent", empty: "Nothing read yet. Tap Search to find an article",
      items: read.map((r) => ({ ...row(r.t), menu: forget(r.t, read.length) })),
      footer: read.length ? "Long-press an article to remove it" : undefined,
    }],
    buttons: [searchButton(), RANDOM],
    // Back from an article runs it again, so that the article is in the list.
    refresh: { args: "@home" },
    staleAfter: 60,
  });
}

function articlePage(p, others) {
  store.set(RECENT, JSON.stringify([
    { t: p.title, d: p.description || "" }, ...recent().filter((r) => r.t !== p.title),
  ].slice(0, KEEP)));
  const cards = [];
  if (p.thumbnail && p.thumbnail.source) {
    cards.push({
      kind: "image", image: p.thumbnail.source, alt: cut(p.description || p.title, 200), size: "4x2",
      tap: opens("picture", p.title),
    });
  }
  const text = texts(p.extract);
  cards.push(...(text.length ? text : [{ kind: "text", text: "This article has no opening text" }]));
  if (others.length) {
    cards.push({ kind: "list", title: "Other matches", items: others.map((o) => row(o.title, o.description)), footer: CREDIT });
  } else {
    cards[cards.length - 1].caption = CREDIT;
  }
  show({
    title: p.title,
    subtitle: p.description ? capital(p.description) : undefined,
    cards,
    buttons: [{ label: "Open on Wikipedia", url: onWeb(p.title) }, searchButton(), RANDOM],
    staleAfter: 604800,
  });
}

// The whole picture: an article's page shows the middle of it.
function picturePage(p) {
  show({
    title: p.title,
    subtitle: "Picture",
    cards: [{ kind: "image", image: p.thumbnail.source, alt: cut(p.description || p.title, 200), fit: "fit" }],
    buttons: [{ label: "Open on Wikipedia", url: onWeb(p.title) }],
    staleAfter: 604800,
  });
}
const capital = (t) => t.charAt(0).toUpperCase() + t.slice(1);

// What the page's taps run: @ and a word, then what it is about. gui wikipedia comes with a topic, or nothing.
async function pages() {
  const [, verb, rest] = /^@(\w+)\s*(.*)$/.exec(topic) || [null, topic ? "find" : "home", topic];
  const values = (event && event.values) || {};
  const typed = verb === "find" ? values.topic || rest : "";
  const title = verb === "read" || verb === "picture" ? rest.replace(/_/g, " ") : "";
  if (verb === "drop") store.set(RECENT, JSON.stringify(recent().filter((r) => r.t.replace(/\s+/g, "_") !== rest)));
  if (verb === "clear") store.set(RECENT, "[]");
  try {
    if (verb === "random") {
      const [p] = await articles({ generator: "random", grnnamespace: 0, grnlimit: 1 });
      if (!p) throw new Error("Wikipedia sent no article");
      return articlePage(p, []);
    }
    if (typed) {
      const { article, others, failed } = await look(typed);
      if (article) return articlePage(article, others);
      if (failed) {
        const why = `Check the spelling, or try again later. Searching the articles' text didn't work: ${failed}`;
        return show(problem(`Wikipedia has no title like '${cut(typed, 100)}'`, why, { again: `@find ${typed}`, typed }));
      }
      return show(problem(`Wikipedia has nothing for '${cut(typed, 100)}'`, "Check the spelling, or try fewer words", { typed }));
    }
    if (title) {
      const [p] = await articles({ titles: title });
      if (!p) return show(problem(`Wikipedia has no article '${title}'`, "It may have been moved or deleted"));
      return verb === "picture" && p.thumbnail ? picturePage(p) : articlePage(p, []);
    }
  } catch (e) {
    const again = verb === "find" ? `@find ${typed}` : `@${verb} ${rest}`.trim();
    const what = title ? `Can't open '${title}'` : typed ? "Can't search Wikipedia" : "Can't open an article";
    return show(problem(what, `${(e && e.message) || e}`, { again, title, typed }));
  }
  await home();
}

// gui wikipedia and a typed command run the plugin alike, but only the first may open a page: showing one says which
// it is. This page is what shows if the run is stopped before the real one takes its place.
if ((event && event.name === "page")
  || (event == null && page.show(problem("This took too long", "Wikipedia didn't answer in time", { again: topic || "@home" })))) {
  await pages();
  return;
}

// ---- The command ----

async function summary(title) {
  const r = await http.get(`${base}/api/rest_v1/page/summary/${encodeURIComponent(title.replace(/ /g, "_"))}`);
  if (r.status === 404) return null;
  if (!r.ok) throw new Error(`HTTP ${r.status}`);
  return JSON.parse(r.body);
}

// Best search match for a fuzzy query (opensearch returns [query, [titles], ...]).
async function search(query) {
  const r = await http.get(
    `${base}/w/api.php?action=opensearch&limit=1&namespace=0&format=json&search=${encodeURIComponent(query)}`
  );
  if (!r.ok) throw new Error(`HTTP ${r.status}`);
  const titles = JSON.parse(r.body)[1] || [];
  return titles.length > 0 ? titles[0] : null;
}

// The article's picture, about as wide as the log: the original when it's small enough (and not an
// SVG, which Android can't decode), otherwise Wikimedia's 960px thumbnail.
function picture(p) {
  const orig = p.originalimage;
  if (orig && orig.source && orig.width <= 960 && !/\.svg(\?|$)/i.test(orig.source)) return orig.source;
  return p.thumbnail && p.thumbnail.source ? p.thumbnail.source.replace(/\/\d+px-/, "/960px-") : null;
}

let article;
try {
  if (!topic) {
    const r = await http.get(`${base}/api/rest_v1/page/random/summary`);
    if (!r.ok) throw new Error(`HTTP ${r.status}`);
    article = JSON.parse(r.body);
  } else {
    article = await summary(topic);
    if (!article || article.type === "disambiguation") {
      const best = await search(topic);
      if (best && (!article || best !== article.title)) article = (await summary(best)) || article;
    }
  }
} catch (e) {
  return fail("No article", `${e.message || e}`);
}
if (!article) return log(fmt.color("muted", `Wikipedia has nothing for '${topic}'`));

const link =
  (article.content_urls && article.content_urls.mobile && article.content_urls.mobile.page) ||
  `${base}/wiki/${encodeURIComponent(article.title.replace(/ /g, "_"))}`;

const title = article.title + (article.description ? ` — ${article.description}` : "");
let extract = (article.extract || "").trim();
if (extract.length > MAX_CHARS) extract = extract.slice(0, MAX_CHARS).replace(/\s+\S*$/, "") + "…";

// The article's title, its summary under it; Copy text takes the whole summary.
const ctx = { url: link, copy: `${title}\n${(article.extract || "").trim()}` };
const img = picture(article);
if (img) ctx.image = img;
log(title, extract, ctx);
