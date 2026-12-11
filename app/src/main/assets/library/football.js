// @title Live football
// @icon ball
// @desc Live football scores from one league: the team option's live match as its status line, to pin at the top of home; football live lists them all, gui football opens a page of the day's matches
// @connects site.api.espn.com
// @author Kolahal
// @version 2.4
// @command
// @usage [live|<team>|match [<team>] [<YYYYMMDD>]]
// @widget versus 4x1
// @page match
// @every 15m
// @tags sport, football, soccer, live
// @requires 0.5.38
// @option league eng.1 The league: eng.1 (Premier League), esp.1, ger.1, ita.1, fra.1, uefa.champions, ind.1, usa.1, or another of ESPN's codes
// @option team any The team whose live match it follows, such as Arsenal; any: the league's first live match
// @option refresh 30 Seconds between updates while home shows the match (10 at the fastest)
//
// Talks to: site.api.espn.com, ESPN's scores. It isn't a documented API, so it can change without
// notice.
//
// On its timer it looks in the league option for a live match of the team option and keeps its
// score as its status line, the minutes played as the bar. Pin it (`script pin football`) and the
// score shows at the top of home, fetched again every refresh seconds while home shows it (from
// Kolahal 0.4.14; older ones show the line in the header, updated on the timer). Once the match
// ends, its result stays two hours. `football Arsenal` shows Arsenal's match in the league and
// follows it if it's on; `football live` lists the league's live matches.
//
// From Kolahal 0.4.16, `football live` shows as a table (fmt.table), a match with a tag for how it
// stands (LIVE, FT, UPCOMING) and the minutes played as a bar; a typed command shows "Fetching
// scores…" at once, which turns into the answer. An older Kolahal shows lines, as before.
//
// Its widget, once you placed it on the widgets page, is the match: a row for each team with its
// initials and its score, the minute at the top (HT, FT), the last goal, and possession as a thin
// bar under the rows when ESPN has it. At 4x2, each team's scorers are under its name. While the
// page shows it, it is fetched again every refresh seconds. A tap opens its page. A second widget
// can follow another team or league: its own options are for that widget only.
//
// Its page (a tap on the card, or gui football) shows the league's day: the
// followed match large, as on the card, and every match of the day under it, each with its score
// or kick-off time in the phone's time; a tap on one puts it on top. Its buttons go to the day
// before and after, and Refresh fetches the day again. The page asks for the scores once, as a
// typed command does, and each day button asks for that day's once, a tap at a time
// (scoreboard?dates=). `gui football match Arsenal 20261213` opens it at a team and a day. Pages
// are in Lab (Plugin pages on Settings' Lab page); without them the tap lists the live matches in
// the log. A typed command writes to the log: `football match` with a day writes it as a table.

const league = (options.league || "eng.1").trim();
const BOARD = `https://site.api.espn.com/apis/site/v2/sports/soccer/${encodeURIComponent(league)}/scoreboard`;
const RESULT_HOURS = 2;
// A second or later widget (event.instance is "2", "3"…) can have options of its own, so it follows
// its own match, kept under a key of its own, and leaves the status line to the script's own options.
const slot = event && event.instance ? `.${event.instance}` : "";
const MATCH = "match" + slot;

// The league's scoreboard: today's matchday as ESPN gives it, or the day [day] ("20261211").
async function board(day) {
  const r = await http.get(day ? `${BOARD}?dates=${day}` : BOARD);
  if (!r.ok) throw new Error(r.status === 404 || r.status === 400 ? `no league ${league}` : `HTTP ${r.status}`);
  return JSON.parse(r.body);
}

async function matches() {
  return (await board()).events || [];
}

const sides = (event) => (event.competitions && event.competitions[0] && event.competitions[0].competitors) || [];
const state = (event) => (event.status && event.status.type && event.status.type.state) || "";

// How well a team named [name] plays in the match, by its name, short name or abbreviation:
// 2 for the exact name, 1 for a longer name that starts with it ("Manchester" for "Manchester
// City"), 0 when no team matches.
function plays(event, name) {
  const want = name.toLowerCase();
  let best = 0;
  for (const c of sides(event)) {
    const t = c.team || {};
    for (const n of [t.displayName, t.shortDisplayName, t.name, t.abbreviation].filter(Boolean)) {
      if (n.toLowerCase() === want) return 2;
      if (n.toLowerCase().startsWith(want + " ")) best = 1;
    }
  }
  return best;
}

// The matches in [list] of a team named [name]: those with the exact name if there are any, else
// those with a longer name. So "Arsenal" finds Arsenal, not Arsenal Women.
function matchesOf(list, name) {
  const scored = list.map((e) => [e, plays(e, name)]);
  const best = Math.max(0, ...scored.map(([, s]) => s));
  return best ? scored.filter(([, s]) => s === best).map(([e]) => e) : [];
}

// "ARS 2–1 CHE · 67'", home first; "HT" or "FT" when it's that.
function line(event) {
  const [home, away] = ["home", "away"].map((h) => sides(event).find((c) => c.homeAway === h) || {});
  const abbr = (c) => (c.team && c.team.abbreviation) || "?";
  const type = (event.status && event.status.type) || {};
  const clock = state(event) === "in" && type.shortDetail !== "HT" ? event.status.displayClock : type.shortDetail;
  return `${abbr(home)} ${home.score ?? ""}–${away.score ?? ""} ${abbr(away)}` + (clock ? ` · ${clock}` : "");
}

// Minutes played out of 90, 0 to 1; extra time stays full.
function progress(event) {
  const m = ((event.status && event.status.displayClock) || "").match(/^(\d+)/);
  return m ? Math.min(1, Number(m[1]) / 90) : null;
}

// An older Kolahal has no widgets: there the script only keeps its status line.
const hasWidget = typeof widget !== "undefined";

// A tap on its widget opens its page of the day's matches. Without pages, it lists the league's live
// matches in the log.
const TAP = { args: "match", page: "plugin", label: "The day's matches" };

// A team's mark on the card: its initials, a letter or two ("Manchester City" is MC, "Arsenal" A),
// without words such as FC. Two teams with the same initials get their abbreviations' first two
// letters instead ("LIV" and "LEE": LI and LE).
const NOT_INITIALS = ["fc", "afc", "cf", "sc", "&", "and", "of", "de"];
const initials = (c) => ((c.team && c.team.displayName) || "").split(/\s+/)
  .filter((w) => w && !NOT_INITIALS.includes(w.toLowerCase())).slice(0, 2).map((w) => w[0].toUpperCase()).join("");
function marks(home, away) {
  const m = [initials(home), initials(away)];
  return m[0] !== m[1] ? m : [home, away].map((c) => ((c.team && c.team.abbreviation) || "").slice(0, 2));
}

// A team's share of the ball, as ESPN gives it ("58.3"); null when it has none.
function possession(c) {
  const s = (c.statistics || []).find((x) => x.name === "possessionPct");
  const n = s ? Number(s.displayValue) : NaN;
  return Number.isFinite(n) && n >= 0 ? n : null;
}

// The match's goals in the order they were scored. A penalty shootout's kicks are left out.
function goals(event) {
  const details = (event.competitions && event.competitions[0] && event.competitions[0].details) || [];
  return details.filter((d) => d.scoringPlay && !d.shootout)
    .sort((a, b) => ((a.clock && a.clock.value) || 0) - ((b.clock && b.clock.value) || 0));
}

// The last goal: "82' Goal, V. Muñoz", "Own goal" or "Penalty" for those; null before the first.
function lastGoal(event) {
  const all = goals(event);
  const g = all[all.length - 1];
  if (!g) return null;
  const what = g.ownGoal ? "Own goal" : g.penaltyKick ? "Penalty" : "Goal";
  const who = g.athletesInvolved && g.athletesInvolved[0];
  return [`${(g.clock && g.clock.displayValue) || ""} ${what}`.trim(), who && (who.shortName || who.displayName)].filter(Boolean).join(", ");
}

// A team's scorers, for the lines under its name: one line a scorer, in the order of their first
// goal, with the minutes ("Okafor 58'", "Moss 23', 61' pen"). An own goal counts for the team it
// was scored for, as ESPN gives it, and says so ("Lund 34' og"). More than three scorers: the first
// two, then how many more ("+2 more"). Empty when ESPN has no goals.
function scorers(event, c) {
  const id = String(c.id || (c.team && c.team.id) || "");
  if (!id) return [];
  const by = new Map();
  for (const g of goals(event)) {
    if (String((g.team && g.team.id) || "") !== id) continue;
    const who = (g.athletesInvolved && g.athletesInvolved[0]) || {};
    // "V. Muñoz" is Muñoz: the surname alone keeps the line short.
    const name = (who.shortName || who.displayName || "Goal").replace(/^(?:[^\s.]{1,2}\.\s*)+(?=\S)/, "");
    const minute = `${(g.clock && g.clock.displayValue) || ""}${g.ownGoal ? " og" : g.penaltyKick ? " pen" : ""}`.trim();
    if (!by.has(name)) by.set(name, []);
    if (minute) by.get(name).push(minute);
  }
  const lines = [...by].map(([name, minutes]) => [name, minutes.join(", ")].filter(Boolean).join(" "));
  return lines.length > 3 ? [...lines.slice(0, 2), `+${lines.length - 2} more`] : lines;
}

// Its widget for a match: the two teams, home first, each in a row with its initials and its own
// score; the minute at the top ("HT" at half time, "FT" at the end) and the last goal. Each team's
// scorers are its lines, which a 4x2 card shows under its name. When ESPN has possession, it is the
// thin bar under the rows ("58%"). While it's on, the widgets page asks again every [every] seconds
// while it shows the card.
function card(event, live, every) {
  const [home, away] = ["home", "away"].map((h) => sides(event).find((c) => c.homeAway === h) || {});
  const type = (event.status && event.status.type) || {};
  const clock = state(event) === "post" ? "FT"
    : type.shortDetail === "HT" ? "HT"
    : (event.status && event.status.displayClock) || "";
  const mark = marks(home, away);
  const owns = [home, away].map(possession);
  const d = {
    kind: "versus",
    icon: "ball",
    sides: [home, away].map((c, i) => {
      const t = c.team || {};
      const side = { name: t.shortDisplayName || t.displayName || t.abbreviation || "?", score: String(c.score ?? "") || "–" };
      if (mark[i]) side.mark = mark[i];
      const scored = scorers(event, c);
      if (scored.length) side.lines = scored;
      if (owns[0] != null && owns[1] != null && owns[0] + owns[1] > 0) {
        side.value = owns[i];
        side.text = `${Math.round(owns[i])}%`;
      }
      return side;
    }),
    tap: TAP,
    // A result changes no more. A live score is old after a minute out of view.
    staleAfter: live ? 60 : 900,
  };
  if (clock) d.badge = clock;
  const goal = lastGoal(event);
  if (goal) d.caption = goal;
  if (!live) return d;
  d.color = "good";
  d.refresh = every;
  return d;
}

// Its status line: the match's line, the minutes played as its bar, and runs again while it's live.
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
  if (hasWidget) widget.show({ kind: "stat", icon: "ball", value: "–", label: `No live match in ${league}`, tap: TAP, staleAfter: 900 });
}

// The followed match ({ league, id, ended }).
const kept = () => {
  try {
    const m = JSON.parse(store.get(MATCH) || "null");
    return m && m.league === league ? m : null;
  } catch (e) {
    return null;
  }
};

// Fetches the followed match again: its line while it's on, its result for a while after.
async function update(match, all) {
  const event = (all || (await matches())).find((e) => e.id === match.id);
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

function follow(event) {
  store.set(MATCH, JSON.stringify({ league, id: event.id }));
  showMatch(event);
}

let words = (argline || "").trim();
const match = kept();

if (event && event.name === "refresh") {
  if (match) await update(match);
  else showNone();
  return;
}

// The widgets page asked for this run. It is as quiet as a refresh: it logs nothing, and it fetches
// the league's scores once.
const forWidget = !!event && event.name === "widget";

if (!words) {
  // The timer: the followed match while it's on, then the team option's next live one. A failed
  // fetch leaves the pinned score as it was until the next run, without a line every 15 minutes.
  try {
    const all = await matches();
    if (match) await update(match, all);
    if (match && !match.ended && all.some((e) => e.id === match.id && state(e) !== "post")) return;
    const team = (options.team || "any").trim();
    const live = all.filter((e) => state(e) === "in");
    const found = team.toLowerCase() === "any" ? live[0] : matchesOf(live, team)[0];
    if (found && (!match || found.id !== match.id)) follow(found);
    else if (!match) showNone();
  } catch (e) {
    // Tried again at the next run. A run for the widget fails instead, so its card says so.
    if (forWidget) throw e;
  }
  return;
}

// What started this run: a tap or a menu ("action"), a page's button or row ("page"), or you (nil).
const started = event && event.name;

const pad = (n) => String(n).padStart(2, "0");
const DAYS = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"];
const MONTHS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];
// A day "20261211" as a date at noon, and back.
const dateOf = (day) => new Date(Number(day.slice(0, 4)), Number(day.slice(4, 6)) - 1, Number(day.slice(6, 8)), 12);
const dayOf = (d) => `${d.getFullYear()}${pad(d.getMonth() + 1)}${pad(d.getDate())}`;
const shift = (day, n) => {
  const d = dateOf(day);
  d.setDate(d.getDate() + n);
  return dayOf(d);
};
// A time in the phone's time: "15:00".
const hm = (iso) => {
  const d = new Date(iso);
  return isNaN(d) ? "" : `${pad(d.getHours())}:${pad(d.getMinutes())}`;
};
const abbrOf = (c) => (c.team && c.team.abbreviation) || "?";
const homeAway = (e) => ["home", "away"].map((h) => sides(e).find((c) => c.homeAway === h) || {});

// The match to show large: [team]'s (live first), else the followed one, else the team option's,
// else the first live one, else the first.
function focus(all, team) {
  const live = (list) => list.find((e) => state(e) === "in") || list[0];
  if (team) {
    const theirs = matchesOf(all, team);
    if (theirs.length) return live(theirs);
  }
  if (match) {
    const followed = all.find((e) => e.id === match.id);
    if (followed) return followed;
  }
  const mine = (options.team || "any").trim();
  if (mine.toLowerCase() !== "any") {
    const theirs = matchesOf(all, mine);
    if (theirs.length) return live(theirs);
  }
  return live(all);
}

// The page of a day: the match in focus as a versus card, as the widget draws it (before kick-off,
// the time as its badge), and every match of the day, live ones in the accent color, each a tap
// that puts it on top. Buttons: the day before, Refresh and the day after. [day] is the day asked for, or null for ESPN's matchday.
// Returns false where no page opens.
function showDay(data, team, day) {
  const all = data.events || [];
  const shown = day || ((data.day && data.day.date) || "").replace(/-/g, "") || dayOf(new Date());
  const top = all.length ? focus(all, team) : null;
  const cards = [];
  if (top) {
    const live = state(top) === "in";
    const d = card(top, live, 0);
    delete d.tap;
    delete d.refresh;
    delete d.staleAfter;
    // Before kick-off: its time as the badge, and no scores yet.
    if (state(top) === "pre") {
      d.badge = hm(top.date) || "Later";
      d.sides = d.sides.map(({ value, text, ...side }) => ({ ...side, score: "–" }));
    }
    cards.push({ ...d, size: "4x2" });
  }
  const rows = all.slice(0, 12).map((e) => {
    const [home, away] = homeAway(e);
    const type = (e.status && e.status.type) || {};
    const st = state(e);
    const names = `${(home.team && home.team.shortDisplayName) || abbrOf(home)} v ${(away.team && away.team.shortDisplayName) || abbrOf(away)}`;
    const when = st === "pre" ? hm(e.date)
      : st === "post" ? "Full time"
      : type.shortDetail === "HT" ? "Half time"
      : (e.status && e.status.displayClock) || "Live";
    const row = {
      title: st === "pre" ? `${abbrOf(home)} v ${abbrOf(away)}` : `${abbrOf(home)} ${home.score ?? ""}–${away.score ?? ""} ${abbrOf(away)}`,
      detail: `${names}, ${when}`,
      tap: { args: `match ${abbrOf(home)} ${shown}`, label: "Show this match" },
    };
    if (st === "in") row.color = "accent";
    return row;
  });
  cards.push({ kind: "list", size: "4x4", items: rows, empty: "No matches this day" });
  const name = (data.leagues && data.leagues[0] && (data.leagues[0].name || data.leagues[0].abbreviation)) || league;
  const date = dateOf(shown);
  const label = (d) => `${DAYS[d.getDay()]} ${d.getDate()}`;
  const joined = (...w) => w.filter(Boolean).join(" ");
  return page.show({
    title: "Football",
    subtitle: `${name}, ${DAYS[date.getDay()]} ${date.getDate()} ${MONTHS[date.getMonth()]}`,
    cards,
    buttons: [
      { label: label(dateOf(shift(shown, -1))), icon: "chevron_left", args: joined("match", team, shift(shown, -1)) },
      { label: "Refresh", icon: "refresh", args: joined("match", team, day) },
      { label: label(dateOf(shift(shown, 1))), icon: "chevron_right", args: joined("match", team, shift(shown, 1)) },
    ],
  });
}

// A day's matches in the log, where no page opens: a row a match, home, the score (or v), away and
// the minute, FT or the kick-off time.
function logDay(all, day) {
  const d = dateOf(day);
  const title = `${league} on ${DAYS[d.getDay()]} ${d.getDate()} ${MONTHS[d.getMonth()]}`;
  if (!all.length) return log(fmt.color("muted", `No matches in ${title}`));
  const rows = all.map((e) => {
    const [home, away] = homeAway(e);
    const type = (e.status && e.status.type) || {};
    const st = state(e);
    const when = st === "pre" ? hm(e.date) : st === "post" ? "FT" : type.shortDetail === "HT" ? "HT" : (e.status && e.status.displayClock) || "";
    return [abbrOf(home), st === "pre" ? "v" : `${home.score ?? ""}–${away.score ?? ""}`, abbrOf(away), when];
  });
  if (typeof fmt.table !== "function") return logs(rows.map((r) => r.join(" ")));
  log(title, fmt.table(rows, { align: "rllr" }));
}

// football match [<team>] [<YYYYMMDD>]: the page of a day, from a tap, gui football, or the page's
// own rows and buttons. Typed, or where no page opens: a day asked for goes in the log as a table, a
// team as football <team> shows it, and otherwise the live matches as football live lists them.
let fetched = null;
if (/^match\b/i.test(words)) {
  const rest = words.split(/\s+/).slice(1);
  const day = rest.length && /^\d{8}$/.test(rest[rest.length - 1]) ? rest.pop() : null;
  const team = rest.join(" ");
  if (started == null || started === "action" || started === "page") {
    let data;
    try {
      data = await board(day);
    } catch (e) {
      return log(fmt.color("bad", "No football scores"), `${e.message || e}`);
    }
    if (showDay(data, team, day)) return;
    if (day) return logDay(data.events || [], day);
    fetched = data.events || [];
  }
  words = team || "live";
}

// From Kolahal 0.4.16: a tag for how the match stands, a bar for the minutes played, and "Fetching
// scores…" at once, which turns into the answer in place (log returns the line). An older Kolahal
// has no fmt.bar, and gets lines as before.
const rich = typeof fmt.bar === "function";
const pending = rich ? log(fmt.color("muted", "Fetching scores…")) : null;
const show = (...a) => (pending ? pending.set(...a) : log(...a));

let all;
try {
  all = fetched || (await matches());
} catch (e) {
  return show(fmt.color("bad", "No football scores"), `${e.message || e}`);
}

if (words.toLowerCase() === "live") {
  const live = all.filter((e) => state(e) === "in");
  if (!live.length) return show(fmt.color("muted", `No live matches in ${league}`), "plugin set football league <code> picks another league");
  if (typeof fmt.table !== "function") return logs(live.map(line));
  // One row a match: home, the score, away and the clock. Tables need Kolahal 0.4.16; an older one
  // gets the lines above.
  const rows = live.map((e) => {
    const [home, away] = ["home", "away"].map((h) => sides(e).find((c) => c.homeAway === h) || {});
    const abbr = (c) => (c.team && c.team.abbreviation) || "?";
    const type = (e.status && e.status.type) || {};
    const clock = type.shortDetail !== "HT" ? (e.status && e.status.displayClock) || "" : "HT";
    return [abbr(home), `${home.score ?? ""}–${away.score ?? ""}`, abbr(away), clock];
  });
  return show(`${live.length} live in ${league}`, fmt.table(rows, { align: "rllr" }));
}

// A team: its live match first, then the latest or next one. A tag says how it stands, and while it's
// on, a bar shows the minutes played.
const theirs = matchesOf(all, words);
const found = theirs.find((e) => state(e) === "in") || theirs[0];
if (!found) return show(fmt.color("muted", `No match for ${words} in ${league}`), "football live lists the live ones");
const when = state(found) === "pre" ? `Starts ${new Date(found.date).toLocaleString()}` : "";
const tag = rich ? { in: fmt.tag("bad", "LIVE"), post: fmt.tag("muted", "FT"), pre: fmt.tag("info", "UPCOMING") }[state(found)] : "";
const p = rich && state(found) === "in" ? progress(found) : null;
const bar = p == null ? "" : fmt.bars([["Minute", p, (found.status && found.status.displayClock) || ""]], { max: 1, color: "good" });
// From Kolahal 0.5.0, once it has started: the match by its teams' names as the title, then big
// numbers: the score large, with the teams under it, and the minute (HT, or FT at the end) beside it.
const [home, away] = ["home", "away"].map((h) => sides(found).find((c) => c.homeAway === h) || {});
const shortOf = (c) => (c.team && c.team.abbreviation) || "?";
const nameOf = (c) => (c.team && c.team.displayName) || shortOf(c);
if (typeof fmt.stats === "function" && (state(found) === "in" || state(found) === "post")) {
  const type = (found.status && found.status.type) || {};
  const clock = state(found) === "post" ? ["FT", "full time"]
    : type.shortDetail === "HT" ? ["HT", "half time"]
    : [(found.status && found.status.displayClock) || "", "minute"];
  const numbers = fmt.stats([[`${home.score ?? ""}–${away.score ?? ""}`, `${shortOf(home)} v ${shortOf(away)}`], clock]);
  show([tag, `${nameOf(home)} v ${nameOf(away)}`].filter(Boolean).join(" "), [numbers, bar].filter(Boolean).join("\n"));
} else {
  show([tag, line(found)].filter(Boolean).join(" "), [[found.name, when].filter(Boolean).join(" · "), bar].filter(Boolean).join("\n"));
}
if (state(found) === "in") follow(found);
