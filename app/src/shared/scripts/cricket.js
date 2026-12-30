// @title Live cricket
// @icon cricket
// @desc Live cricket scores: the team option's live match as its status line, to pin at the top of home; cricket live lists them all, gui cricket opens a page of every match
// @author Kolahal
// @version 2.12
// @command
// @usage [live|<team>|match [<team>]]
// @widget versus 4x1
// @page match
// @every 15m
// @tags sport, cricket, live
// @requires 1.18.0
// @option team any The team whose live match it follows, such as India or Mumbai; any: the first live international
// @option refresh 30 [number 10.. seconds] Time between updates while home shows the match
// @uses internet
// @connects site.web.api.espn.com
// @service ESPN
// @terms https://disneytermsofuse.com/english/
// @content data
//
// Talks to: site.web.api.espn.com, ESPN's scores. It isn't a documented API, so it can change
// without notice.
//
// On its timer it looks for a live match of the team option and keeps its score as its status
// line, the overs as the bar. Pin it (`plugin pin cricket`) and the score shows at the top of home,
// fetched again every refresh seconds while home shows it. Once the match ends, its result stays two
// hours.
// `cricket India` shows India's match and follows it if it's on; `cricket live` lists every live
// match.
//
// `cricket live` and a team's match show as tables (fmt.table), a match with a tag for how it stands
// (LIVE, RESULT, UPCOMING) and the overs as a bar; a typed command shows "Fetching scores…" at once,
// which turns into the answer.
//
// Its widget, once you placed it on the widgets page, is the match: a row for each side with its
// initials, its overs and its score, a dot by the side batting, and how the match stands (the runs
// to win and the balls left in a chase). In a chase, the runs against the target are a thin bar
// under the rows. While the page shows it, it is fetched again every refresh seconds. A tap opens
// its page. With no live match it is an empty card: its icon, "No live match" and, under it, the
// team's next match ("Next: IND v AUS · Sat 13 Dec 9:30 AM") when ESPN's panel lists one. A second
// widget can follow another team: its own options are for that widget only.
//
// Its page (a tap on the card, or gui cricket) shows a match large, as on the card, with how it
// stands as its last line, and the other matches ESPN's score panel has in three lists, Live,
// Results and To come, each row the sides with their runs at its end (a result: its margin; a match
// to come: its start, in the phone's time and clock form, the soonest first). A tap on a match opens
// its own page: the match large (before it starts, with its start and ground) and each side's score
// in full, in a table; Back returns to the list. Refresh (or a drag down) fetches them again, and
// while a match is on the page counts as old after a minute. Each makes the same request as cricket
// <team>, and nothing more. `gui cricket match India` opens it at India's match. With its page
// switched off on its sheet, the tap lists the live matches in the log. A typed command writes to
// the log: `cricket match India` shows India's match there.

const PANEL = "https://site.web.api.espn.com/apis/site/v2/sports/cricket/scorepanel";
const BOARD = (league) => `https://site.web.api.espn.com/apis/site/v2/sports/cricket/${league}/scoreboard`;
const RESULT_HOURS = 2;
// A second or later widget (event.instance is "2", "3"…) can have options of its own, so it follows
// its own match, kept under a key of its own, and leaves the status line to the plugin's own options.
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

// A tap on its widget opens its page of every match. Where no page opens, it lists the live matches
// in the log.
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
// A side's score as ESPN writes it, a Test's innings joined closely so they fit a side's score
// ("185&42/1 (12 ov)"), the same on the card and in a table.
const scoreOf = (c) => (c.score || "").trim().replace(/\s*&\s*/g, "&");
// A side's runs: its score without the overs ("185&42/1").
const runsOf = (c) => scoreOf(c).split(" (")[0].trim();

function card(event, live, every) {
  const sides = teams(event).slice(0, 2);
  // A side's overs as the card shows them: "18.2 ov", or nothing before it bats.
  const oversOf = (c) => {
    const m = (c.score || "").match(/\((\d+(?:\.\d)?)(?:\/\d+)? ov/);
    return m ? `${m[1]} ov` : "";
  };
  const said = (event.status && event.status.summary) || "";
  // A card of two sides needs two: without them, an empty card with how the match stands.
  if (sides.length < 2) return emptyCard(said || "No live match");
  const mark = marks(sides);
  // The chase: who chases, the target, and the runs of its innings now (the last after "&" in a Test).
  const chasing = sides.findIndex((c) => /target \d+/.test(c.score || ""));
  const target = chasing >= 0 ? Number(sides[chasing].score.match(/target (\d+)/)[1]) : NaN;
  const got = chasing >= 0 ? Number((runsOf(sides[chasing]).split("&").pop().trim().match(/^\d+/) || [])[0]) : NaN;
  const bar = Number.isFinite(target) && Number.isFinite(got) && target > 0
    ? (i) => ({ value: i === chasing ? got : Math.max(0, target - got) })
    : null;
  const d = {
    kind: "versus",
    icon: "cricket",
    sides: sides.map((c, i) => {
      const t = c.team || {};
      const name = t.displayName && t.displayName.length <= 24 ? t.displayName : t.shortDisplayName || t.abbreviation || "?";
      const side = { name, score: runsOf(c) || "–" };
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
  widget.show(card(event, live, every));
}

// A match's start in seconds, or null.
const startsAt = (event) => {
  const t = Date.parse(event.date);
  return Number.isFinite(t) ? t / 1000 : null;
};
// A start in the phone's time and clock form: "Today 09:30", "Sat 13 Dec 9:30 AM".
const startText = (event) => {
  const t = startsAt(event);
  return t == null ? "" : `${fmt.day(t)} ${fmt.clock(t)}`;
};

// The next match to come of the team option (any: the next international one) in [list], as the line
// under "No live match" ("Next: IND v AUS · Sat 13 Dec 9:30 AM", up to 60 characters). It is kept with
// its start, so a run that fetched nothing (the widget's refresh) says it again until the match starts.
const NEXT = "next" + slot;
// Whose next match that is: the team option.
const FOLLOWS = (options.team || "any").trim().toLowerCase();
function rememberNext(list) {
  const team = (options.team || "any").trim();
  const now = Date.now() / 1000;
  const coming = list.filter((m) => state(m.event) === "pre");
  const mine = team.toLowerCase() === "any" ? coming.filter((m) => international(m.event)) : matchesOf(coming, team);
  const at = (m) => startsAt(m.event) ?? 0;
  const soonest = mine.filter((m) => at(m) > now).sort((a, b) => at(a) - at(b))[0];
  // One that should have begun and hasn't: it may at any time.
  const looked = { for: FOLLOWS, looked: now, late: mine.some((m) => at(m) <= now) };
  if (!soonest) return store.set(NEXT, JSON.stringify(looked));
  const sides = teams(soonest.event).slice(0, 2).map((c) => (c.team && (c.team.abbreviation || c.team.shortDisplayName)) || "?");
  const text = `Next: ${sides.join(" v ")} · ${startText(soonest.event)}`;
  store.set(NEXT, JSON.stringify({ ...looked, at: startsAt(soonest.event), text: text.length > 60 ? `${text.slice(0, 59)}…` : text }));
}
// What rememberNext kept, while that match is still to come; else "".
function nextText() {
  try {
    const n = JSON.parse(store.get(NEXT) || "null");
    return n && n.at > Date.now() / 1000 ? n.text : "";
  } catch (e) {
    return "";
  }
}

// Whether a run on the timer can leave ESPN alone: the next match, as rememberNext kept it, isn't due yet, and none is late. After
// six hours it looks again all the same, as a match may be moved, and after an hour while no match was listed.
function nothingDue() {
  let n;
  try {
    n = JSON.parse(store.get(NEXT) || "null");
  } catch (e) {}
  const now = Date.now() / 1000;
  if (!n || n.for !== FOLLOWS || n.late || !(n.looked <= now)) return false;
  if (n.at) return n.at > now && now - n.looked < 6 * 3600;
  return now - n.looked < 3600;
}

// A card with no match: the icon and [words], and under them the next match when it's known.
function emptyCard(words) {
  const d = { kind: "list", icon: "cricket", items: [], empty: words, tap: TAP, staleAfter: 900 };
  const next = nextText();
  if (next) d.emptyDetail = next;
  return d;
}

// No match to follow: no status line, and its widget says so, with the next match under it.
function showNone() {
  if (!slot) status(null);
  widget.show(emptyCard("No live match"));
}

// The followed match ({ league, id, team, ended }) and what it shows now. [team] is the team option it was
// followed under: once you set another team, the match of the one before is no longer followed. One
// kept by an older version has no team, and is followed to its end.
const TEAM = (options.team || "any").trim().toLowerCase();
const kept = () => {
  try {
    const m = JSON.parse(store.get(MATCH) || "null");
    return m && (m.team == null || m.team === TEAM) ? m : null;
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
  store.set(MATCH, JSON.stringify({ league, id: event.id, team: TEAM }));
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
  if (event && event.name === "every" && !match && nothingDue()) return;
  try {
    if (match && !match.ended) return await update(match);
    // The matches to come first, so an ended match's card that goes empty here knows the next one.
    const everyMatch = await allMatches();
    rememberNext(everyMatch);
    if (match) await update(match);
    const team = (options.team || "any").trim();
    const live = everyMatch.filter((m) => state(m.event) === "in");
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
const about = (event) => (event.competitions && event.competitions[0] && event.competitions[0].description) || "";
const teamName = (c) => (c.team && (c.team.shortDisplayName || c.team.displayName)) || abbr(c);

// The matches in the page's order: live ones (internationals first), then results, then those to
// come, the soonest first.
function ordered(list) {
  const rank = (m) => ({ in: 0, post: 2, pre: 3 }[state(m.event)] ?? 4) - (state(m.event) === "in" && international(m.event) ? 1 : 0);
  const soon = (m) => (state(m.event) === "pre" ? startsAt(m.event) ?? Infinity : 0);
  return list.map((m, i) => [m, i]).sort((a, b) => rank(a[0]) - rank(b[0]) || soon(a[0]) - soon(b[0]) || a[1] - b[1]).map(([m]) => m);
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

// The page a tap on a match opens: `game <id>`.
const gameTap = (e) => ({ args: `game ${e.id}`, page: "plugin", label: "Show this match" });

// Where a match is played: its ground, as ESPN names it, or "".
const venue = (event) => {
  const c = event.competitions && event.competitions[0];
  return (c && c.venue && c.venue.fullName) || "";
};

// A match as a card on a page, as the widget draws it: how it stands as its last line, or before
// it starts, the series' match unless the page is [named] for it, its start and its ground.
function bigCard(e, named) {
  const d = card(e, state(e) === "in", 0);
  delete d.tap;
  delete d.refresh;
  delete d.staleAfter;
  if (state(e) === "pre" && d.kind === "versus") {
    d.badge = "UPCOMING";
    const caption = [named ? "" : about(e), startText(e), venue(e)].filter(Boolean).join(", ");
    if (caption) d.caption = caption;
    else delete d.caption;
  }
  return { ...d, size: "4x2" };
}

// A match's row: the sides as its title, their runs at its end ("187/4 · 180"), and how it stands
// under them, a result by its margin; before it starts, its time at the end and its day under it. A tap opens its own page.
function matchRow(e) {
  const sides = teams(e);
  const row = { title: sides.map(teamName).join(" v ") || e.name || "?", tap: gameTap(e) };
  if (state(e) === "pre") {
    const t = startsAt(e);
    if (t != null) row.trailing = fmt.clock(t);
    const detail = [t != null && fmt.day(t), about(e)].filter(Boolean).join(", ");
    if (detail) row.detail = detail;
    return row;
  }
  const scores = sides.map(runsOf);
  if (scores.some(Boolean)) row.trailing = scores.map((s) => s || "–").join(" · ");
  // A result's margin, without the balls or overs left ("West Indies won by 4 wickets").
  const said = state(e) === "post" ? summary(e).replace(/\s*\([^)]*\)\s*$/, "") : summary(e);
  const detail = said || about(e);
  if (detail) row.detail = detail;
  return row;
}

// The page of every match: the match in focus large, then the other matches in three lists, Live
// (the internationals first), Results and To come, each with its count. Refresh fetches them again, and
// the page counts as old after a minute while a match is on.
function panelPage(all, want) {
  const list = ordered(all);
  const top = list.length ? focus(list, want) : null;
  const cards = [];
  if (top) {
    const d = bigCard(top.event);
    if (d.kind === "versus") d.tap = gameTap(top.event);
    cards.push(d);
  }
  // The match on top is left out of the lists under it.
  const rest = list.filter((m) => m !== top);
  const groups = [
    ["Live", rest.filter((m) => state(m.event) === "in")],
    ["Results", rest.filter((m) => state(m.event) !== "in" && state(m.event) !== "pre")],
    ["To come", rest.filter((m) => state(m.event) === "pre")],
  ];
  for (const [title, matches] of groups) {
    if (!matches.length) continue;
    const one = { kind: "list", title, badge: String(matches.length), items: matches.slice(0, 60).map((m) => matchRow(m.event)) };
    if (matches.length > 60) one.footer = `+${matches.length - 60} more`;
    cards.push(one);
  }
  if (!list.length) cards.push({ kind: "list", items: [], empty: "No matches" });
  return {
    title: "Cricket",
    cards,
    refresh: { args: `match ${want}`.trim() },
    staleAfter: list.some((m) => state(m.event) === "in") ? 60 : 900,
  };
}

// The page of one match: the match large, and each side's score in full, its overs and the target,
// in a table. Null when the panel has no match [id].
function gamePage(all, id) {
  const found = all.find((m) => String(m.event.id) === id);
  if (!found) return null;
  const e = found.event;
  const cards = [bigCard(e, !!about(e))];
  if (state(e) !== "pre") {
    const rows = [["Team", "Score"], ...teams(e).map((c) => [(c.team && c.team.displayName) || abbr(c), scoreOf(c) || "–"])];
    cards.push({ kind: "table", title: "Scores", rows, header: true });
  }
  const p = { title: "Cricket", cards, refresh: { args: `game ${id}` }, staleAfter: state(e) === "in" ? 60 : 900 };
  if (about(e)) p.subtitle = about(e);
  return p;
}

// cricket match [<team>]: the page of every match, from a tap, gui cricket, or the page's refresh.
// cricket game <id>: the page of one match, from a tap on it. Typed, or where no page opens, a team
// shows as cricket <team> does, a match as its page in words, and otherwise the live matches as
// cricket live lists them.
let fetched = null;
if (/^(match|game)\b/i.test(words)) {
  const game = /^game\b/i.test(words);
  const want = words.split(/\s+/).slice(1).join(" ");
  if (started == null || started === "action" || started === "page") {
    try {
      fetched = await allMatches();
    } catch (e) {
      return log(fmt.color("bad", "No cricket scores"), `${e.message || e}`);
    }
    const shown = game ? gamePage(fetched, want) : panelPage(fetched, want);
    if (game && !shown) return log(fmt.color("muted", "Match not found"), "cricket live lists the live ones");
    if (page.show(shown)) return;
    if (game) return page.log(shown);
  }
  words = !game && want && !/^\d+$/.test(want) ? want : "live";
}

// "Fetching scores…" at once, which turns into the answer in place (log returns the line).
const pending = log(fmt.color("muted", "Fetching scores…"));
const show = (...a) => pending.set(...a);

let matches;
try {
  matches = fetched || (await allMatches());
} catch (e) {
  return show(fmt.color("bad", "No cricket scores"), `${e.message || e}`);
}

if (words.toLowerCase() === "live") {
  const live = matches.filter((m) => state(m.event) === "in");
  if (!live.length) return show(fmt.color("muted", "No live matches"));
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
const when = state(e) === "pre" ? startText(e) : (e.status && e.status.type && e.status.type.detail) || "";
const series = [about(e), when].filter(Boolean).join(" · ");
// The match as its title, after a tag for how it stands; then the summary, each side's score and,
// while it's on, the batting side's overs as a bar.
const tag = { in: fmt.tag("bad", "LIVE"), post: fmt.tag("muted", "RESULT"), pre: fmt.tag("info", "UPCOMING") }[state(e)];
const scoreTable = fmt.table([["Team", "Score"], ...teams(e).map((c) => [(c.team && c.team.displayName) || abbr(c), scoreOf(c) || "–"])], { header: true });
const o = state(e) === "in" ? overs(e) : null;
const bar = o ? fmt.bars([["Overs", o.share, o.text]], { max: 1, color: "good" }) : "";
// While it's on: big numbers above the card. When they show what the summary says (the runs to
// win), the summary goes.
const big = state(e) === "in" ? scoreNumbers(e) : null;
const said = big && big.chase ? "" : summary(e);
show([tag, e.name || line(e)].filter(Boolean).join(" "), [said, big && big.text, scoreTable, bar, series].filter(Boolean).join("\n"));
if (state(e) === "in") follow(found.league, e);
