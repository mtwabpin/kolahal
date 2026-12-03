// headlines.js — the newest items of one feed you choose, in a widget.
// @title Feed headlines
// @desc The newest items of one feed, set by its url option: a widget
// @author Kolahal
// @version 1.3
// @widget list 4x2
// @every 1h
// @tags news, feed, rss, atom
// @requires 0.5.28
// @option url https://hnrss.org/frontpage The feed's address (RSS or Atom)
//
// Talks to: the feed in its url option.
//
// Its widget, once you placed it on the widgets page, lists the feed's newest items under the
// feed's own title. An item that carries a picture (a thumbnail, an image enclosure) shows it at
// the start of its row. A tap on a row opens that item. Change the feed in the script's sheet
// (Options), or with:
//   script set headlines url https://example.com/feed.xml
//
// It logs no headlines: the widget is what it is for. To read a feed in the log, with unread
// counts, use the feed command.

// The widgets page asked for this run.
const quiet = !!event && event.name === "widget";

// A failure: what didn't work, in the theme's bad colour, and why under it. In a run for the
// widget it is an error instead, so the run counts as failed and the card says so.
const fail = (what, why) => {
  if (quiet) throw new Error(`${what}: ${why}`);
  log(fmt.color("bad", what), why);
};

// Only a placed widget is filled. Until then its timer has nothing to do, so it reads no feed.
const placed = typeof widget !== "undefined" && (quiet || allowed("widget"));
if (!placed) {
  // Say once where the widget is, for a run by hand. Later runs say nothing.
  if (!store.get("told")) {
    store.set("told", "1");
    log(fmt.color("muted", "headlines fills a widget: add it on the widgets page (+ at the top)"));
  }
  return;
}

// A web address, the only kind of link a widget takes.
const web = /^https?:\/\/\S+$/i;

const url = (options.url || "").trim();
if (!web.test(url)) return fail("No headlines", "Set its url option to a feed's address (https://…)");

// After a failure the card keeps the headlines it had.
let xml, feed;
try {
  const r = await http.get(url);
  if (!r.ok) throw new Error(`HTTP ${r.status}`);
  xml = r.body;
  feed = rss.parse(xml);
} catch (e) {
  return fail("No headlines", `Couldn't read the feed: ${e.message || e}`);
}

// A tag's attributes, by lowercase name.
const attrs = (tag) => {
  const a = {};
  for (const m of tag.matchAll(/([\w:-]+)\s*=\s*(?:"([^"]*)"|'([^']*)')/g)) a[m[1].toLowerCase()] = (m[2] ?? m[3]).replace(/&amp;/g, "&").trim();
  return a;
};

// An item's picture: the first https one of a media:thumbnail, an itunes:image, a media:content or
// an enclosure that is an image, or an Atom enclosure link that is. Null when it has none.
const picture = (item) => {
  for (const [tag, name] of item.matchAll(/<(media:thumbnail|media:content|enclosure|itunes:image|link)\b[^>]*>/gi)) {
    const a = attrs(tag);
    const image = /^image\//i.test(a.type || "");
    const src = {
      "media:thumbnail": a.url,
      "media:content": (image || a.medium === "image") && a.url,
      "enclosure": image && a.url,
      "itunes:image": a.href,
      "link": a.rel === "enclosure" && image && a.href,
    }[name.toLowerCase()];
    // A widget takes links up to 2000 characters.
    if (src && src.length <= 2000 && /^https:\/\/\S+$/i.test(src)) return src;
  }
  return null;
};

// The items' pictures, in the feed's order, as rss.parse reads its items. Text in CDATA sections
// and comments is no item to rss.parse ("<item>" quoted in a description), so it goes first.
const pictures = xml.replace(/<!\[CDATA\[[\s\S]*?\]\]>|<!--[\s\S]*?-->/g, "").split(/<(?:item|entry)[\s>]/i).slice(1).map((it) => picture(it.split(/<\/(?:item|entry)>/i)[0]));

// The newest 12 items: a list keeps that many, and shows as many as fit its size.
const items = (feed.items || []).slice(0, 12).map((it, i) => {
  const row = { title: (it.title || "").trim() || "(untitled)" };
  if (pictures[i]) row.image = pictures[i];
  // A row with no web link still shows; a tap on it does nothing.
  const link = (it.link || "").trim();
  if (web.test(link)) row.tap = { url: link };
  return row;
});

// Its timer fills it every hour. It counts as old after two hours: after a run that was missed.
widget.show({ title: (feed.title || "").trim() || "Headlines", icon: "feed", items, empty: "No items", staleAfter: 2 * 3600 });
