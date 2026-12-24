// crypto.js — cryptocurrency prices from CoinGecko (free public API, no key), and a page of how
// they moved.
// @command
// @desc Coin prices: crypto [ids…] [--vs eur] (default: its coins and currency options). gui crypto opens a page of how they moved
// @usage [<ids…>] [--vs <currency>] | coins [<ids…>] [--vs <currency>] [7d]
// @title Crypto prices
// @icon currency_bitcoin
// @author Kolahal
// @version 1.11
// @requires 0.5.38
// @widget list 2x2
// @page coins
// @every 30m
// @option coins "bitcoin ethereum" Default CoinGecko ids
// @option currency usd Price currency, unless set with --vs
// @uses internet
// @connects api.coingecko.com
// @service CoinGecko
// @terms https://www.coingecko.com/en/terms
// @content data
//
// Usage:
//   crypto                       its coins in its currency: bitcoin and ethereum in USD to start with
//   crypto solana dogecoin       other coins (CoinGecko ids)
//   crypto bitcoin --vs eur      in another currency
//   crypto coins                 its coins' prices
//   gui crypto                   a page of its coins: prices and how each moved
//   gui crypto coins solana 7d   the page for other coins, over 7 days
//
// On its timer it logs nothing, as prices move all the time: it sets its status line, a compact price
// line such as "BTC 67.1k ▲ 1.2% · ETH 3.1k ▼ 0.4%", and fills its widget. A failure waits for the
// next run. Typed with no arguments, it logs its coins and sets the same line.
// Its widget, once you placed it on the widgets page, lists the same coins with their prices. A
// second or later widget can have coins of its own: its runs fill that widget only, and leave the
// status line to the plugin's own coins. A tap on a coin opens its page on CoinGecko; a tap elsewhere
// on the card opens the page of the card's coins.
//
// The page lists the coins with their prices and the day's change, and draws a line for each of the
// first 3, each point named by its time and worth its price: the last 24 hours from the readings the
// plugin keeps (one in each run for its own coins, at most one in 25 minutes, the last 48 of each
// coin), or 7 days. 24 hours and 7 days are its views. Refresh (or a drag down) fetches the prices
// again, and 7 days asks CoinGecko for each coin's week (coins/<id>/market_chart, one request per
// coin, 3 coins at most, kept for 10 minutes); 24 hours goes back to the kept readings. A typed command writes
// to the log: crypto coins writes the prices there.

const list = (s) => (s || "").trim().split(/[\s,]+/).filter(Boolean).map((w) => w.toLowerCase());
const DEFAULT_IDS = list(options.coins).length > 0 ? list(options.coins) : ["bitcoin", "ethereum"];
// The symbols of the coins most asked for, by their CoinGecko ids. Another coin goes by its id.
const SYMBOLS = {
  bitcoin: "BTC", ethereum: "ETH", solana: "SOL", dogecoin: "DOGE", litecoin: "LTC", monero: "XMR", cardano: "ADA", ripple: "XRP",
  chainlink: "LINK", tether: "USDT", "usd-coin": "USDC", binancecoin: "BNB", polkadot: "DOT", "avalanche-2": "AVAX", tron: "TRX",
  "shiba-inu": "SHIB", stellar: "XLM", "bitcoin-cash": "BCH", uniswap: "UNI", "the-open-network": "TON", near: "NEAR", sui: "SUI",
};

// The widgets page asked for this run: it fills the widget and logs nothing.
const quiet = !!event && event.name === "widget";
// A run on its timer has event.name "every". It logs nothing either.
const onTimer = !!event && event.name === "every";

// A failure: what didn't work, in the theme's bad color, and why under it. In a run for the
// widget it is an error instead, so the run counts as failed. On the timer it says nothing: the
// next run tries again.
const fail = (what, why) => {
  if (quiet) throw new Error(`${what}: ${why}`);
  if (onTimer) return;
  return log(fmt.color("bad", what), why);
};

const words = (argline || "").trim().split(/[\s,]+/).filter(Boolean);
// crypto coins [ids…] [--vs <currency>] [7d]: the page, or the prices in the log where none opens.
const paged = words.length > 0 && words[0].toLowerCase() === "coins";
let week = false;
let vs = list(options.currency)[0] || "usd";
let vsGiven = false;
const ids = [];
for (let i = paged ? 1 : 0; i < words.length; i++) {
  if (words[i] === "--vs" && words[i + 1]) {
    vs = words[++i].toLowerCase();
    vsGiven = true;
  } else if (paged && words[i].toLowerCase() === "7d") week = true;
  else ids.push(words[i].toLowerCase());
}
const idsGiven = ids.length > 0;
if (!idsGiven) ids.push(...DEFAULT_IDS);

// The words of a tap or a button that bring back these coins. For its first card's coins in its
// currency it is "coins" alone, as a page's run reads both from its options. Other coins are named,
// unless they are over the 200 characters a tap's or a button's args hold (with room for " 7d").
const named = `coins ${ids.join(" ")} --vs ${vs}`;
const own = !idsGiven && !vsGiven && !(event && event.instance);
const ofCoins = own || named.length > 196 ? "coins" : named;

const url =
  "https://api.coingecko.com/api/v3/simple/price" +
  `?ids=${encodeURIComponent(ids.join(","))}&vs_currencies=${encodeURIComponent(vs)}&include_24hr_change=true`;

let r;
try {
  r = await http.get(url, { Accept: "application/json" });
} catch (e) {
  return fail("No prices", `Network error: ${e.message || e}`);
}
if (r.status === 429 && (quiet || onTimer)) return fail("CoinGecko says wait", "too many requests");
if (r.status === 429) return log(fmt.color("warn", "CoinGecko says wait"), "Too many requests: try again in a minute");
if (!r.ok) return fail("No prices", `CoinGecko answered HTTP ${r.status}`);

let prices;
try {
  prices = JSON.parse(r.body);
  if (!prices || typeof prices !== "object") throw new Error("no prices");
} catch (e) {
  return fail("No prices", "CoinGecko sent something unexpected");
}

// 67123.4 -> "67,123.40"; tiny prices keep more decimals, never as "8.395e-12".
function num(n) {
  if (n >= 1) {
    const [int, frac] = n.toFixed(2).split(".");
    return int.replace(/\B(?=(\d{3})+(?!\d))/g, ",") + "." + frac;
  }
  const short = n.toPrecision(4);
  return short.includes("e") ? n.toFixed(Math.min(20, 3 - Math.floor(Math.log10(n)))) : short;
}
// For the status line: "67.1k", and "7.61M" for a bitcoin in yen.
const compact = (n) => (n >= 1e6 ? num(n / 1e6) + "M" : n >= 1000 ? (n / 1000).toFixed(1) + "k" : num(n));
const arrow = (c) => (c >= 0 ? "▲ " : "▼ ") + Math.abs(c).toFixed(1) + "%";
// A change with its sign, as a screen reader says it too: "+2.4%", "−1.2%".
const signed = (c) => `${c >= 0 ? "+" : "−"}${Math.abs(c).toFixed(1)}%`;
// A coin's row, on the card and the page: its price at the end, and the day's change under its
// symbol in words of the theme's good or bad color; [saying] the change is the day's, on a page
// whose charts are of 7 days. A tap opens its page on CoinGecko.
const coinRow = (r, saying) => ({
  title: r.sym, trailing: r.price,
  ...(r.change != null ? { detail: fmt.color(r.change >= 0 ? "good" : "bad", signed(r.change)) + (saying ? " in 24 hours" : "") } : {}),
  tap: { url: `https://www.coingecko.com/en/coins/${encodeURIComponent(r.id)}`, label: `Open ${r.sym}` },
});

const rows = [];
const parts = [];
for (const id of ids) {
  const p = prices[id];
  if (!p || p[vs] == null) {
    // One coin without a price doesn't stop a run for the widget: the other coins still show.
    if (!quiet) fail(`${id}: no such coin`, `or no ${vs.toUpperCase()} price for it`);
    continue;
  }
  const change = p[`${vs}_24h_change`];
  const sym = SYMBOLS[id] || id.toUpperCase();
  rows.push({ id, sym, price: num(p[vs]), change });
  parts.push(`${sym} ${compact(p[vs])}` + (change != null ? ` ${arrow(change)}` : ""));
}
// The readings it keeps: for each coin and currency, the last 48 prices with their times
// ([[seconds, price], …]), one a run at most every 25 minutes: 24 hours at the timer's 30 minutes.
// Runs for its own coins (timer, widget, typed alone) add to them; the page's runs only read them.
const KEEP = 48;
const readingsKey = (id) => `readings.${vs}.${id}`;
function readings(id) {
  try {
    const kept = JSON.parse(store.get(readingsKey(id)) || "[]");
    const oldest = Date.now() / 1000 - 26 * 3600;
    return Array.isArray(kept) ? kept.filter((k) => Array.isArray(k) && k[0] > oldest && Number.isFinite(k[1])) : [];
  } catch (e) {
    return [];
  }
}
if (words.length === 0) {
  const nowSec = Math.floor(Date.now() / 1000);
  for (const id of ids) {
    const p = prices[id];
    if (!p || !Number.isFinite(p[vs])) continue;
    const kept = readings(id);
    if (kept.length && nowSec - kept[kept.length - 1][0] < 25 * 60) continue;
    kept.push([nowSec, p[vs]]);
    store.set(readingsKey(id), JSON.stringify(kept.slice(-KEEP)));
  }
}

// The page: the coins with their prices and the day's change, and a line for each of the first 3
// over 24 hours (kept readings) or 7 days (CoinGecko's market_chart), each point named by its time
// and worth its price. 24 hours and 7 days are the page's views. A coin without two prices has no
// chart: the list's last line says why, once. Returns false where no page can open.
async function showPage() {
  const cards = [{ kind: "list", title: "Coins", items: rows.map((r) => coinRow(r, week)), empty: "No prices" }];
  if (rows.length) cards[0].badge = String(rows.length);
  const missing = [];
  for (const r of rows.slice(0, 3)) {
    const chart = { kind: "chart", style: "line", title: r.sym, points: [] };
    let series = [];
    // What the chart says in the plot's place without two prices.
    let why = "No 7-day prices from CoinGecko";
    if (week) {
      try {
        // Kept 10 minutes: CoinGecko allows few requests a minute, and going between the views asks again.
        const m = await http.cached(
          `https://api.coingecko.com/api/v3/coins/${encodeURIComponent(r.id)}/market_chart?vs_currency=${encodeURIComponent(vs)}&days=7`,
          600
        );
        if (!m.ok) throw new Error(m.status === 429 ? "CoinGecko says wait" : `HTTP ${m.status}`);
        series = (JSON.parse(m.body).prices || []).filter((k) => Array.isArray(k) && Number.isFinite(k[1])).map(([t, v]) => [t / 1000, Number(v.toPrecision(6))]);
      } catch (e) {
        why = `No 7-day prices: ${e.message || e}`;
      }
    } else {
      series = readings(r.id);
      // Readings are kept for its own coins only, one each 30 minutes.
      why = own ? "Not enough readings yet: one comes each 30 minutes" : "Readings are kept for its own coins: see 7 days";
    }
    if (series.length >= 2) {
      // At most 60 points: every nth, and always the last.
      const step = Math.ceil(series.length / 59);
      const picked = series.filter((_, i) => i % step === 0 || i === series.length - 1);
      const firstPrice = picked[0][1];
      const lastPrice = picked[picked.length - 1][1];
      const moved = firstPrice ? ((lastPrice - firstPrice) / firstPrice) * 100 : 0;
      // The readings of a coin added today don't go back 24 hours yet: the chart says how far they do.
      const span = picked[picked.length - 1][0] - picked[0][0];
      Object.assign(chart, {
        color: moved >= 0 ? "good" : "bad",
        points: picked.map(([, v]) => v),
        labels: picked.map(([t]) => (week ? fmt.day(t) : fmt.clock(t))),
        texts: picked.map(([, v]) => num(v)),
        value: signed(moved), label: week ? "In 7 days" : span > 23 * 3600 ? "In 24 hours" : `In ${fmt.duration(span)}`,
      });
      cards.push(chart);
    } else {
      missing.push({ sym: r.sym, why });
    }
  }
  if (missing.length) {
    const why = missing[0].why;
    const all = missing.length === Math.min(3, rows.length);
    cards[0].footer = (all ? why : `${missing.map((m) => m.sym).join(", ")}: ${why}`).slice(0, 60);
  }
  const again = `${ofCoins}${week ? " 7d" : ""}`;
  return page.show({
    title: "Crypto prices",
    subtitle: `In ${vs.toUpperCase()}`,
    cards,
    views: [
      { label: "24 hours", args: ofCoins, on: !week },
      { label: "7 days", args: `${ofCoins} 7d`, on: week },
    ],
    refresh: { args: again },
    staleAfter: 1800,
  });
}
if (paged && (await showPage())) return;

// Several coins: one table, the price and the day's change on the right, the change in the theme's
// good or bad color (the arrow says it too). One coin: one line, and a tap opens its page.
const moves = (r) => (r.change != null ? fmt.color(r.change >= 0 ? "good" : "bad", arrow(r.change)) : "");
// Its widget, for its own coins (no arguments): each coin's row. A tap elsewhere opens the page of
// these coins.
if (words.length === 0) {
  widget.show({
    title: `Prices in ${vs.toUpperCase()}`,
    icon: "chart",
    items: rows.map((r) => coinRow(r)),
    empty: "No prices: check its coins and currency options",
    tap: { args: ofCoins, page: "plugin", label: "Open charts" },
  });
}
if (quiet || onTimer) {
  // A run for the widget or on the timer logs nothing.
} else if (rows.length > 1) {
  log(`Prices in ${vs.toUpperCase()}`, fmt.table([["Coin", "Price", "24h"], ...rows.map((r) => [r.sym, r.price, moves(r)])], { header: true, align: "lrr" }), {
    url: "https://www.coingecko.com/",
  });
} else if (rows.length === 1) {
  // One coin: its name, then big numbers: the price large, with the coin and the currency under it,
  // and the day's change in the good or bad color. A tap opens its page.
  const r = rows[0];
  const name = r.id.split("-").map((w) => w.charAt(0).toUpperCase() + w.slice(1)).join(" ");
  const numbers = [[r.price, `${r.sym} in ${vs.toUpperCase()}`]];
  if (r.change != null) numbers.push([moves(r), "24 hours"]);
  log(name, fmt.stats(numbers), { url: `https://www.coingecko.com/en/coins/${r.id}` });
}

// A run for a second or later widget (event.instance is "2", "3"…) is for that widget's own coins.
if (words.length === 0 && parts.length > 0 && !(event && event.instance)) status(parts.join(" · "));
