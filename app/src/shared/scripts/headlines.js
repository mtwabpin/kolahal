// headlines.js — the newest items of one feed you choose, in a widget, and a page of more.
// @title Feed headlines
// @desc The newest items of one feed, set by its url option: a widget, and a page of all its items with pictures
// @author Kolahal
// @version 1.11
// @widget list 4x2
// @page items
// @every 1h
// @tags news, feed, rss, atom
// @requires 0.5.38
// @option url https://hnrss.org/frontpage The feed's address (RSS or Atom)
// @uses internet
// @connects *
//
// Talks to: the feed in its url option.
//
// Its widget, once you placed it on the widgets page, lists the feed's newest items under the
// feed's own title. An item that carries a picture (a thumbnail, an image enclosure, a picture in
// its text) shows it at the start of its row. A tap on a row opens that item, and a tap elsewhere on
// the card opens its page. Change the feed in the plugin's sheet (Options), or with:
//   plugin set headlines url https://example.com/feed.xml
//
// Its page (gui headlines, or a tap on the card) shows every item of the feed, up to 60, each with
// its picture, its author and how old it is; a tap on one opens it, and Refresh, or a drag down,
// reads the feed again. Run by hand (plugin run headlines items), or where no page opens, the items
// go in the log, each opening its item.
//
// Otherwise it logs no headlines: the widget is what it is for. To read a feed in the log, with
// unread counts, use the feed command.

// What started this run: the widgets page ("widget"), a tap or a menu ("action"), a page's button
// ("page"), its timer ("every"), or you (nil).
const started = event && event.name;
// The widgets page asked for this run.
const quiet = started === "widget";
// The page was asked for: gui headlines, a tap on the card or the page's Refresh.
const forPage = (args || [])[0] === "items" && (started == null || started === "action" || started === "page");

// A failure: what didn't work, in the theme's bad color, and why under it. In a run for the
// widget it is an error instead, so the run counts as failed and the card says so.
const fail = (what, why) => {
  if (quiet) throw new Error(`${what}: ${why}`);
  log(fmt.color("bad", what), why);
};

// A web address, the only kind of link a widget takes.
const web = /^https?:\/\/\S+$/i;

const MONTHS = ["jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"];

// How old an item is, for the end of its row: "2 h" from its time; for a date Kolahal couldn't read,
// "2 h" where it has a time and a year, else its day ("Thu 10 Dec") where it has a day and a month
// ("Thursday, 10 December"); null without either.
function age(it) {
  if (it.time != null) return fmt.ago(it.time);
  const date = (it.date || "").trim();
  const now = Date.now();
  const t = Date.parse(date);
  // A date without a year can read as one long past: only a time in the last five years counts.
  if (Number.isFinite(t) && t > now - 5 * 365 * 86400000 && t < now + 86400000) return fmt.ago(t / 1000);
  const m = date.toLowerCase().match(/(\d{1,2})\s+([a-z]{3})[a-z]*\.?(?:,?\s+(\d{4}))?/) ||
    date.toLowerCase().match(/([a-z]{3})[a-z]*\.?\s+(\d{1,2})(?:,?\s+(\d{4}))?/);
  if (!m) return null;
  const [day, month] = /\d/.test(m[1]) ? [Number(m[1]), MONTHS.indexOf(m[2])] : [Number(m[2]), MONTHS.indexOf(m[1])];
  if (month < 0 || day < 1 || day > 31) return null;
  // Without a year, the day is this year's, or last year's when this year's is still to come.
  const year = Number(m[3]) || new Date(now).getFullYear();
  let at = new Date(year, month, day, 12);
  if (!m[3] && at.getTime() > now + 86400000) at = new Date(year - 1, month, day, 12);
  return fmt.day(at.getTime() / 1000);
}

// An item as a row: its title, its picture, a tap opening it. On the page, its author under it and
// how old it is at its end ("2 h"); an item whose date can't be read at all has the date as the
// feed wrote it under it instead.
const row = (it, more) => {
  const r = { title: (it.title || "").trim() || "(untitled)" };
  // An item's picture is an https address. A widget takes links up to 2000 characters.
  if (it.image && it.image.length <= 2000) r.image = it.image;
  if (more) {
    const when = age(it);
    const detail = [(it.author || "").trim(), when ? "" : (it.date || "").trim()].filter(Boolean).join(" · ");
    if (detail) r.detail = detail;
    if (when) r.trailing = when;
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

// The card: the newest 12 items, as many as a card's list keeps; it shows as many as fit its size.
// Its timer fills it every hour. It counts as old after two hours: after a run that was missed. A
// tap on the card, beside its rows, opens its page.
const card = (feed) => ({
  title: (feed.title || "").trim() || "Headlines", icon: "feed",
  items: (feed.items || []).slice(0, 12).map((it) => row(it, false)), empty: "No items",
  tap: { args: "items", page: "plugin", label: "Show all items" },
  staleAfter: 2 * 3600,
});

// The page: the feed's items in one list, as the feed orders them, up to the 60 a page's list
// keeps. A placed card shows the same reading, so after the feed changed, opening the page brings
// the card up to date too. Where no page opens, each is a line in the log, opening its item.
if (forPage) {
  const url = (options.url || "").trim();
  if (!web.test(url)) return log(fmt.color("bad", "No headlines"), "Set its url option to a feed's address (https://…)");
  let feed;
  try {
    feed = await readFeed(url);
  } catch (e) {
    return log(fmt.color("bad", "No headlines"), e.message);
  }
  if (allowed("widget")) widget.show(card(feed));
  const name = (feed.title || "").trim() || "Headlines";
  const items = (feed.items || []).slice(0, 60);
  const host = (url.match(/^https?:\/\/([^/?#]+)/i) || [])[1] || "";
  // Refresh and a drag down read the feed again; after an hour the page says its age.
  const shown = page.show({
    title: name,
    subtitle: [host, items.length === 1 ? "1 item" : `${items.length} items`].filter(Boolean).join(", "),
    cards: [{ kind: "list", items: items.map((it) => row(it, true)), empty: "No items" }],
    refresh: { args: "items" },
    staleAfter: 3600,
  });
  if (shown) return;
  if (!items.length) return log(fmt.color("muted", `No items in ${name}`));
  // The log takes the newest 24, a line each.
  const logged = items.slice(0, 24);
  log(name, `The newest ${logged.length}`);
  for (const it of logged) {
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

widget.show(card(feed));
