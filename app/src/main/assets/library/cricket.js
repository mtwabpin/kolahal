// @title Live cricket
// @icon cricket
// @desc Live cricket scores: the team option's live match as its status line, to pin at the top of home; cricket live lists them all, gui cricket opens a page of every match
// @connects site.web.api.espn.com
// @author Kolahal
// @version 2.3
// @command
// @usage [live|<team>|match [<team>]]
// @widget versus 4x1
// @page match
// @every 15m
// @tags sport, cricket, live
// @requires 0.5.38
// @option team any The team whose live match it follows, such as India or Mumbai; any: the first live international
// @option refresh 30 Seconds between updates while home shows the match (10 at the fastest)
//
// Talks to: site.web.api.espn.com, ESPN's scores. It isn't a documented API, so it can change
// without notice.
//
// On its timer it looks for a live match of the team option and keeps its score as its status
// line, the overs as the bar. Pin it (`script pin cricket`) and the score shows at the top of home,
// fetched again every refresh seconds while home shows it (from Kolahal 0.4.14; older ones show the
// line in the header, updated on the timer). Once the match ends, its result stays two hours.
// `cricket India` shows India's match and follows it if it's on; `cricket live` lists every live
// match.
//
// From Kolahal 0.4.16, `cricket live` and a team's match show as tables (fmt.table), a match with a
// tag for how it stands (LIVE, RESULT, UPCOMING) and the overs as a bar; a typed command shows
// "Fetching scores…" at once, which turns into the answer. An older Kolahal shows them as lines, as
// before.
//
// Its widget, once you placed it on the widgets page, is the match: a row for each side with its
// initials, its overs and its score, a dot by the side batting, and how the match stands (the runs
// to win and the balls left in a chase). In a chase, the runs against the target are a thin bar
// under the rows. While the page shows it, it is fetched again every refresh seconds. A tap opens
// its page. A second widget can follow another team: its own options are for that widget only.
//
// Its page (a tap on the card, or gui cricket) shows a match large, as on the card,
// with how it stands under it, and every match ESPN's score panel has: live ones first, then
// results, then those to come, with their start in the phone's time. A tap on one puts it on top,
// and Refresh fetches them again. It makes the same request as cricket <team>, and nothing more.
// `gui cricket match India` opens it at India's match. Pages are in Lab (Plugin pages on Settings'
// Lab page); without them the tap lists the live matches in the log. A typed command writes to the
// log: `cricket match India` shows India's match there.

const PANEL = "https://site.web.api.espn.com/apis/site/v2/sports/cricket/scorepanel";
const BOARD = (league) => `https://site.web.api.espn.com/apis/site/v2/sports/cricket/${league}/scoreboard`;
const RESULT_HOURS = 2;
// A second or later widget (event.instance is "2", "3"…) can have options of its own, so it follows
// its own match, kept under a key of its own, and leaves the status line to the script's own options.
const slot = event && event.instance ? `.${event.instance}` : "";
const MATCH = "match" + slot;

async function getJson(url) {
  const r = await http.get(url);
  if (!r.ok) throw new Error(`HTTP ${r.status}`);
  return JSON.parse(r.body);
}

// Every match the panel has, each with its league: [{ league, event }].
async function allMatches() {
  const panel = await getJson(PANEL);
  return (panel.scores || []).flatMap((s) => {
    const league = s.leagues && s.leagues[0] ? s.leagues[0].id : null;
    return (s.events || []).map((event) => ({ league, event }));
  });
}

const teams = (event) => (event.competitions && event.competitions[0] && event.competitions[0].competitors) || [];
const state = (event) => (event.status && event.status.type && event.status.type.state) || "";
const international = (event) => {
  const c = event.competitions && event.competitions[0] && event.competitions[0].class;
  return !!c && c.internationalClassId && c.internationalClassId !== "0";
};

// How well a team named [name] plays in the match, by its name, short name or abbreviation:
// 2 for the exact name, 1 for a longer name that starts with it ("Mumbai" for "Mumbai Indians"),
// 0 when no team matches.
function plays(event, name) {
  const want = name.toLowerCase();
  let best = 0;
  for (const c of teams(event)) {
    const t = c.team || {};
    for (const n of [t.displayName, t.shortDisplayName, t.name, t.abbreviation].filter(Boolean)) {
      if (n.toLowerCase() === want) return 2;
      if (n.toLowerCase().startsWith(want + " ")) best = 1;
    }
  }
  return best;
}

// The matches in [list] of a team named [name]: those with the exact name if there are any, else
// those with a longer name. So "India" finds India, not India A or India Women.
function matchesOf(list, name) {
  const scored = list.map((m) => [m, plays(m.event, name)]);
  const best = Math.max(0, ...scored.map(([, s]) => s));
  return best ? scored.filter(([, s]) => s === best).map(([m]) => m) : [];
}

// A score without what the line can do without: "42/1 (8.5/50 ov, target 186)" is "42/1 (8.5 ov)".
const shortScore = (s) => (s || "").replace(/\((\d+(?:\.\d)?)\/\d+ ov(?:, target \d+)?\)/, "($1 ov)").replace(/, target \d+/, "");

// "NZ 185 v IND 42/1 (8.5 ov) · India require 144 runs"
function line(event) {
  const sides = teams(event).map((c) => `${(c.team && c.team.abbreviation) || "?"} ${shortScore(c.score)}`.trim());
  const summary = (event.status && event.status.summary) || "";
  return sides.join(" v ") + (summary ? ` · ${summary}` : "");
}

// The batting side's overs: how far its innings is, 0 to 1, and as written ("40.2/50"); null without
// a limit (a Test).
// - The batting side: the one chasing a target, if there is one; else the first with overs.
// - All out (10 wickets: runs alone, "185 (42.3/47 ov)", or "185/10"): its innings is over, so it is
//   full, however many overs were left.
function overs(event) {
  const re = /\((\d+)(?:\.(\d))?\/(\d+) ov/;
  const scores = teams(event).map((c) => (c.score || "").trim());
  const batting = scores.find((s) => s.includes("target") && re.test(s)) || scores.find((s) => re.test(s));
  if (!batting) return null;
  const m = batting.match(re);
  const text = `${m[1]}${m[2] ? "." + m[2] : ""}/${m[3]}`;
  if (/^\d+\s*\(/.test(batting) || /\/10\b/.test(batting)) return { share: 1, text: `all out, ${text}` };
  return { share: Math.min(1, (Number(m[1]) * 6 + Number(m[2] || 0)) / (Number(m[3]) * 6)), text };
}

// Big numbers for a live match (fmt.stats): the batting side's score large ("237/4"), with the side
// and its overs under it; then, in a chase, the runs it needs and the balls left, as the summary
// gives them ("India require 64 runs with 60 balls remaining"). Null when no side is batting.
function scoreNumbers(event) {
  const re = /\((\d+(?:\.\d)?)\/\d+ ov/;
  const sides = teams(event);
  const batting = sides.find((c) => (c.score || "").includes("target") && re.test(c.score)) || sides.find((c) => re.test(c.score || ""));
  if (!batting) return null;
  const who = (batting.team && (batting.team.shortDisplayName || batting.team.displayName)) || (batting.team && batting.team.abbreviation) || "?";
  const numbers = [[batting.score.split(" (")[0].trim(), `${who} · ${batting.score.match(re)[1]} overs`]];
  const s = (event.status && event.status.summary) || "";
  const runs = s.match(/(\d+)\s+runs?\b/);
  const balls = s.match(/(\d+)\s+balls?\b/);
  if (runs) numbers.push([runs[1], "to win"]);
  if (balls) numbers.push([balls[1], "balls left"]);
  return { text: fmt.stats(numbers), chase: !!runs };
}

// How far the batting side's innings is, 0 to 1, for the status line's bar; null without a limit.
const progress = (event) => {
  const o = overs(event);
  return o ? o.share : null;
};

// An older Kolahal has no widgets: there the script only keeps its status line.
const hasWidget = typeof widget !== "undefined";

// A tap on its widget opens its page of every match. Without pages, it lists the live matches in
// the log.
const TAP = { args: "match", page: "plugin", label: "Every match" };

// A team's mark on the card: its initials, a letter or two ("New Zealand" is NZ, "India" I). Two
// teams with the same initials get their abbreviations' first two letters instead.
const initials = (c) => ((c.team && c.team.displayName) || "").split(/\s+/).filter(Boolean)
  .slice(0, 2).map((w) => w[0].toUpperCase()).join("");
function marks(sides) {
  const m = sides.map(initials);
  return m[0] !== m[1] ? m : sides.map((c) => ((c.team && c.team.abbreviation) || "").slice(0, 2));
}

// The side batting now, 0 or 1: the one whose current innings it is, as ESPN marks it; else the one
// chasing a target, else the first with overs. Null when no side is batting.
function batting(event) {
  const sides = teams(event);
  const now = sides.findIndex((c) => (c.linescores || []).some((l) => l.isCurrent === 1 && l.isBatting));
  if (now >= 0) return now;
  const re = /\(\d+(?:\.\d)?\/\d+ ov/;
  const chasing = sides.findIndex((c) => (c.score || "").includes("target") && re.test(c.score));
  if (chasing >= 0) return chasing;
  const first = sides.findIndex((c) => re.test(c.score || ""));
  return first >= 0 ? first : null;
}

// Its widget for a match: the two sides, each with its initials, its own score ("115/2", "–" before
// it bats) and its overs ("18.2 ov"); LIVE or RESULT at the top, and how the match stands as the
// last line ("India require 64 runs with 60 balls remaining").
// - While it's on: a dot by the side batting, and the widgets page asks again every [every] seconds
//   while it shows the card.
// - In a chase: the runs against the target as the bar under the sides. The chasing side's part is
//   its runs, moving while it bats; the other side's is the runs still to get. A target cut by rain
//   (DLS) is the one the score gives.
function card(event, live, every) {
  const sides = teams(event).slice(0, 2);
  // A side's runs, a Test's innings joined closely so they fit a side's score ("185&42/1").
  const runs = (c) => (c.score || "").split(" (")[0].trim().replace(/\s*&\s*/g, "&");
  // A side's overs as the card shows them: "18.2 ov", or nothing before it bats.
  const oversOf = (c) => {
    const m = (c.score || "").match(/\((\d+(?:\.\d)?)(?:\/\d+)? ov/);
    return m ? `${m[1]} ov` : "";
  };
  const said = (event.status && event.status.summary) || "";
  // A card of two sides needs two: without them, how the match stands as one line.
  if (sides.length < 2) return { kind: "stat", icon: "cricket", value: "–", label: said || "No live match", tap: TAP, staleAfter: 900 };
  const mark = marks(sides);
  // The chase: who chases, the target, and the runs of its innings now (the last after "&" in a Test).
  const chasing = sides.findIndex((c) => /target \d+/.test(c.score || ""));
  const target = chasing >= 0 ? Number(sides[chasing].score.match(/target (\d+)/)[1]) : NaN;
  const got = chasing >= 0 ? Number((runs(sides[chasing]).split("&").pop().trim().match(/^\d+/) || [])[0]) : NaN;
  const bar = Number.isFinite(target) && Number.isFinite(got) && target > 0
    ? (i) => ({ value: i === chasing ? got : Math.max(0, target - got) })
    : null;
  const d = {
    kind: "versus",
    icon: "cricket",
    sides: sides.map((c, i) => {
      const t = c.team || {};
      const name = t.displayName && t.displayName.length <= 24 ? t.displayName : t.shortDisplayName || t.abbreviation || "?";
      const side = { name, score: runs(c) || "–" };
      if (mark[i]) side.mark = mark[i];
      if (oversOf(c)) side.text = oversOf(c);
      return bar ? { ...side, ...bar(i) } : side;
    }),
    badge: live ? "LIVE" : "RESULT",
    tap: TAP,
    // A result changes no more. A live score is old after a minute out of view.
    staleAfter: live ? 60 : 900,
  };
  if (said) d.caption = said;
  if (!live) return d;
  const at = batting(event);
  if (at != null && at < 2) {
    d.turn = at + 1;
    d.moving = true;
  }
  d.color = "good";
  d.refresh = every;
  return d;
}

// Its status line: the match's line, its bar when there's a limit, and runs again while it's live.
// Its widget shows the same match.
function showMatch(event) {
  const live = state(event) === "in";
  const p = live ? progress(event) : null;
  const every = Math.max(10, Number(options.refresh) || 30);
  if (!slot && live) status(line(event), p == null ? { refresh: every } : { progress: p, refresh: every });
  else if (!slot) status(line(event));
  if (hasWidget) widget.show(card(event, live, every));
}

// No match to follow: no status line, and its widget says so, as one big value.
function showNone() {
  if (!slot) status(null);
  if (hasWidget) widget.show({ kind: "stat", icon: "cricket", value: "–", label: "No live match", tap: TAP, staleAfter: 900 });
}

// The followed match ({ league, id, ended }) and what it shows now.
const kept = () => {
  try {
    return JSON.parse(store.get(MATCH) || "null");
  } catch (e) {
    return null;
  }
};

async function followed(match) {
  const board = await getJson(BOARD(match.league));
  return (board.events || []).find((e) => e.id === match.id) || null;
}

// Fetches the followed match again: its line while it's on, its result for a while after.
async function update(match) {
  const event = await followed(match);
  if (!event) {
    store.set(MATCH, null);
    return showNone();
  }
  if (state(event) === "post") {
    if (!match.ended) store.set(MATCH, JSON.stringify({ ...match, ended: Date.now() }));
    else if (Date.now() - match.ended > RESULT_HOURS * 3600000) {
      store.set(MATCH, null);
      return showNone();
    }
  }
  showMatch(event);
}

function follow(league, event) {
  store.set(MATCH, JSON.stringify({ league, id: event.id }));
  showMatch(event);
}

let words = (argline || "").trim();
const match = kept();

if (event && event.name === "refresh") {
  // While home shows the score: only the followed match's league, a few KB.
  if (match) await update(match);
  else showNone();
  return;
}

// The widgets page asked for this run. It is as quiet as a refresh: it logs nothing, and while a
// match is on it fetches that match's league only.
const forWidget = !!event && event.name === "widget";

if (!words) {
  // The timer: the followed match while it's on, then the team option's next live one. A failed
  // fetch leaves the pinned score as it was until the next run, without a line every 15 minutes.
  try {
    if (match && !match.ended) return await update(match);
    if (match) await update(match);
    const team = (options.team || "any").trim();
    const live = (await allMatches()).filter((m) => state(m.event) === "in");
    const found = team.toLowerCase() === "any" ? live.find((m) => international(m.event)) : matchesOf(live, team)[0];
    if (found && (!match || found.event.id !== match.id)) follow(found.league, found.event);
    else if (!match) showNone();
  } catch (e) {
    // Tried again at the next run. A run for the widget fails instead, so its card says so.
    if (forWidget) throw e;
  }
  return;
}

// What started this run: a tap or a menu ("action"), a page's button or row ("page"), or you (nil).
const started = event && event.name;

const abbr = (c) => (c.team && c.team.abbreviation) || "?";
const summary = (event) => (event.status && event.status.summary) || "";
const pad = (n) => String(n).padStart(2, "0");
const DAYS = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"];
const MONTHS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];
// A start in the phone's time: "Today 09:30", "Sat 13 Dec 09:30".
function startOf(iso) {
  const d = new Date(iso);
  if (isNaN(d)) return "";
  const time = `${pad(d.getHours())}:${pad(d.getMinutes())}`;
  return d.toDateString() === new Date().toDateString() ? `Today ${time}` : `${DAYS[d.getDay()]} ${d.getDate()} ${MONTHS[d.getMonth()]} ${time}`;
}

// The matches in the page's order: live ones (internationals first), then results, then those to come.
function ordered(list) {
  const rank = (m) => ({ in: 0, post: 2, pre: 3 }[state(m.event)] ?? 4) - (state(m.event) === "in" && international(m.event) ? 1 : 0);
  return list.map((m, i) => [m, i]).sort((a, b) => rank(a[0]) - rank(b[0]) || a[1] - b[1]).map(([m]) => m);
}

// The match to show large: the one with the id [want], else [want]'s (live first), else the followed
// one, else the team option's, else the first in the page's order.
function focus(list, want) {
  const live = (l) => l.find((m) => state(m.event) === "in") || l[0];
  if (want) {
    const byId = list.find((m) => String(m.event.id) === want);
    if (byId) return byId;
    const theirs = matchesOf(list, want);
    if (theirs.length) return live(theirs);
  }
  if (match) {
    const followed = list.find((m) => m.event.id === match.id);
    if (followed) return followed;
  }
  const mine = (options.team || "any").trim();
  if (mine.toLowerCase() !== "any") {
    const theirs = matchesOf(list, mine);
    if (theirs.length) return live(theirs);
  }
  return list[0];
}

// The page: the match in focus as a versus card, as the widget draws it, with what it is (the
// series' match, its start before it starts) as its caption; how it stands ("India require 64 runs
// with 60 balls remaining") in a text card; and every match, 12 at most, each a tap that puts it on
// top, live ones in the accent color. Returns false where no page opens.
function showPanel(all, want) {
  const list = ordered(all);
  const top = list.length ? focus(list, want) : null;
  const cards = [];
  if (top) {
    const e = top.event;
    const live = state(e) === "in";
    const d = card(e, live, 0);
    delete d.tap;
    delete d.refresh;
    delete d.staleAfter;
    const about = e.competitions && e.competitions[0] && e.competitions[0].description;
    if (state(e) === "pre") d.badge = "UPCOMING";
    if (d.kind === "versus") {
      const caption = [about, state(e) === "pre" && startOf(e.date)].filter(Boolean).join(", ");
      if (caption) d.caption = caption.slice(0, 60);
      else delete d.caption;
    }
    cards.push({ ...d, size: "4x2" });
    if (summary(e) && d.kind === "versus") cards.push({ kind: "text", size: "4x1", text: summary(e), caption: (e.name || line(e)).slice(0, 60) });
  }
  const rows = list.slice(0, 12).map((m) => {
    const e = m.event;
    const st = state(e);
    const row = {
      title: teams(e).map((c) => `${abbr(c)} ${shortScore(c.score)}`.trim()).join(" v "),
      detail: (st === "pre" ? startOf(e.date) : summary(e)) || (e.competitions && e.competitions[0] && e.competitions[0].description) || "",
      trailing: st === "in" ? "Live" : st === "post" ? "Result" : "",
      tap: { args: `match ${e.id}`, label: "Show this match" },
    };
    if (!row.detail) delete row.detail;
    if (!row.trailing) delete row.trailing;
    if (st === "in") row.color = "accent";
    return row;
  });
  cards.push({ kind: "list", size: "4x4", items: rows, empty: "No matches" });
  const live = list.filter((m) => state(m.event) === "in").length;
  return page.show({
    title: "Cricket",
    subtitle: `${live} live, ${list.length} ${list.length === 1 ? "match" : "matches"}`,
    cards,
    buttons: [{ label: "Refresh", icon: "refresh", args: `match ${want}`.trim() }],
  });
}

// cricket match [<team>]: the page, from a tap, gui cricket, or the page's rows and button.
// Typed, or where no page opens, a team shows as cricket <team> does, and otherwise the live
// matches as cricket live lists them.
let fetched = null;
if (/^match\b/i.test(words)) {
  const want = words.split(/\s+/).slice(1).join(" ");
  if (started == null || started === "action" || started === "page") {
    try {
      fetched = await allMatches();
    } catch (e) {
      return log(fmt.color("bad", "No cricket scores"), `${e.message || e}`);
    }
    if (showPanel(fetched, want)) return;
  }
  words = want && !/^\d+$/.test(want) ? want : "live";
}

// From Kolahal 0.4.16: a tag for how the match stands, a bar for the overs, and "Fetching scores…"
// at once, which turns into the answer in place (log returns the line). An older Kolahal has no
// fmt.bar, and gets lines as before.
const rich = typeof fmt.bar === "function";
const pending = rich ? log(fmt.color("muted", "Fetching scores…")) : null;
const show = (...a) => (pending ? pending.set(...a) : log(...a));

let matches;
try {
  matches = fetched || (await allMatches());
} catch (e) {
  return show(fmt.color("bad", "No cricket scores"), `${e.message || e}`);
}

// Tables need Kolahal 0.4.16. An older one has no fmt.table, and gets lines as before.
const tables = typeof fmt.table === "function";

if (words.toLowerCase() === "live") {
  const live = matches.filter((m) => state(m.event) === "in");
  if (!live.length) return show(fmt.color("muted", "No live matches"));
  if (!tables) return logs(live.map((m) => line(m.event)));
  // One row a match: who plays, the scores, and how it stands.
  const rows = live.map((m) => {
    const sides = teams(m.event);
    // Each side's score in its place, "–" for one that hasn't batted, so a score is never the wrong side's.
    const each = sides.map((c) => shortScore(c.score));
    const scores = each.some(Boolean) ? each.map((s) => s || "–").join(" · ") : "";
    return [sides.map(abbr).join(" v "), scores, summary(m.event)];
  });
  return show(`${live.length} live`, fmt.table([["Match", "Score", "Status"], ...rows], { header: true }));
}

// A team: its live match first, then the latest or next one.
const theirs = matchesOf(matches, words);
const found = theirs.find((m) => state(m.event) === "in") || theirs[0];
if (!found) return show(fmt.color("muted", `No match for ${words}`), "cricket live lists the live ones");
const e = found.event;
const when = state(e) === "pre" ? `Starts ${new Date(e.date).toLocaleString()}` : (e.status && e.status.type && e.status.type.detail) || "";
const about = [e.competitions && e.competitions[0] && e.competitions[0].description, when].filter(Boolean).join(" · ");
if (tables) {
  // The match as its title, after a tag for how it stands; then the summary, each side's score and,
  // while it's on, the batting side's overs as a bar.
  const tag = rich ? { in: fmt.tag("bad", "LIVE"), post: fmt.tag("muted", "RESULT"), pre: fmt.tag("info", "UPCOMING") }[state(e)] : "";
  const card = fmt.table([["Team", "Score"], ...teams(e).map((c) => [(c.team && c.team.displayName) || abbr(c), c.score || "—"])], { header: true });
  const o = rich && state(e) === "in" ? overs(e) : null;
  const bar = o ? fmt.bars([["Overs", o.share, o.text]], { max: 1, color: "good" }) : "";
  // From Kolahal 0.5.0, while it's on: big numbers above the card. When they show what the summary
  // says (the runs to win), the summary goes.
  const big = typeof fmt.stats === "function" && state(e) === "in" ? scoreNumbers(e) : null;
  const said = big && big.chase ? "" : summary(e);
  show([tag, e.name || line(e)].filter(Boolean).join(" "), [said, big && big.text, card, bar, about].filter(Boolean).join("\n"));
} else {
  log(line(e), [e.name, about].filter(Boolean).join(" · "));
}
if (state(e) === "in") follow(found.league, e);
