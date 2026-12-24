// xkcd.js — the latest xkcd comic (or a given / random one).
// @command
// @desc xkcd comic: xkcd | xkcd <number> | xkcd random; gui xkcd opens a page with its title text
// @usage [random|<number>|comic [<number>|random]]
// @title xkcd
// @icon comic_bubble
// @author Kolahal
// @version 1.10
// @requires 0.5.38
// @widget image 4x2
// @page comic
// @every 6h
// @notify
// @uses internet
// @connects xkcd.com imgs.xkcd.com
// @service xkcd
// @content data
//
// Usage:
//   xkcd                  the latest comic
//   xkcd 2950             that comic
//   xkcd random           a random one
//   xkcd comic            the same as xkcd (or xkcd comic 2950, xkcd comic random)
//   gui xkcd              the latest comic's page
//   gui xkcd comic 2950   that comic's page (or random)
//
// On a timer (no arguments) it logs and notifies only when a new comic is out.
// The comic shows in the log under its title; tap the title to open it on xkcd.com.
// Its widget, once you placed it on the widgets page, shows the latest comic with its number and
// title under it; a tap on it opens its page, and Open on xkcd.com in its menu (a long-press) the
// comic on xkcd.com.
//
// The page shows the comic whole, as tall as its own shape, its title text under it (half the
// joke, which the card leaves out), and links to it on xkcd.com and to its explanation on
// explainxkcd.com. The arrows at the bottom, and a swipe, go to the comic before and the one after
// (none after the latest), and Random to any one. Each asks xkcd.com for that comic once, as
// xkcd <number> does. On the latest comic's page, Refresh or a drag down asks for the latest again.
// With its page switched off on its sheet, the comic goes in the log as xkcd <number> puts it. A
// typed command writes to the log; gui xkcd opens the page.

// What started this run: the widgets page ("widget"), a tap or a menu ("action"), a page's button
// ("page"), its timer ("every"), or you (nil).
const started = event && event.name;
// The widgets page asked for this run: it fills the widget and logs nothing.
const quiet = started === "widget";

// A failure: what didn't work, in the theme's bad color, and why under it. In a run for the
// widget it is an error instead, so the run counts as failed.
const fail = (what, why) => {
  if (quiet) throw new Error([what, why].filter(Boolean).join(": "));
  return log(fmt.color("bad", what), why || undefined);
};

const words = (argline || "").trim().toLowerCase().split(/\s+/).filter(Boolean);
// xkcd comic [<number>|random]: the page, from gui xkcd, a tap on the card or the page's own buttons.
// Typed, or where no page opens, the same comic goes in the log.
const forPage = words[0] === "comic";
const arg = forPage ? words.slice(1).join(" ") : (argline || "").trim().toLowerCase();

// The number of the latest comic, as it was last fetched; null before the first.
const newest = () => Number(store.get("newest")) || null;

// A comic by its number, or the latest without one. A failed request is an error whose first line
// says what failed and the next one why: no network, no such comic, or an error from xkcd.com.
async function comic(num) {
  const url = num ? `https://xkcd.com/${num}/info.0.json` : "https://xkcd.com/info.0.json";
  let r;
  try {
    r = await http.get(url);
  } catch (e) {
    throw new Error(`Can't reach xkcd.com\n${(e && e.message) || e}`);
  }
  if (r.status === 404 && num) throw new Error(`xkcd has no comic #${num}`);
  if (!r.ok) throw new Error(`xkcd.com sent an error\nHTTP ${r.status}`);
  let c = null;
  try {
    c = JSON.parse(r.body);
  } catch (e) {
    // Not a comic: said below.
  }
  if (!c || !c.num) throw new Error("xkcd.com sent something unexpected\nTry again later");
  // A comic to play with, such as #1663, has no picture: its img is the folder alone.
  if (/\/$/.test(c.img || "")) c.img = "";
  if (!num && c.num) store.set("newest", String(c.num));
  return c;
}

// The day a comic came out, as Kolahal writes a day: "Fri 10 Oct 2008", or "Today".
const dayOf = (c) => fmt.day(new Date(Number(c.year), Number(c.month) - 1, Number(c.day), 12).getTime() / 1000);

// The comic's page: the whole comic at its own shape, its title text as a paragraph, and links to
// it and to its explanation. The arrows go to the comic before and the one after, and Random to any
// one; #404 doesn't exist, so the arrows step over it. The page of the latest comic (no number)
// asks for the latest again on Refresh. The texts go whole: the page cuts each where its field
// ends. Returns false where no page opens.
function showPage(c, link, name, latestAsked) {
  const alt = String(c.alt || c.transcript || name).trim() || name;
  const step = (n) => (n === 404 ? n + Math.sign(n - c.num) : n);
  const cards = [];
  if (c.img) {
    cards.push({ kind: "image", fit: "fit", image: String(c.img).replace(/^http:/, "https:"), alt, tap: { url: link, label: "Open on xkcd.com" } });
  }
  if (c.alt) cards.push({ kind: "text", text: String(c.alt) });
  cards.push({
    kind: "list", title: "Links",
    items: [
      { title: "Open on xkcd.com", icon: "open_in_new", tap: { url: link } },
      { title: "Explain", detail: "explainxkcd.com", icon: "help", tap: { url: `https://www.explainxkcd.com/wiki/index.php/${c.num}` } },
    ],
  });
  const p = {
    title: "xkcd",
    subtitle: `#${c.num} ${name}, ${dayOf(c)}`,
    cards,
    buttons: [{ label: "Random", icon: "shuffle", args: "comic random" }],
  };
  const before = step(c.num - 1);
  const after = step(c.num + 1);
  const latest = newest();
  if (c.num > 1) p.previous = { label: `#${before}`, args: `comic ${before}` };
  if (!latest || c.num < latest) p.next = { label: `#${after}`, args: `comic ${after}` };
  if (latestAsked) {
    p.refresh = { args: "comic" };
    p.staleAfter = 6 * 3600;
  }
  return page.show(p);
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
  const [what, ...why] = String((e && e.message) || e).split("\n");
  return fail(what, why.join("\n"));
}

const link = `https://xkcd.com/${c.num}/`;
const name = c.safe_title || c.title || "xkcd";

// The page, in a run you started. Where none opens, the comic goes in the log below.
if (forPage && (started == null || started === "action" || started === "page") && showPage(c, link, name, arg === "")) return;

// Its widget, for the latest comic (no arguments): the whole comic, with its number and title under
// it. Home fetches the picture itself, and only over https. The comic's own words are what a screen
// reader says. A tap opens its page; a long-press shows Open on xkcd.com.
// One without a picture is a card with its title.
if (arg === "" && !forPage) {
  const shown = c.img
    ? { image: String(c.img).replace(/^http:/, "https:"), alt: c.alt || name, caption: `#${c.num} ${name}`, fit: "fit" }
    : { kind: "text", text: name, caption: `#${c.num}, a comic to open on xkcd.com` };
  widget.show({
    icon: "book",
    ...shown,
    tap: { args: "comic", page: "plugin", label: "Read here" },
    menu: [{ label: "Open on xkcd.com", url: link }],
    staleAfter: 6 * 3600,
  });
}
if (quiet) return;

// Runs for the latest comic keep its number. A comic is new when the number kept is another one:
// on the timer, any other comic, and the first one it sees, goes neither in the log nor in a
// notification.
const last = store.get("last");
const isNew = arg === "" && !forPage && last != null && last !== String(c.num);
if (arg === "" && !forPage && last !== String(c.num)) store.set("last", String(c.num));
if (started === "every" && !isNew) return;

// The comic's title and its day, its alt text under it.
log(`#${c.num} ${name}, ${dayOf(c)}`, c.alt, {
  url: link,
  copy: link,
  ...(c.img ? { image: c.img } : {}),
});

// One notification for each new comic.
if (isNew) notify(`xkcd #${c.num}`, name, { url: link });
