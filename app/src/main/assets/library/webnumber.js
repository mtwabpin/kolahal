// webnumber.js — one number from any JSON address, in a widget: a price, a count, a sensor at home.
// It keeps the last readings, for a page.
// @title Web number
// @desc One number from a JSON address, set by its url and path options: a widget, and a page of its last readings
// @connects *
// @author Kolahal
// @version 1.3
// @widget stat 2x1
// @page history
// @every 1h
// @tags json, number, api, sensor
// @requires 0.5.38
// @option url "" The address of a JSON document (https://…)
// @option path "" Where the number is in it, such as data.price or items.0.count
// @option label "" What to call the number; empty: the last word of the path
//
// Talks to: the address in its url option.
//
// Its widget, once you placed it on the widgets page, shows the number large, with its label
// under it. A tap opens the address; History in its menu (a long-press) opens its page. Set it up
// in the plugin's sheet (Options), or with:
//   plugin set webnumber url https://api.coingecko.com/api/v3/simple/price?ids=bitcoin&vs_currencies=usd
//   plugin set webnumber path bitcoin.usd
//   plugin set webnumber label BTC
//
// The path names the keys from the top of the document, with dots between them. A number picks
// an item of a list, counted from 0. An empty path means the document itself is the number.
// It logs no number: the widget is what it is for.
//
// Usage:
//   gui webnumber                the page of the first card's readings
//   gui webnumber history 2      the page of the second card's
//
// It keeps each card's last 60 readings with their times (2.5 days at one an hour), at most one in
// 10 minutes. gui webnumber, or History in a card's menu, opens a page of them: the number now with
// the lowest, highest and average of those kept, and a line of them all. Refresh asks the address
// again. Pages are in Lab (Plugin pages on Settings' Lab page); without them it writes the same
// figures in the log.

// The widgets page asked for this run.
const quiet = !!event && event.name === "widget";
// history [<card>]: the page of a card's readings, from gui webnumber or a card's menu. The card's
// number is its place among this plugin's widgets: 1 for the first.
const paged = (args[0] || "").toLowerCase() === "history";
const here = (event && event.instance) || "1";
const card = paged && /^\d+$/.test(args[1] || "") && !(event && event.instance) ? args[1] : here;
// The card's name and the page's title: the same words as its @title line.
const TITLE = "Web number";

// A failure: what didn't work, in the theme's bad color, and why under it. In a run for the
// widget it is an error instead, so the run counts as failed and the card says so.
// For the page it is the page's one card, so a page that opens loading says why.
const fail = (what, why) => {
  if (quiet) throw new Error(`${what}: ${why}`);
  if (paged && page.show({ title: TITLE, cards: [{ kind: "text", size: "4x1", text: `${what}: ${why}` }] })) return;
  log(fmt.color("bad", what), why);
};

// Only a placed widget is filled. Until then its timer has nothing to do, so it asks no site.
const placed = quiet || allowed("widget");
if (!placed && !paged) {
  // Say once where the widget is, for a run by hand. Later runs say nothing.
  if (!store.get("told")) {
    store.set("told", "1");
    log(fmt.color("muted", "webnumber fills a widget: add it on the widgets page (+ at the top)"));
  }
  return;
}

// Each card's options, kept for the page: a page's button runs with the first card's options, so
// the page of another card reads that card's from here. They are written only when they changed.
let settings = { url: options.url, path: options.path, label: options.label };
const mine = JSON.stringify(settings);
if (store.get(`card.${here}`) !== mine) store.set(`card.${here}`, mine);
if (card !== here) {
  try {
    settings = JSON.parse(store.get(`card.${card}`) || "null") || settings;
  } catch (e) {
    // Unreadable: the first card's stay.
  }
}
const url = (settings.url || "").trim();
const path = (settings.path || "").trim();
const named = (settings.label || "").trim();

// Not set up yet. This is no failure, so the card says what to set. It has no tap of its own, so
// a tap on it runs this again.
if (url === "") {
  if (paged) return fail("No address", "plugin set webnumber url https://…");
  widget.show({ title: TITLE, icon: "bolt", value: "–", label: "Set its url option, then tap here" });
  return;
}
if (!/^https?:\/\/\S+$/i.test(url)) return fail("No number", "Its url option must be a web address (https://…)");

// After a failure the card keeps the number it had.
let r;
try {
  // Kept for 10 minutes: changing the path or the label then asks the site nothing new. The
  // page's Refresh asks again.
  r = event && event.name === "page" ? await http.get(url) : await http.cached(url, 600);
} catch (e) {
  return fail("No number", `Network error: ${e.message || e}`);
}
if (!r.ok) return fail("No number", `The address answered HTTP ${r.status}`);

let found;
try {
  found = JSON.parse(r.body);
} catch (e) {
  return fail("No number", "The address didn't send JSON");
}

// Walk the path from the top of the document: "data.price", or "items.0.count" for a list's item.
// Only the document's own keys count, so a name such as "constructor" finds nothing.
const keys = path.split(".").map((k) => k.trim()).filter(Boolean);
for (const key of keys) {
  const own = found != null && typeof found === "object" && Object.prototype.hasOwnProperty.call(found, key);
  found = own ? found[key] : undefined;
}

// Only a number or a text can be shown as one value: not a list, and not an object.
if (typeof found !== "number" && typeof found !== "string") {
  // The whole document, and it isn't a number: the path isn't set yet.
  if (keys.length === 0) {
    if (paged) return fail("No number", "plugin set webnumber path data.price");
    widget.show({ title: TITLE, icon: "bolt", value: "–", label: "Set its path option, then tap here" });
    return;
  }
  // What is there instead, for the failure's line.
  let what = String(found);
  if (found === undefined) what = "nothing";
  else if (Array.isArray(found)) what = "a list";
  else if (found !== null && typeof found === "object") what = "an object";
  return fail("No number", `At ${path} there is ${what}`);
}

// 67123.456 -> "67,123.46": at most 2 decimals from 1 up, and 4 digits under 1. Commas group the
// digits from 10,000 up, so a year stays "2026".
function shown(n) {
  if (!Number.isFinite(n)) return String(n);
  const rounded = String(Math.abs(n) < 1 ? Number(n.toPrecision(4)) : Number(n.toFixed(2)));
  // A very large or very small number is written with an exponent: it stays as it is.
  if (/e/i.test(rounded)) return rounded;
  const [int, frac] = rounded.split(".");
  const grouped = int.replace("-", "").length > 4 ? int.replace(/\B(?=(\d{3})+(?!\d))/g, ",") : int;
  return frac ? `${grouped}.${frac}` : grouped;
}

// Many sites send a number as text ("67123.4"). Other text shows as it is.
const text = typeof found === "string" ? found.trim() : "";
const value = typeof found === "number" ? shown(found) : text !== "" && Number.isFinite(Number(text)) ? shown(Number(text)) : text;

// Its label: the label option, or else the last word of the path ("price" for data.price).
const last = keys.slice().reverse().find((k) => !/^\d+$/.test(k)) || "";

const label = named || last;
const number = typeof found === "number" ? found : text !== "" && Number.isFinite(Number(text)) ? Number(text) : null;

// The card's last 60 readings, [[seconds, number], …], at most one in 10 minutes: the address is
// kept that long anyway. A new address or path starts them again.
const sig = `${url} ${path}`;
let kept = [];
try {
  const was = JSON.parse(store.get(`readings.${card}`) || "null");
  if (was && was.sig === sig && Array.isArray(was.list)) kept = was.list.filter((k) => Array.isArray(k) && Number.isFinite(k[1]));
} catch (e) {
  kept = [];
}
const nowSec = Math.floor(Date.now() / 1000);
if (number != null && Number.isFinite(number) && !(kept.length && nowSec - kept[kept.length - 1][0] < 600)) {
  kept = kept.concat([[nowSec, number]]).slice(-60);
  store.set(`readings.${card}`, JSON.stringify({ sig, list: kept }));
}

// A tap opens the address, and History in its menu opens the page of this card. Its timer fills it
// every hour, and it counts as old after two hours: after a run that was missed. A page's run for
// another card leaves this one alone.
if (card === here) {
  widget.show({
    title: TITLE, icon: "bolt", value, label, tap: { url, label: "Open the address" },
    menu: [{ label: "History", args: `history ${card}` }],
    staleAfter: 2 * 3600,
  });
}
if (!paged) return;

// The page: the number now with the lowest, highest and average kept, and a line of them all.
const numbers = kept.map(([, n]) => n);
const low = numbers.length ? shown(Math.min(...numbers)) : "–";
const high = numbers.length ? shown(Math.max(...numbers)) : "–";
const average = numbers.length ? shown(numbers.reduce((a, b) => a + b, 0) / numbers.length) : "–";
const MONTHS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];
const when = (sec) => {
  const d = new Date(sec * 1000);
  return `${d.getDate()} ${MONTHS[d.getMonth()]} ${String(d.getHours()).padStart(2, "0")}:${String(d.getMinutes()).padStart(2, "0")}`;
};
const shownPage = page.show({
  title: TITLE,
  subtitle: `${label || "The number"}, ${kept.length} reading${kept.length === 1 ? "" : "s"} kept`,
  cards: [
    {
      kind: "stat", size: "4x1", icon: "bolt", value, label: label || "Now",
      more: [{ value: low, label: "lowest" }, { value: high, label: "highest" }, { value: average, label: "average" }],
    },
    kept.length >= 2
      ? {
        kind: "chart", size: "4x4", style: "line", points: numbers,
        labels: [when(kept[0][0]), "Now"],
        summary: `${kept.length} readings from ${when(kept[0][0])}: lowest ${low}, highest ${high}, now ${value}.`,
      }
      : { kind: "text", size: "4x1", text: number == null ? "Only numbers are kept: this is text." : "It keeps a reading each run: the line starts with the next one." },
  ],
  buttons: [{ label: "Refresh", icon: "refresh", args: `history ${card}` }],
});
if (!shownPage) {
  log(label || TITLE, fmt.stats([[value, "now"], [low, "lowest"], [high, "highest"], [average, "average"]]), { url });
}
