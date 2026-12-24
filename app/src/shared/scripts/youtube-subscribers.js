// youtube-subscribers.js — the subscribers of a YouTube channel, in a widget, every hour, and a page of their course.
// @title YouTube subscribers
// @desc The subscribers of a YouTube channel, set by its channel option: a widget, and a page of their course
// @usage [channel [<@handle|UC…>]]
// @author Kolahal
// @version 1.6
// @widget stat 2x1
// @page channel
// @every 1h
// @tags youtube, subscribers, number
// @requires 0.5.38
// @option channel "" The channel: its handle (@name) or its ID (UC…)
// @secret YOUTUBE_API_KEY www.googleapis.com A YouTube Data API key: console.cloud.google.com → APIs & Services → enable "YouTube Data API v3" → Credentials → Create credentials → API key
// @uses internet
// @connects www.googleapis.com
// @service YouTube Data API
// @terms https://developers.google.com/youtube/terms/api-services-terms-of-service
// @content data
//
// Talks to: www.googleapis.com (the YouTube Data API), with your API key.
//
// The API is free: it gives each Google Cloud project 10,000 units a day, and one look at a channel
// costs 1. This looks once an hour. You make the key yourself (see the @secret line above), and set
// it on the phone: Plugins → tap this plugin → Secrets, or
//   plugin secret youtube-subscribers YOUTUBE_API_KEY
// It is kept encrypted, never in the code, backups or the log.
//
// Its widget, once you placed it on the widgets page, shows the subscribers large, with the
// channel's name under it. A tap opens its page; Open on YouTube in its menu (a long-press) opens
// the channel. Set the channel in the plugin's sheet (Options), or with:
//   plugin set youtube-subscribers channel @NASA
// YouTube rounds a public count to 3 figures, so the number moves in steps. It logs no number:
// the widget is what it is for.
//
// Usage:
//   gui youtube-subscribers                    the page of its channel
//   gui youtube-subscribers channel @handle    the page of another one
//
// The page shows the subscribers with their change over the last 30 days, since yesterday and over
// the last 7 days, a line of one count a day for the last 60 days (in YouTube's steps; a finger on
// it says each day's count), and the channel's views, videos and views a video from the same
// answer; Open on YouTube opens the channel. Refresh, or a drag down, asks YouTube again: 1 unit of
// the 10,000 a day. It keeps the last count of each day, 60 days, from its hourly runs; the page
// asks nothing more. A failure shows on the page, with Try again. With its page switched off on its
// sheet, it writes the figures in the log.

// The widgets page asked for this run.
const quiet = !!event && event.name === "widget";
// channel [@handle|UC…]: the page, from gui youtube-subscribers or a tap on the card.
const paged = (args[0] || "").toLowerCase() === "channel";
// The card's heading and the page's title: the same words as its @title line.
const TITLE = "YouTube subscribers";

// A failure: what didn't work, in the theme's bad color, and why under it. In a run for the
// widget it is an error instead, so the run counts as failed and the card says so. The card keeps
// the number it had. On its hourly timer it says nothing, or a wrong key would add a line an hour: the
// card says it when it shows. A page that opens loading shows the line, with Try again.
const fail = (what, why) => {
  if (quiet) throw new Error(`${what}: ${why}`);
  if (event && event.name === "every") return;
  log(fmt.color("bad", what), why);
};

// Only a placed widget is filled. Until then its timer has nothing to do, so it asks no site.
const placed = typeof widget !== "undefined" && (quiet || allowed("widget"));
if (!placed && !paged) {
  // Say once where the widget is, for a run by hand. Later runs say nothing.
  if (!store.get("told")) {
    store.set("told", "1");
    log(fmt.color("muted", "youtube-subscribers fills a widget: add it on the widgets page (+ at the top)"));
  }
  return;
}

// Not set up yet: no failure, so the card says what to set. It has no tap of its own, so a tap on
// it runs this again.
const key = secrets.get("YOUTUBE_API_KEY");
if (!key) {
  if (paged) return fail("No API key", "plugin secret youtube-subscribers YOUTUBE_API_KEY");
  widget.show({ title: TITLE, icon: "play", value: "–", label: "Set its YOUTUBE_API_KEY secret, then tap here" });
  return;
}
// The channel: "@name", "name", an address such as youtube.com/@name?si=… or …/channel/UC…, or the ID.
// The page's words can name another channel; the card shows only its own.
// A browser copies a handle in another script as %XX.
const clean = (s) => {
  const name = (s || "").trim().replace(/^(https?:\/\/)?(www\.|m\.)?youtube\.com\//i, "").replace(/^channel\//i, "").replace(/[\/?#].*$/, "");
  try {
    return decodeURIComponent(name);
  } catch (e) {
    return name;
  }
};
const raw = clean(args[1] || options.channel);
const own = raw.toLowerCase() === clean(options.channel).toLowerCase();
if (raw === "") {
  if (paged) return fail("No channel", "plugin set youtube-subscribers channel @name");
  widget.show({ title: TITLE, icon: "play", value: "–", label: "Set its channel option, then tap here" });
  return;
}
const byId = /^UC[\w-]{22}$/.test(raw);
const handle = raw.replace(/^@/, "");
// Letters of any script: YouTube has handles in Japanese, Hindi and others.
if (!byId && !/^[^\s\/?#&@%<>"']{1,30}$/.test(handle)) return fail("No subscribers", "Its channel option must be a handle (@name) or a channel ID (UC…)");

const which = byId ? `id=${raw}` : `forHandle=${encodeURIComponent("@" + handle)}`;
let r;
try {
  r = await http.get(`https://www.googleapis.com/youtube/v3/channels?part=snippet,statistics&${which}&key=${encodeURIComponent(key)}`);
} catch (e) {
  return fail("No subscribers", `Network error: ${e.message || e}`);
}

let data;
try {
  data = JSON.parse(r.body);
} catch (e) {
  return fail("No subscribers", `YouTube answered HTTP ${r.status}`);
}
if (!r.ok) {
  // The API says why, such as "API key not valid" or "has not been used in project …".
  const why = (data && data.error && data.error.message) || `HTTP ${r.status}`;
  return fail("No subscribers", `YouTube: ${String(why).replace(/<[^>]*>/g, "").slice(0, 160)}`);
}
const channel = data.items && data.items[0];
if (!channel) return fail("No subscribers", `YouTube has no channel ${byId ? raw : "@" + handle}`);

const title = (channel.snippet && channel.snippet.title) || (byId ? raw : "@" + handle);
const home = `https://www.youtube.com/channel/${channel.id}`;
const tap = { args: `channel ${raw}`, page: "plugin", label: "Show its history" };
const menu = [{ label: "Open on YouTube", url: home }];
const stats = channel.statistics || {};

// A channel can hide its count.
if (stats.hiddenSubscriberCount) {
  if (paged) return fail("No subscribers", `${title} hides its count`);
  if (!own) return;
  widget.show({ title: TITLE, icon: "play", value: "–", label: `${title} hides its count`, menu, staleAfter: 2 * 3600 });
  return;
}
const count = Number(stats.subscriberCount);
if (!Number.isFinite(count)) return fail("No subscribers", "YouTube sent no subscriber count");

// 1234 -> "1,234"; 12300 -> "12.3K"; 1230000 -> "1.23M": YouTube rounds to 3 figures anyway.
function compact(n) {
  const short = (v, unit) => `${Number(v.toPrecision(3))}${unit}`;
  if (n >= 1e9) return short(n / 1e9, "B");
  if (n >= 1e6) return short(n / 1e6, "M");
  if (n >= 1e4) return short(n / 1e3, "K");
  return n >= 1000 ? String(n).replace(/\B(?=(\d{3})+(?!\d))/g, ",") : String(n);
}

// One count a day, the day's last, for the last 60 days: [["2026-12-11", 1230000], …].
const pad = (n) => String(n).padStart(2, "0");
const dayOf = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
const today = dayOf(new Date());
const daysKey = `days.${channel.id}`;
let days = [];
try {
  days = JSON.parse(store.get(daysKey) || "[]").filter((d) => Array.isArray(d) && typeof d[1] === "number");
} catch (e) {
  days = [];
}
days = days.filter(([d]) => d !== today).concat([[today, count]]).sort((a, b) => (a[0] < b[0] ? -1 : 1)).slice(-60);
store.set(daysKey, JSON.stringify(days));

// Its timer fills it every hour, and it counts as old after two hours: after a run that was missed.
// A tap opens the page of this channel, and Open on YouTube in its menu the channel.
if (own) {
  widget.show({ title: TITLE, icon: "play", value: compact(count), label: title, tap, menu, staleAfter: 2 * 3600 });
}
if (!paged) return;

// The change on the oldest count of the last 30 days. A stat's delta holds 16 characters, so the
// card says "+12.3K, 30 days"; the log says "+12.3K in 30 days".
const at = (d) => Date.parse(`${d}T12:00:00`);
const back = days.find(([d]) => d !== today && at(today) - at(d) <= 30 * 86400000);
const change = back ? count - back[1] : null;
const span = back ? Math.round((at(today) - at(back[0])) / 86400000) : 0;
const signed = (n) => `${n >= 0 ? "+" : "−"}${compact(Math.abs(n))}`;
const moved = change == null ? null : signed(change);
const over = `${span} day${span === 1 ? "" : "s"}`;
const delta = moved == null ? undefined : `${moved}, ${over}`;
// The change since a kept day [n] days back, as "+1.2K", or null when that day has no count.
const since = (n) => {
  // From noon, so that the hour a clock change adds or takes doesn't move the day.
  const then = dayOf(new Date(at(today) - n * 86400000));
  const kept = days.find(([d]) => d === then);
  return kept ? signed(count - kept[1]) : null;
};
const more = [[since(1), "since yesterday"], [since(7), "in 7 days"]]
  .filter(([v]) => v != null).map(([value, label]) => ({ value, label }));
// A kept day ("2026-12-11") as Kolahal names a day: "Thu 11 Dec", or "Today".
const dayName = (d) => fmt.day(at(d) / 1000);
const figure = (v) => (Number.isFinite(Number(v)) && v !== undefined ? compact(Number(v)) : "–");
const views = Number(stats.viewCount);
const videos = Number(stats.videoCount);
// Refresh and a drag down ask YouTube again; after two hours the page says its age, as the card does.
const shown = page.show({
  title: TITLE,
  subtitle: title,
  cards: [
    {
      kind: "stat", icon: "play", value: compact(count), label: "Subscribers", delta,
      trend: change == null ? undefined : change > 0 ? "up" : change < 0 ? "down" : "flat",
      more: more.length ? more : undefined,
    },
    {
      kind: "chart", style: "line", points: days.map(([, n]) => n), label: "A count a day",
      labels: days.map(([d]) => dayName(d)),
      texts: days.map(([, n]) => compact(n)),
      empty: "It keeps one count a day: the line starts tomorrow",
    },
    {
      kind: "list", title: "About",
      items: [
        { title: "Views", trailing: figure(stats.viewCount), icon: "visibility" },
        { title: "Videos", trailing: figure(stats.videoCount), icon: "play" },
        ...(Number.isFinite(views) && videos > 0 ? [{ title: "Views a video", trailing: compact(Math.round(views / videos)), icon: "chart" }] : []),
      ],
    },
  ],
  buttons: [{ label: "Open on YouTube", url: home }],
  refresh: { args: `channel ${raw}` },
  staleAfter: 2 * 3600,
});
if (!shown) {
  log(title, fmt.stats([
    [compact(count), moved == null ? "subscribers" : `subscribers, ${moved} in ${over}`],
    [figure(stats.viewCount), "views"],
    [figure(stats.videoCount), "videos"],
  ]), { url: home });
}
