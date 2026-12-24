// quote.js — a random quote from ZenQuotes (free, no key; ~5 requests / 30 s).
// @command
// @desc A random quote; long-press to copy it; gui quote shows the last one whole
// @usage
// @title Quote of the day
// @icon quote
// @author Kolahal
// @version 1.4
// @requires 0.5.38
// @widget text 2x2
// @page show
// @at 08:00
// @notify
// @uses internet
// @connects zenquotes.io
// @service ZenQuotes
// @terms https://docs.zenquotes.io/terms-and-conditions/
// @content data
//
// Usage:
//   quote                 a new quote in the log (long-press it to copy it)
//   quote new             the same (what the page's New quote runs)
//   quote show            the last quote again, without asking for a new one
//   gui quote             the last quote's page
//
// At its daily time it also sends the quote as a notification. Its widget, once you placed it on
// the widgets page, shows the last quote, and asks for a new one itself only when the last is over a
// day old; a tap on it opens its page, and New quote in its menu (a long-press) asks for a new one.
//
// The page shows the whole quote, which the card may cut, with its author under it, and New quote
// at the bottom asks for another, which the card shows too. With its page switched off on its
// sheet, the quote goes in the log. A typed command writes to the log; gui quote opens the page.

// What started this run: the widgets page ("widget"), a tap or a menu ("action"), a page's button
// ("page"), its daily time ("at"), or you (nil).
const started = event && event.name;
const cmd = (argline || "").trim().toLowerCase();
if (cmd !== "" && cmd !== "new" && cmd !== "show") {
  return log(fmt.color("muted", "Usage: quote | quote new | quote show"));
}

// A run that fills the widget and logs nothing: the widgets page's, and New quote in the card's menu.
const quiet = started === "widget" || (started === "action" && cmd === "new");
// A run that opens the page or changes it: gui quote and a tap on the card (show), the page's New
// quote (new). Typed, page.show opens nothing and the quote goes in the log.
const forPage = (cmd === "show" && (started == null || started === "action" || started === "page"))
  || (cmd === "new" && (started == null || started === "page"));

// A failure: what didn't work, in the theme's bad colour, and why under it. In a quiet run it is
// an error instead, so the run counts as failed and the card says so.
const fail = (what, why) => {
  if (quiet) throw new Error(`${what}: ${why}`);
  return log(fmt.color("bad", what), why);
};

// Over its limit ZenQuotes still answers HTTP 200: a "quote" by zenquotes.io that says so.
const NOTICE = "zenquotes.io";

// The quote the widget shows, kept so that its page and every card show the same one:
// { text, author, source, at }, at being when it came, in ms (none up to 1.3).
const kept = () => {
  try {
    const q = JSON.parse(store.get("quote") || "null");
    return q && q.text && q.author !== NOTICE ? q : null;
  } catch (e) {
    return null;
  }
};

// show: the kept quote. The widgets page asks each hour: it gets the kept quote too, until that is
// over a day old (25 hours, as the daily run may come up to an hour late). Anything else, or before
// there is one: a new quote from ZenQuotes, kept for the widget and its page.
let quote = cmd === "show" || started === "widget" ? kept() : null;
if (started === "widget" && quote && !(Date.now() - quote.at < 25 * 3600000)) quote = null;
const fresh = !quote;
if (fresh) {
  let r;
  try {
    r = await http.get("https://zenquotes.io/api/random");
  } catch (e) {
    return fail("No quote", `Network error: ${e.message || e}`);
  }
  if (!r.ok) return fail("No quote", `ZenQuotes answered HTTP ${r.status}`);

  let q;
  try {
    q = JSON.parse(r.body)[0];
  } catch (e) {
    return fail("No quote", "ZenQuotes sent something unexpected");
  }
  if (!q || !q.q) return fail("No quote", "ZenQuotes sent an empty answer");
  if (q.a === NOTICE) return fail("No quote", "ZenQuotes has had too many requests\nTry again in a minute");
  quote = { text: q.q.trim(), author: String(q.a || "").trim() || "Unknown", source: "ZenQuotes", at: Date.now() };
  store.set("quote", JSON.stringify(quote));
}

// Its widget: the quote, and who said it under it. No quotation marks: the badge's icon says it is
// a quote. A tap opens the page with the whole quote; New quote in its menu asks for another.
if ((fresh || started === "widget") && typeof widget !== "undefined") {
  widget.show({
    icon: "quote",
    text: quote.text,
    caption: quote.author,
    tap: { args: "show", page: "plugin", label: "Show the whole quote" },
    menu: [{ label: "New quote", args: "new" }],
  });
}
if (quiet) return;

// The page: the whole quote, its author under it, and New quote at the bottom.
if (forPage && page.show({
  title: "Quote of the day",
  subtitle: `From ${quote.source || "ZenQuotes"}`,
  cards: [{ kind: "text", text: quote.text, caption: quote.author }],
  buttons: [{ label: "New quote", icon: "refresh", args: "new" }],
})) return;

log(fmt.italic(`“${quote.text}”`), `— ${quote.author}`, { copy: `“${quote.text}” — ${quote.author}` });

// Typed, the quote is on screen; at its daily time, the notification is the point.
if (started === "at") notify(quote.author, quote.text);
