// exchange.js — currency conversion with daily rates from open.er-api.com (no key).
// @command
// @desc Convert currency: exchange [amount] <from> [to…] (e.g. exchange 100 usd inr eur); gui exchange shows the rates
// @usage [<amount>] <from> [<to…>]
// @title Currency converter
// @icon currency_exchange
// @author Kolahal
// @version 1.5
// @requires 0.5.38
// @widget list 2x2
// @page rates
// @every 6h
// @option from USD Default currency to convert from
// @option to "EUR GBP INR JPY" Default currencies to convert to
// @uses internet
// @connects open.er-api.com
// @service ExchangeRate-API
// @terms https://www.exchangerate-api.com/terms
// @content data
//
// Usage:
//   exchange 100 usd inr       100 US dollars in Indian rupees
//   exchange usd inr eur       1 USD in INR and EUR
//   exchange 50 eur            50 EUR in USD
//   exchange 12,50 eur usd     a comma before one or two last digits is a decimal comma
//   exchange                   its from and to options: USD -> EUR, GBP, INR, JPY to start with
//   gui exchange               the page of its from and to options' rates
//   gui exchange rates 100 usd inr eur   the page of 100 USD in INR and EUR
//
// Rates update once a day, so a timer more often than every few hours is wasted. On its timer it
// fills its widget and logs nothing.
// Its widget, once you placed it on the widgets page, lists what one unit of its from option is
// in each of its to options. A tap on it opens its page.
//
// The page lists each currency of its to options with what the amount is in it, and the rate for
// one unit under it when the amount isn't 1. The amount and the currency it converts from are in
// the line under its title, and the day of the rates at the end of the list. Change, at the
// bottom, asks for another amount and other currencies; the card keeps its options. A drag down at
// the top looks for newer rates: an answer is kept for an hour, as the service limits requests.
// With its page switched off on its sheet, a tap logs the rates, as exchange does. A typed command
// writes to the log; gui exchange opens the page.

// What started this run: the widgets page ("widget"), a tap ("action"), a page's button or form
// ("page"), its timer, or you (nil).
const started = event && event.name;

// The widgets page asked for this run: it fills the widget and logs nothing.
const quiet = started === "widget";
// Its timer logs no rates either; it does say when a request fails.
const onTimer = started === "every";

// A failure: what didn't work, in the theme's bad colour, and why under it. In a run for the
// widget it is an error instead, so the run counts as failed.
const fail = (what, why) => {
  if (quiet) throw new Error(`${what}: ${why}`);
  return log(fmt.color("bad", what), why);
};

let words = (argline || "").trim().split(/\s+/).filter(Boolean);
// rates [amount] [from] [to…]: the page, from gui exchange, a tap on the card, and the page's own
// Refresh and Change. Typed, it writes to the log as exchange does.
const rates = words.length > 0 && words[0].toLowerCase() === "rates";
if (rates) words.shift();
const forPage = rates && (started == null || started === "action" || started === "page");
// The page's Change: the form's values take the words' place.
const values = event && event.values;
if (rates && values) {
  words = [String(values.amount), String(values.from || ""), ...String(values.to || "").split(/[\s,]+/)].filter(Boolean);
}
// No arguments at all: the run that fills the widget, and the page of its options. "exchange 50"
// is not one.
const bare = words.length === 0;

// An amount as typed: "1250.5", "1,250.50", and the way much of Europe writes them: "12,50" or
// "1.250,50". A comma before one or two last digits, or after a lone 0, is a decimal comma, and then
// points split the thousands.
function amountOf(s) {
  const m = /^(\d*|[1-9]\d{0,2}(?:\.\d{3})+),(\d\d?)$/.exec(s) || /^(0),(\d+)$/.exec(s);
  return parseFloat(m ? `${m[1].replace(/\./g, "")}.${m[2]}` : s.replace(/,/g, ""));
}

let amount = 1;
if (words.length > 0 && /^[\d.,]+$/.test(words[0])) amount = amountOf(words.shift());
if (!isFinite(amount)) {
  if (values) return form.error("That amount isn't a number", "amount");
  return fail("No conversion", "That amount isn't a number");
}

const codes = words.map((w) => w.toUpperCase());
const optionCodes = (s) => (s || "").trim().split(/[\s,]+/).filter(Boolean).map((w) => w.toUpperCase());
if (codes.some((c) => !/^[A-Z]{3}$/.test(c))) {
  if (values) {
    const field = /^[A-Z]{3}$/.test(codes[0] || "") ? "to" : "from";
    return form.error("A currency is three letters, such as EUR", field);
  }
  return log(fmt.color("muted", "Usage: exchange [amount] <from> [to…], e.g. exchange 100 usd inr"));
}
const background = codes.length === 0;
const from = codes[0] || optionCodes(options.from)[0] || "USD";
let targets = codes.slice(1);
if (targets.length === 0 && background) targets = optionCodes(options.to).filter((c) => c !== from);
if (targets.length === 0) targets = [from === "USD" ? "EUR" : "USD"];

// An answer, decoded: null when it is neither rates nor the service's own error.
function read(body) {
  try {
    const d = JSON.parse(body);
    return d && d.result && (d.result !== "success" || d.rates) ? d : null;
  } catch (e) {
    return null;
  }
}

let r;
let data;
try {
  // The rates change once a day, and the service stops answering for a while after many requests.
  const url = `https://open.er-api.com/v6/latest/${from}`;
  r = await http.cached(url, 3600);
  data = read(r.body);
  // A kept answer that can't be read is asked for again.
  if (!data && r.cached) {
    r = await http.cached(url, 0);
    data = read(r.body);
  }
} catch (e) {
  return fail("No rates", `Network error: ${e.message || e}`);
}
if (r.status === 429) return fail("No rates", "ExchangeRate-API has had too many requests\nTry again in 20 minutes");
if (!r.ok) return fail("No rates", `open.er-api.com answered HTTP ${r.status}`);
if (!data) return fail("No rates", "open.er-api.com sent something unexpected");
if (data.result !== "success") {
  if (values) return form.error(`No currency ${from}`, "from");
  return fail("No rates", `No currency ${from}`);
}
// The page's Change keeps its sheet open for a currency open.er-api.com doesn't know.
if (values) {
  const unknown = targets.filter((to) => data.rates[to] == null);
  if (unknown.length > 0) return form.error(`No currency ${unknown.join(", ")}`, "to");
}

// 1234567.891 -> "1,234,567.89". Under 0.001 it keeps three digits that say something, wherever they
// start: one rial in dollars is 0.000001, not 0.00000.
function num(n) {
  if (n > 0 && n < 0.001) return n.toFixed(Math.min(20, 2 - Math.floor(Math.log10(n)))).replace(/0+$/, "");
  const digits = n >= 100 ? 2 : n >= 1 ? 3 : 5;
  const [int, frac] = n.toFixed(digits).split(".");
  return int.replace(/\B(?=(\d{3})+(?!\d))/g, ",") + (frac ? "." + frac : "");
}
// Whole amounts print without decimals: "100 USD", not "100.00 USD".
const amountText = Number.isInteger(amount) ? num(amount).split(".")[0] : num(amount);

const rows = [];
for (const to of targets) {
  const rate = data.rates[to];
  if (rate == null) {
    // One unknown currency doesn't stop a run for the widget or on the timer: the others still show.
    if (!quiet && !onTimer) fail(`${to}: no such currency`);
    continue;
  }
  rows.push({ to, value: num(amount * rate), rate: num(rate) });
}
// Its widget, for its own currencies (no arguments): each one with what one unit of the from
// currency is in it. A tap opens its page; where no page opens, it logs the rates.
if (typeof widget !== "undefined" && bare) {
  widget.show({
    title: `1 ${from}`,
    icon: "money",
    items: rows.map((r) => ({ title: r.to, trailing: r.rate })),
    empty: "No rates",
    tap: { args: "rates", page: "plugin", label: "Show the rates" },
    // It runs every 6 hours: content counts as old only after 12, so the card shows no age between runs.
    staleAfter: 12 * 3600,
  });
}

// The page: a row for each currency with the amount in it, and the rate for one unit under it
// when the amount isn't 1. Change asks for another amount and other currencies; Refresh keeps them.
if (forPage) {
  const kept = [amountText.replace(/,/g, ""), from, ...targets].join(" ");
  const updated = Number(data.time_last_update_unix);
  const shown = page.show({
    title: "Rates",
    subtitle: `${amountText} ${from}`,
    refresh: { args: `rates ${kept}` },
    // The rates change once a day: the page is old after 12 hours, as the card is.
    staleAfter: 12 * 3600,
    cards: [{
      kind: "list",
      items: rows.map((r) => (amount === 1
        ? { title: r.to, trailing: r.value }
        : { title: r.to, trailing: r.value, detail: `1 ${from} = ${r.rate} ${r.to}` })),
      empty: "No rates",
      footer: updated > 0 ? `Rates of ${fmt.day(updated)}, from ExchangeRate-API` : "From ExchangeRate-API",
    }],
    buttons: [{
      label: "Change", icon: "edit", args: "rates",
      form: {
        title: "Convert",
        fields: [
          { name: "amount", kind: "number", label: "Amount", value: Math.max(0.01, Math.round(amount * 100) / 100), min: 0.01, decimals: 2 },
          { name: "from", kind: "text", label: "From", value: from, hint: "USD", max: 3 },
          { name: "to", kind: "text", label: "To", value: targets.join(" "), hint: "EUR GBP INR", max: 200 },
        ],
      },
    }],
  });
  if (shown) return;
}

// Several targets: one table, the values on the right. One target: big numbers, the value large
// with its currency under it, then the rate for one unit; the line copies the value.
if (quiet || onTimer) {
  // A run for the widget or on the timer logs nothing.
} else if (rows.length > 1) {
  log(`${amountText} ${from}`, fmt.table(rows.map((r) => [r.to, r.value]), { align: "lr" }));
} else {
  for (const r of rows) {
    log(`${amountText} ${from}`, fmt.stats([[r.value, r.to], [num(data.rates[r.to]), `1 ${from} in ${r.to}`]]), { copy: r.value.replace(/,/g, "") });
  }
}
