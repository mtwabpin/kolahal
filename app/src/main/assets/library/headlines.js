// headlines.js — the newest items of one feed you choose, in a widget, and a page of more.
// @title Feed headlines
// @desc The newest items of one feed, set by its url option: a widget, and a page of 24 with pictures
// @connects *
// @author Kolahal
// @version 1.7
// @widget list 4x2
// @page items
// @every 1h
// @tags news, feed, rss, atom
// @requires 0.5.38
// @option url https://hnrss.org/frontpage The feed's address (RSS or Atom)
//
// Talks to: the feed in its url option.
//
// Its widget, once you placed it on the widgets page, lists the feed's newest items under the
// feed's own title. An item that carries a picture (a thumbnail, an image enclosure, a picture in
// its text) shows it at the start of its row. A tap on a row opens that item. Change the feed in the
// plugin's sheet (Options), or with:
//   plugin set headlines url https://example.com/feed.xml
//
// Its page (gui headlines, or All items in the card's menu) shows the newest 24 items, each with
// its picture, its date and its author; a tap on one opens it, and Refresh reads the feed again.
// Pages are in Lab (Plugin pages on Settings' Lab page). Run by hand (plugin run headlines items),
// or where no page opens, the items go in the log, each opening its item.
//
// Otherwise it logs no headlines: the widget is what it is for. To read a feed in the log, with
// unread counts, use the feed command.

// What started this run: the widgets page ("widget"), a tap or a menu ("action"), a page's button
// ("page"), its timer ("every"), or you (nil).
const started = event && event.name;
// The widgets page asked for this run.
const quiet = started === "widget";
// The page was asked for: gui headlines, the card's menu or the page's Refresh.
const forPage = (args || [])[0] === "items" && (started == null || started === "action" || started === "page");

// A failure: what didn't work, in the theme's bad color, and why under it. In a run for the
// widget it is an error instead, so the run counts as failed and the card says so.
const fail = (what, why) => {
  if (quiet) throw new Error(`${what}: ${why}`);
  log(fmt.color("bad", what), why);
};

// A web address, the only kind of link a widget takes.
const web = /^https?:\/\/\S+$/i;

// "11 Dec, 14:05" in the phone's time, or the date as the feed wrote it.
const MONTHS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];
const when = (it) => {
  if (it.time == null) return (it.date || "").trim();
  const d = new Date(it.time * 1000);
  return `${d.getDate()} ${MONTHS[d.getMonth()]}, ${String(d.getHours()).padStart(2, "0")}:${String(d.getMinutes()).padStart(2, "0")}`;
};

// An item as a row: its title, its picture, its date and author under it, a tap opening it.
const row = (it, more) => {
  const r = { title: (it.title || "").trim() || "(untitled)" };
  // An item's picture is an https address. A widget takes links up to 2000 characters.
  if (it.image && it.image.length <= 2000) r.image = it.image;
  if (more) {
    const detail = [when(it), (it.author || "").trim()].filter(Boolean).join(" · ");
    if (detail) r.detail = detail;
  }
  // A row with no web link still shows; a tap on it does nothing.
  const link = (it.link || "").trim();
  if (web.test(link)) r.tap = { url: link };
  return r;
};

// The feed at [url], read and parsed. A failure throws "Couldn't read the feed" and why.
async function readFeed(url) {
  try {
    const r = await http.get(url);
    if (!r.ok) throw new Error(`HTTP ${r.status}`);
    return rss.parse(r.body);
  } catch (e) {
    throw new Error(`Couldn't read the feed: ${e.message || e}`);
  }
}

// The page: the feed's newest 24 items, 12 to a list, the newest first. Where no page opens, each
// is a line in the log, opening its item.
if (forPage) {
  const url = (options.url || "").trim();
  if (!web.test(url)) return log(fmt.color("bad", "No headlines"), "Set its url option to a feed's address (https://…)");
  let feed;
  try {
    feed = await readFeed(url);
  } catch (e) {
    return log(fmt.color("bad", "No headlines"), e.message);
  }
  const name = (feed.title || "").trim() || "Headlines";
  const items = (feed.items || []).slice(0, 24);
  const cards = [{ kind: "list", size: "4x4", items: items.slice(0, 12).map((it) => row(it, true)), empty: "No items" }];
  if (items.length > 12) cards.push({ kind: "list", size: "4x4", items: items.slice(12).map((it) => row(it, true)) });
  const host = (url.match(/^https?:\/\/([^/?#]+)/i) || [])[1] || "";
  const shown = page.show({
    title: name,
    subtitle: [items.length === 1 ? "1 item" : `${items.length} items`, host].filter(Boolean).join(" · "),
    cards,
    buttons: [{ label: "Refresh", icon: "refresh", args: "items" }],
  });
  if (shown) return;
  if (!items.length) return log(fmt.color("muted", `No items in ${name}`));
  log(name, `The newest ${items.length}`);
  for (const it of items) {
    const link = (it.link || "").trim();
    log((it.title || "").trim() || "(untitled)", web.test(link) ? { url: link, gap: true } : { gap: true });
  }
  return;
}

// Only a placed widget is filled. Until then its timer has nothing to do, so it reads no feed.
const placed = quiet || allowed("widget");
if (!placed) {
  // Say once where the widget is, for a run by hand. Later runs say nothing.
  if (!store.get("told")) {
    store.set("told", "1");
    log(fmt.color("muted", "headlines fills a widget: add it on the widgets page (+ at the top)"));
  }
  return;
}

const url = (options.url || "").trim();
if (!web.test(url)) return fail("No headlines", "Set its url option to a feed's address (https://…)");

// After a failure the card keeps the headlines it had.
let feed;
try {
  feed = await readFeed(url);
} catch (e) {
  return fail("No headlines", e.message);
}

// The newest 12 items: a list keeps that many, and shows as many as fit its size.
const items = (feed.items || []).slice(0, 12).map((it) => row(it, false));

// Its timer fills it every hour. It counts as old after two hours: after a run that was missed. A
// long-press shows All items, which opens its page.
widget.show({
  title: (feed.title || "").trim() || "Headlines", icon: "feed", items, empty: "No items",
  menu: [{ label: "All items", args: "items" }],
  staleAfter: 2 * 3600,
});
