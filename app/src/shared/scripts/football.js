// @title Live football
// @icon ball
// @desc Live football scores from one league: the team option's live match as its status line, to pin at the top of home; football live lists them all, gui football opens a page of the day's matches
// @author Kolahal
// @version 2.14
// @command
// @usage [live|<team>|match [<team>] [<YYYYMMDD>]]
// @widget versus 4x1
// @page match
// @every 15m
// @tags sport, football, soccer, live
// @requires 1.18.0
// @option league eng.1 The league: eng.1 (Premier League), esp.1, ger.1, ita.1, fra.1, uefa.champions, ind.1, usa.1, or another of ESPN's codes
// @option team any The team whose live match it follows, such as Arsenal; any: the league's first live match
// @option refresh 30 [number 10.. seconds] Time between updates while home shows the match
// @uses internet
// @connects site.api.espn.com
// @service ESPN
// @terms https://disneytermsofuse.com/english/
// @content data
//
// Talks to: site.api.espn.com, ESPN's scores. It isn't a documented API, so it can change without
// notice.
//
// On its timer it looks in the league option for a live match of the team option (less often while
// no match is due) and keeps its score as its status line, the minutes played as the bar. Pin it
// (`plugin pin football`) and the score shows at the top of home, fetched again every refresh
// seconds while home shows it. Once the match ends, its result stays two hours. `football Arsenal` shows Arsenal's match in the league and
// follows it if it's on; `football live` lists the league's live matches.
//
// `football live` shows as a table (fmt.table), a match with a tag for how it stands (LIVE, FT,
// UPCOMING) and the minutes played as a bar; a typed command shows "Fetching scores…" at once,
// which turns into the answer.
//
// Its widget, once you placed it on the widgets page, is the match: a row for each team with its
// initials and its score, the minute at the top (HT, FT), the last goal, and possession as a thin
// bar under the rows when ESPN has it. At 4x2, each team's scorers are under its name. While the
// page shows it, it is fetched again every refresh seconds. A tap opens its page. With no live match
// it is an empty card: its icon, "No live match in <league>" and, under it, the next match
// ("Next: ARS v CHE · Today 3:00 PM") when the league's day has one. A second widget
// can follow another team or league: its own options are for that widget only.
//
// Its page (a tap on the card, or gui football) shows the league's day: the followed match large,
// as on the card, and the day's other matches in one list, those on now first, then those to come,
// then those over, each with its score or its kick-off time at the row's end and how it stands as a
// chip (67', HT, FT). A tap on a match opens its own page: the match large (before kick-off, with
// its ground) and its goals with their minutes; Back returns to the day. The day before and
// after are the page's previous and next, and Refresh (or a drag down) fetches the day again; while
// a match is on, the page counts as old after a minute. The page asks for the scores once, as a
// typed command does, and each day or match asks for that day's once (scoreboard?dates=). `gui
// football match Arsenal 20261213` opens it at a team and a day. With its page switched off on its
// sheet, the tap lists the live matches in the log. A typed command writes to the log: `football
// match` with a day writes it as a table.

const league = (options.league || "eng.1").trim();
const BOARD = `https://site.api.espn.com/apis/site/v2/sports/soccer/${encodeURIComponent(league)}/scoreboard`;
const RESULT_HOURS = 2;
// A second or later widget (event.instance is "2", "3"…) can have options of its own, so it follows
// its own match, kept under a key of its own, and leaves the status line to the plugin's own options.
const slot = event && event.instance ? `.${event.instance}` : "";
const MATCH = "match" + slot;

// The league's scoreboard: today's matchday as ESPN gives it, or the day [day] ("20261211"). A
// failed request is an error whose first line says what failed and the next ones why: no network,
// an error from ESPN, or a league code ESPN doesn't know, which it answers with a 400 or 404 that
// names the league.
async function board(day) {
  let r;
  try {
    r = await http.get(day ? `${BOARD}?dates=${day}` : BOARD);
  } catch (e) {
    throw new Error(`Can't reach ESPN\n${(e && e.message) || e}`);
  }
  if ((r.status === 404 || r.status === 400) && /league/i.test(r.body || "")) {
    throw new Error(`ESPN has no league ${league}\n'plugin set football league <code>' picks another`);
  }
  if (!r.ok) throw new Error(`ESPN sent an error\nHTTP ${r.status}`);
  return JSON.parse(r.body);
}

// A failed request in the log: its first line in the error color, the reason under it.
function logFailure(e, write) {
  const [what, ...why] = String((e && e.message) || e).split("\n");
  return write(fmt.color("bad", what), why.join("\n"));
}

async function matches() {
  return (await board()).events || [];
}

const sides = (event) => (event.competitions && event.competitions[0] && event.competitions[0].competitors) || [];
const state = (event) => (event.status && event.status.type && event.status.type.state) || "";
// The match's two sides, home first, and a side's abbreviation ("ARS").
const homeAway = (e) => ["home", "away"].map((h) => sides(e).find((c) => c.homeAway === h) || {});
const abbrOf = (c) => (c.team && c.team.abbreviation) || "?";

// How a match that is over ended, as ESPN says it: "FT", "AET", "FT-Pens", "Postponed", "Abandoned".
const ending = (e) => (e.status && e.status.type && e.status.type.shortDetail) || "FT";
// A match that wasn't played: ESPN lists it as over, 0–0.
const calledOff = (e) => state(e) === "post" && /postpone|cancel/i.test(ending(e));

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
  const [home, away] = homeAway(event);
  const type = (event.status && event.status.type) || {};
  const clock = state(event) === "in" && type.shortDetail !== "HT" ? event.status.displayClock : type.shortDetail;
  const score = calledOff(event) ? "v" : `${home.score ?? ""}–${away.score ?? ""}`;
  return `${abbrOf(home)} ${score} ${abbrOf(away)}` + (clock ? ` · ${clock}` : "");
}

// Minutes played out of 90, 0 to 1; extra time stays full.
function progress(event) {
  const m = ((event.status && event.status.displayClock) || "").match(/^(\d+)/);
  return m ? Math.min(1, Number(m[1]) / 90) : null;
}

// A tap on its widget opens its page of the day's matches. Where no page opens, it lists the
// league's live matches in the log.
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
  const [home, away] = homeAway(event);
  const type = (event.status && event.status.type) || {};
  const clock = state(event) === "post" ? ending(event)
    : type.shortDetail === "HT" ? "HT"
    : (event.status && event.status.displayClock) || "";
  const mark = marks(home, away);
  const owns = [home, away].map(possession);
  const d = {
    kind: "versus",
    icon: "ball",
    sides: [home, away].map((c, i) => {
      const t = c.team || {};
      const side = { name: t.shortDisplayName || t.displayName || t.abbreviation || "?", score: (!calledOff(event) && String(c.score ?? "")) || "–" };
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
  // A badge holds 8 characters: a longer word ("Postponed") is the last line instead.
  const long = clock.length > 8;
  if (clock && !long) d.badge = clock;
  const goal = long ? clock : lastGoal(event);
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
  widget.show(card(event, live, every));
}

// The league's next match to come of the team option (any: the first one) in [list], as the line under
// "No live match" ("Next: ARS v CHE · Today 3:00 PM", up to 60 characters). It is kept with its kick-off,
// so a run that fetched nothing (the widget's refresh) says it again until the match starts.
const NEXT = "next" + slot;
// Whose next match that is: the league and the team options.
const FOLLOWS = `${league} ${(options.team || "any").trim().toLowerCase()}`;
function rememberNext(list) {
  const team = (options.team || "any").trim();
  const now = Date.now() / 1000;
  const at = (e) => Date.parse(e.date) / 1000;
  const coming = list.filter((e) => state(e) === "pre");
  const mine = team.toLowerCase() === "any" ? coming : matchesOf(coming, team);
  const soonest = mine.filter((e) => at(e) > now).sort((a, b) => at(a) - at(b))[0];
  // One that should have begun and hasn't: it may at any time.
  const looked = { for: FOLLOWS, looked: now, late: mine.some((e) => at(e) <= now) };
  if (!soonest) return store.set(NEXT, JSON.stringify(looked));
  const text = `Next: ${homeAway(soonest).map(abbrOf).join(" v ")} · ${fmt.day(at(soonest))} ${fmt.clock(at(soonest))}`;
  store.set(NEXT, JSON.stringify({ ...looked, at: at(soonest), text: text.length > 60 ? `${text.slice(0, 59)}…` : text }));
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

// No match to follow: no status line, and its widget says so as an empty card, with the next match
// under the words when it's known.
function showNone() {
  if (!slot) status(null);
  const d = { kind: "list", icon: "ball", items: [], empty: `No live match in ${league}`, tap: TAP, staleAfter: 900 };
  const next = nextText();
  if (next) d.emptyDetail = next;
  widget.show(d);
}

// The followed match ({ league, id, team, ended }). [team] is the team option it was followed under: once
// you set another team, the match of the one before is no longer followed. One kept by an older
// version has no team, and is followed to its end.
const TEAM = (options.team || "any").trim().toLowerCase();
const kept = () => {
  try {
    const m = JSON.parse(store.get(MATCH) || "null");
    return m && m.league === league && (m.team == null || m.team === TEAM) ? m : null;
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
  store.set(MATCH, JSON.stringify({ league, id: event.id, team: TEAM }));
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
  if (event && event.name === "every" && !match && nothingDue()) return;
  try {
    const all = await matches();
    rememberNext(all);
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
// A day "20261211" as a date at noon, and back; noon's time in seconds, for fmt.day.
const dateOf = (day) => new Date(Number(day.slice(0, 4)), Number(day.slice(4, 6)) - 1, Number(day.slice(6, 8)), 12);
const dayOf = (d) => `${d.getFullYear()}${pad(d.getMonth() + 1)}${pad(d.getDate())}`;
const noon = (day) => dateOf(day).getTime() / 1000;
const shift = (day, n) => {
  const d = dateOf(day);
  d.setDate(d.getDate() + n);
  return dayOf(d);
};
// A match's kick-off in the phone's time and clock form ("15:00", "3:00 PM"); empty without one.
const kickoff = (e) => {
  const t = Date.parse(e.date);
  return Number.isFinite(t) ? fmt.clock(t / 1000) : "";
};
const leagueName = (data) => (data.leagues && data.leagues[0] && (data.leagues[0].name || data.leagues[0].abbreviation)) || league;
const teamName = (c) => (c.team && (c.team.shortDisplayName || c.team.displayName)) || abbrOf(c);
const joined = (...w) => w.filter(Boolean).join(" ");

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

// Where a match is played: its ground, as ESPN names it, or "".
const venue = (e) => {
  const c = e.competitions && e.competitions[0];
  return (c && c.venue && c.venue.fullName) || "";
};

// A match as a versus card on a page, as the widget draws it. Before kick-off, its time is the
// badge, the scores are "–" and its ground is the last line.
function bigCard(e) {
  const d = card(e, state(e) === "in", 0);
  delete d.tap;
  delete d.refresh;
  delete d.staleAfter;
  if (state(e) === "pre") {
    d.badge = kickoff(e) || "Later";
    d.sides = d.sides.map(({ value, text, ...side }) => ({ ...side, score: "–" }));
    if (venue(e)) d.caption = venue(e);
  }
  return { ...d, size: "4x2" };
}

// How a match stands, as a chip: the minute while it's on ("67'", "HT"), FT (or AET, Postponed) once
// it's over; nothing before kick-off. The minute is in the color of a live match's card, whose
// badge it is.
function stateTag(e) {
  const type = (e.status && e.status.type) || {};
  if (state(e) === "post") return fmt.tag("muted", ending(e));
  if (state(e) === "in") return fmt.tag("good", type.shortDetail === "HT" ? "HT" : (e.status && e.status.displayClock) || "LIVE");
  return "";
}

// The page a tap on a match opens: `game <id> <day>`.
const gameArgs = (e, day) => `game ${e.id} ${day}`;

// A match's row: the teams as the title, the score (or the kick-off time) at the end, and how it
// stands as a chip under them. A tap opens the match's own page, and Back returns to the day.
function matchRow(e, day) {
  const [home, away] = homeAway(e);
  const row = {
    title: `${teamName(home)} v ${teamName(away)}`,
    tap: { args: gameArgs(e, day), page: "plugin", label: "Show this match" },
  };
  const end = state(e) === "pre" ? kickoff(e) : calledOff(e) ? "" : `${home.score ?? ""}–${away.score ?? ""}`;
  if (end) row.trailing = end;
  const tag = stateTag(e);
  if (tag) row.detail = tag;
  return row;
}

// The matches in the list's order: those on now, then those to come by kick-off, then those over,
// each group in ESPN's order otherwise.
function ordered(all) {
  const rank = (e) => ({ in: 0, pre: 1, post: 2 }[state(e)] ?? 3);
  const at = (e) => (state(e) === "pre" ? Date.parse(e.date) || 0 : 0);
  return all.map((e, i) => [e, i]).sort((a, b) => rank(a[0]) - rank(b[0]) || at(a[0]) - at(b[0]) || a[1] - b[1]).map(([e]) => e);
}

// The page of a day: the match in focus large, and the day's other matches in one list, those on
// now first, then those to come, then those over. Refresh fetches the day again, every minute
// while a match is on; previous and next are the days before and after. [day] is the day asked
// for, or null for ESPN's matchday.
function dayPage(data, team, day) {
  const all = data.events || [];
  const shown = day || ((data.day && data.day.date) || "").replace(/-/g, "") || dayOf(new Date());
  const top = all.length ? focus(all, team) : null;
  const cards = [];
  if (top) cards.push({ ...bigCard(top), tap: { args: gameArgs(top, shown), page: "plugin", label: "Show this match" } });
  // The match on top is left out of the list under it.
  const rest = ordered(all.filter((e) => e !== top));
  const list = { kind: "list", title: top ? "Other matches" : "Matches", items: rest.slice(0, 60).map((e) => matchRow(e, shown)), empty: top ? "No other matches this day" : "No matches this day" };
  if (rest.length) list.badge = String(rest.length);
  if (rest.length > 60) list.footer = `+${rest.length - 60} more`;
  cards.push(list);
  const go = (n) => ({ label: fmt.day(noon(shift(shown, n))), args: joined("match", team, shift(shown, n)) });
  return {
    title: "Football",
    subtitle: `${leagueName(data)}, ${fmt.day(noon(shown))}`,
    cards,
    refresh: { args: joined("match", team, day) },
    staleAfter: all.some((e) => state(e) === "in") ? 60 : 900,
    previous: go(-1),
    next: go(1),
  };
}

// The page of one match: the match large, and its goals in the order they were scored, each with
// its minute. Null when the day has no match [id].
function gamePage(data, id, day) {
  const e = (data.events || []).find((x) => String(x.id) === id);
  if (!e) return null;
  const cards = [bigCard(e)];
  if (state(e) !== "pre") {
    const named = (g) => sides(e).find((c) => String(c.id || (c.team && c.team.id) || "") === String((g.team && g.team.id) || ""));
    const items = goals(e).map((g) => {
      const who = (g.athletesInvolved && g.athletesInvolved[0]) || {};
      const side = named(g);
      const how = g.ownGoal ? "own goal" : g.penaltyKick ? "penalty" : "";
      const row = { title: who.displayName || who.shortName || "Goal", icon: "ball" };
      // Without a team's name it starts with "Own goal" or "Penalty".
      const detail = side ? [teamName(side), how].filter(Boolean).join(", ") : how && how[0].toUpperCase() + how.slice(1);
      if (detail) row.detail = detail;
      if (g.clock && g.clock.displayValue) row.trailing = g.clock.displayValue;
      return row;
    });
    cards.push({ kind: "list", title: "Goals", items, empty: state(e) === "in" ? "No goals yet" : "No goals" });
  }
  return {
    title: "Football",
    subtitle: `${leagueName(data)}, ${fmt.day(noon(day || dayOf(new Date(e.date))))}`,
    cards,
    refresh: { args: joined("game", id, day) },
    staleAfter: state(e) === "in" ? 60 : 900,
  };
}

// A day's matches in the log, where no page opens: a row a match, home, the score (or v), away and
// the minute, FT or the kick-off time.
function logDay(all, day) {
  const title = `${league}, ${fmt.day(noon(day))}`;
  if (!all.length) return log(fmt.color("muted", "No matches"), title);
  const rows = all.map((e) => {
    const [home, away] = homeAway(e);
    const type = (e.status && e.status.type) || {};
    const st = state(e);
    const when = st === "pre" ? kickoff(e) : st === "post" ? ending(e) : type.shortDetail === "HT" ? "HT" : (e.status && e.status.displayClock) || "";
    return [abbrOf(home), st === "pre" || calledOff(e) ? "v" : `${home.score ?? ""}–${away.score ?? ""}`, abbrOf(away), when];
  });
  log(title, fmt.table(rows, { align: "rllr" }));
}

// football match [<team>] [<YYYYMMDD>]: the page of a day, from a tap, gui football, or the page's
// previous, next and refresh. football game <id> [<YYYYMMDD>]: the page of one match, from a tap on
// it. Typed, or where no page opens: a day asked for goes in the log as a table, a match as its page
// in words, a team as football <team> shows it, and otherwise the live matches as football live
// lists them.
let fetched = null;
if (/^(match|game)\b/i.test(words)) {
  const rest = words.split(/\s+/).slice(1);
  const game = /^game\b/i.test(words);
  const day = rest.length && /^\d{8}$/.test(rest[rest.length - 1]) ? rest.pop() : null;
  const team = rest.join(" ");
  if (started == null || started === "action" || started === "page") {
    let data;
    try {
      data = await board(day);
    } catch (e) {
      return logFailure(e, log);
    }
    const shown = game ? gamePage(data, team, day) : dayPage(data, team, day);
    if (game && !shown) return log(fmt.color("muted", "Match not found"), "football live lists the live ones");
    if (page.show(shown)) return;
    if (game) return page.log(shown);
    if (day) return logDay(data.events || [], day);
    fetched = data.events || [];
  }
  words = (!game && team) || "live";
}


// "Fetching scores…" at once, which turns into the answer in place (log returns the line).
const pending = log(fmt.color("muted", "Fetching scores…"));
const show = (...a) => pending.set(...a);

let all;
try {
  all = fetched || (await matches());
} catch (e) {
  return logFailure(e, show);
}

if (words.toLowerCase() === "live") {
  const live = all.filter((e) => state(e) === "in");
  if (!live.length) return show(fmt.color("muted", `No live matches in ${league}`), "plugin set football league <code> picks another league");
  // One row a match: home, the score, away and the clock.
  const rows = live.map((e) => {
    const [home, away] = homeAway(e);
    const type = (e.status && e.status.type) || {};
    const clock = type.shortDetail !== "HT" ? (e.status && e.status.displayClock) || "" : "HT";
    return [abbrOf(home), `${home.score ?? ""}–${away.score ?? ""}`, abbrOf(away), clock];
  });
  return show(`${live.length} live in ${league}`, fmt.table(rows, { align: "rllr" }));
}

// A team: its live match first, then the latest or next one. A tag says how it stands, and while it's
// on, a bar shows the minutes played.
const theirs = matchesOf(all, words);
const found = theirs.find((e) => state(e) === "in") || theirs[0];
if (!found) return show(fmt.color("muted", `No match for ${words} in ${league}`), "football live lists the live ones");
const starts = Date.parse(found.date);
const when = state(found) === "pre" && Number.isFinite(starts) ? `${fmt.day(starts / 1000)} ${fmt.clock(starts / 1000)}` : "";
const tag = { in: fmt.tag("bad", "LIVE"), post: fmt.tag("muted", ending(found)), pre: fmt.tag("info", "UPCOMING") }[state(found)];
const p = state(found) === "in" ? progress(found) : null;
const bar = p == null ? "" : fmt.bars([["Minute", p, (found.status && found.status.displayClock) || ""]], { max: 1, color: "good" });
// Once it has started: the match by its teams' names as the title, then big numbers: the score
// large, with the teams under it, and the minute (HT, or FT at the end) beside it.
const [home, away] = homeAway(found);
const nameOf = (c) => (c.team && c.team.displayName) || abbrOf(c);
if (state(found) === "in" || (state(found) === "post" && !calledOff(found))) {
  const type = (found.status && found.status.type) || {};
  // An abandoned match has a score and no full time: its tag says how it ended.
  const clock = state(found) === "post" ? (type.completed === false ? null : [ending(found), "full time"])
    : type.shortDetail === "HT" ? ["HT", "half time"]
    : [(found.status && found.status.displayClock) || "", "minute"];
  const numbers = fmt.stats([[`${home.score ?? ""}–${away.score ?? ""}`, `${abbrOf(home)} v ${abbrOf(away)}`], ...(clock ? [clock] : [])]);
  show([tag, `${nameOf(home)} v ${nameOf(away)}`].filter(Boolean).join(" "), [numbers, bar].filter(Boolean).join("\n"));
} else if (calledOff(found)) {
  show([tag, `${nameOf(home)} v ${nameOf(away)}`].filter(Boolean).join(" "));
} else {
  show([tag, line(found)].filter(Boolean).join(" "), [[found.name, when].filter(Boolean).join(" · "), bar].filter(Boolean).join("\n"));
}
if (state(found) === "in") follow(found);
