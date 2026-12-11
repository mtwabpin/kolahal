// xkcd.js — the latest xkcd comic (or a given / random one).
// @command
// @desc xkcd comic: xkcd | xkcd <number> | xkcd random; gui xkcd opens a page with its title text
// @connects xkcd.com imgs.xkcd.com
// @usage [random|<number>|comic [<number>|random]]
// @title xkcd
// @icon comic_bubble
// @author Kolahal
// @version 1.3
// @requires 0.5.38
// @widget image 4x2
// @page comic
// @every 6h
// @notify
//
// Usage:
//   xkcd                  the latest comic
//   xkcd 2950             that comic
//   xkcd random           a random one
//   xkcd comic            the same as xkcd (or xkcd comic 2950, xkcd comic random)
//   gui xkcd              the latest comic's page
//   gui xkcd comic 2950   that comic's page (or random)
//
// On a timer (no arguments) it notifies only when a new comic is out.
// The comic shows in the log under its title; tap the title to open it on xkcd.com.
// Its widget, once you placed it on the widgets page, shows the latest comic with its number and
// title under it; a tap on it opens the comic on xkcd.com, and Read here in its menu opens its page.
//
// The page shows the comic whole, its title text under it (half the joke, which the card leaves
// out), and links to it on xkcd.com and to its explanation on explainxkcd.com. Its buttons go to
// the comic before, a random one and the one after (left out on the latest). Each asks xkcd.com for
// that comic once, as xkcd <number> does. Pages are in Lab (Plugin pages on Settings' Lab page);
// without them, the comic goes in the log as xkcd <number> puts it. A typed command writes to the
// log; gui xkcd opens the page.

// What started this run: the widgets page ("widget"), a tap or a menu ("action"), a page's button
// ("page"), its timer ("every"), or you (nil).
const started = event && event.name;
// The widgets page asked for this run: it fills the widget and logs nothing.
const quiet = started === "widget";

// A failure: what didn't work, in the theme's bad colour, and why under it. In a run for the
// widget it is an error instead, so the run counts as failed.
const fail = (what, why) => {
  if (quiet) throw new Error(`${what}: ${why}`);
  return log(fmt.color("bad", what), why);
};

const words = (argline || "").trim().toLowerCase().split(/\s+/).filter(Boolean);
// xkcd comic [<number>|random]: the page, from gui xkcd, a menu or the page's buttons. Typed, or
// where no page opens, the same comic goes in the log.
const forPage = words[0] === "comic";
const arg = forPage ? words.slice(1).join(" ") : (argline || "").trim().toLowerCase();

// The number of the latest comic, as it was last fetched; null before the first.
const newest = () => Number(store.get("newest")) || null;

async function comic(num) {
  const url = num ? `https://xkcd.com/${num}/info.0.json` : "https://xkcd.com/info.0.json";
  const r = await http.get(url);
  if (r.status === 404) throw new Error(`xkcd has no comic #${num}`);
  if (!r.ok) throw new Error(`HTTP ${r.status}`);
  const c = JSON.parse(r.body);
  if (!num && c.num) store.set("newest", String(c.num));
  return c;
}

// The comic's page: the whole comic, its title text, links to it and to its explanation, and
// buttons to the comic before, a random one and the one after. #404 doesn't exist, so the buttons
// step over it. Returns false where no page opens.
function showPage(c, link, name) {
  const date = `${c.year}-${String(c.month).padStart(2, "0")}-${String(c.day).padStart(2, "0")}`;
  const cut = (t, n) => (t.length > n ? t.slice(0, n - 1) + "…" : t);
  const alt = String(c.alt || c.transcript || name).trim() || name;
  const step = (n) => (n === 404 ? n + Math.sign(n - c.num) : n);
  const cards = [];
  if (c.img) {
    cards.push({
      kind: "image", size: "4x4", fit: "fit",
      image: String(c.img).replace(/^http:/, "https:"),
      alt: cut(alt, 200),
      caption: cut(`#${c.num} ${name}`, 60),
    });
  }
  if (c.alt) cards.push({ kind: "text", size: "4x2", text: cut(String(c.alt), 500), caption: date });
  cards.push({
    kind: "list", size: "4x2",
    items: [
      { title: "Open on xkcd.com", icon: "open_in_new", tap: { url: link } },
      { title: "Explain", detail: "explainxkcd.com", icon: "help", tap: { url: `https://www.explainxkcd.com/wiki/index.php/${c.num}` } },
    ],
  });
  const buttons = [];
  if (c.num > 1) buttons.push({ label: "Previous", icon: "chevron_left", args: `comic ${step(c.num - 1)}` });
  buttons.push({ label: "Random", icon: "shuffle", args: "comic random" });
  const latest = newest();
  if (!latest || c.num < latest) buttons.push({ label: "Next", icon: "chevron_right", args: `comic ${step(c.num + 1)}` });
  return page.show({ title: "xkcd", subtitle: cut(`#${c.num} ${name}, ${date}`, 80), cards, buttons });
}

let c;
try {
  if (arg === "random") {
    // On the page, the latest comic's number as it was last fetched saves a request.
    const top = (forPage && newest()) || (await comic(null)).num;
    let n = 1 + Math.floor(Math.random() * top);
    if (n === 404) n = 405; // #404 famously does not exist
    c = await comic(n);
  } else if (/^\d+$/.test(arg) && forPage && newest() && parseInt(arg, 10) > newest()) {
    // Past the latest known, as Next is after a new comic is out: that one, or the latest.
    c = await comic(parseInt(arg, 10)).catch(() => comic(null));
  } else if (/^\d+$/.test(arg)) {
    c = await comic(parseInt(arg, 10));
  } else if (arg === "") {
    c = await comic(null);
  } else {
    return log(fmt.color("muted", "Usage: xkcd | xkcd <number> | xkcd random | xkcd comic [<number>]"));
  }
} catch (e) {
  return fail("No comic", `${e.message || e}`);
}

const link = `https://xkcd.com/${c.num}/`;
const name = c.safe_title || c.title || "xkcd";

// The page, in a run you started. Where none opens, the comic goes in the log below.
if (forPage && (started == null || started === "action" || started === "page") && showPage(c, link, name)) return;

// Its widget, for the latest comic (no arguments): the whole comic, with its number and title under
// it. Home fetches the picture itself, and only over https. The comic's own words are what a screen
// reader says. A long-press shows Read here, which opens its page.
if (typeof widget !== "undefined" && arg === "" && !forPage && c.img) {
  widget.show({
    icon: "book",
    image: String(c.img).replace(/^http:/, "https:"),
    alt: c.alt || name,
    caption: `#${c.num} ${name}`,
    fit: "fit",
    tap: { url: link, label: "Open on xkcd.com" },
    menu: [{ label: "Read here", args: "comic" }],
    staleAfter: 6 * 3600,
  });
}
if (quiet) return;

// The comic's title, its alt text under it.
log(`#${c.num} ${name} (${c.year}-${String(c.month).padStart(2, "0")}-${String(c.day).padStart(2, "0")})`, c.alt, {
  url: link,
  copy: link,
  image: c.img,
});

// Background runs: notify once per new comic.
if (arg === "" && !forPage) {
  const last = store.get("last");
  if (last !== String(c.num)) {
    store.set("last", String(c.num));
    if (last != null) notify(`xkcd #${c.num}`, name, { url: link });
  }
}
