// @title Chess puzzle
// @icon chess_knight
// @desc The daily chess puzzle of Lichess on a board: find the best move, then see the moves one by one. puzzle logs it, puzzle solution its moves
// @author Kolahal
// @version 1.1
// @command
// @usage [solution]
// @widget shader 4x4
// @page board
// @shaders board
// @every 1d
// @tags chess, puzzle, game, daily
// @requires 1.16.0
// @uses internet
// @connects lichess.org
// @service Lichess
// @terms https://lichess.org/terms-of-service
// @content data
//
// Talks to: lichess.org, /api/puzzle/daily (free, no key). Lichess has a new puzzle each day at midnight UTC and gives
// its puzzles to the public domain. The puzzle is asked for once a day and kept, so it is there without internet too.
//
// The card shows the position with the side to move at the bottom. A tap opens the page, where Show move plays the
// solution one move at a time, and the arrow at the left takes a move back. The board is drawn by the shader in
// shaders/board.agsl, which needs Android 13: before it, the card and the page name the pieces and their squares.
//
// A move is written with the square it leaves and the one it goes to: Rg3xe3 is the rook from g3 taking on e3.

const started = event && event.name;
const words = (argline || "").trim().split(/\s+/).filter(Boolean);
const DAY = 86400000;
// The day in UTC, as Lichess counts it.
const today = new Date().toISOString().slice(0, 10);

// ---- the puzzle, asked for once a day ----

function kept() {
  try {
    return JSON.parse(store.get("puzzle") || "null");
  } catch (e) {
    return null;
  }
}

async function fetchPuzzle(old) {
  let r;
  try {
    r = await http.get("https://lichess.org/api/puzzle/daily", { Accept: "application/json" });
  } catch (e) {
    throw new Error(`Can't reach Lichess\n${(e && e.message) || e}`);
  }
  if (r.status === 429) throw new Error("Too many requests to Lichess\nTry again in a minute");
  if (!r.ok) throw new Error(`Lichess sent an error\nHTTP ${r.status}`);
  let p;
  try {
    p = JSON.parse(r.body).puzzle || {};
  } catch (e) {
    throw new Error("Lichess sent something other than a puzzle\nTry again later");
  }
  if (!p.id || !p.fen || !Array.isArray(p.solution) || !p.solution.length) throw new Error("Lichess sent a puzzle without its position");
  // Just after midnight Lichess may still have yesterday's: it stays yesterday's, and is asked for again later.
  const same = old && old.id === p.id;
  const puzzle = {
    id: p.id, fen: p.fen, last: p.lastMove || "", solution: p.solution, rating: p.rating, plays: p.plays,
    themes: p.themes || [], day: same ? old.day : today, at: same ? old.at : Math.floor(Date.now() / 1000), asked: Date.now(),
  };
  store.set("puzzle", JSON.stringify(puzzle));
  return puzzle;
}

// Today's puzzle: the one kept, or a new one. Without internet, the last one there is, marked as [late].
async function load(again) {
  const old = kept();
  if (old && !again && (old.day === today || Date.now() - old.asked < 1800000)) return old;
  try {
    return await fetchPuzzle(old);
  } catch (e) {
    if (old) return { ...old, late: true };
    throw e;
  }
}

// ---- the position ----

// The 64 squares of a FEN, row by row from a8, each a letter (white in capitals) or "".
const read = (fen) => fen.split(" ")[0].replace(/\//g, "").replace(/\d/g, (n) => " ".repeat(Number(n))).split("").map((c) => c.trim());
const index = (name) => (8 - Number(name[1])) * 8 + "abcdefgh".indexOf(name[0]);
const nameOf = (i) => "abcdefgh"[i % 8] + (8 - Math.floor(i / 8));
const isWhite = (c) => c !== "" && c === c.toUpperCase();

// Plays a move as Lichess writes it ("e2e4", "e7e8q") on [squares], and returns it in words: "Rg3xe3", "O-O", "e7-e8=Q".
function play(squares, uci) {
  const a = index(uci.slice(0, 2));
  let b = index(uci.slice(2, 4));
  const piece = squares[a];
  const kind = piece.toUpperCase();
  squares[a] = "";
  const own = squares[b] !== "" && isWhite(squares[b]) === isWhite(piece);
  if (kind === "K" && (own || Math.abs(a - b) === 2)) {
    // Castling, written as the king's two steps or as the king on its rook (e1g1 or e1h1).
    const right = b > a;
    const row = a - (a % 8);
    const rook = row + (right ? 7 : 0);
    const saved = squares[rook];
    squares[rook] = "";
    b = row + (right ? 6 : 2);
    squares[b] = piece;
    squares[row + (right ? 5 : 3)] = saved;
    return right ? "O-O" : "O-O-O";
  }
  let takes = squares[b] !== "";
  if (kind === "P" && !takes && a % 8 !== b % 8) {
    // En passant: the pawn taken stands beside the one that moved.
    takes = true;
    squares[a - (a % 8) + (b % 8)] = "";
  }
  const more = uci[4] ? uci[4].toUpperCase() : "";
  squares[b] = more ? (isWhite(piece) ? more : more.toLowerCase()) : piece;
  return `${kind === "P" ? "" : kind}${nameOf(a)}${takes ? "x" : "-"}${nameOf(b)}${more ? `=${more}` : ""}`;
}

// The position after the first [count] moves of the solution, with those moves in words and the last one's squares.
function after(p, count) {
  const squares = read(p.fen);
  const moves = p.solution.slice(0, count).map((m) => play(squares, m));
  return { squares, moves, last: count ? p.solution[count - 1] : p.last };
}

// The pieces of one side with their squares, the king first: "Kg1 Qb5 Rg3 a2 b2".
function pieces(squares, white) {
  const found = [];
  squares.forEach((c, i) => {
    if (c && isWhite(c) === white) found.push({ c: c.toUpperCase(), at: nameOf(i) });
  });
  const order = "KQRBNP";
  found.sort((x, y) => order.indexOf(x.c) - order.indexOf(y.c) || (x.at < y.at ? -1 : 1));
  return found.map((x) => (x.c === "P" ? "" : x.c) + x.at).join(" ");
}

// The board as a shader card: the side to move at the bottom. [foot]: with room for the card's words.
function board(p, at, foot) {
  const numbers = at.squares.map((c) => (c ? "PNBRQKpnbrqk".indexOf(c) + 1 : 0));
  const turned = black(p);
  const place = (name) => (/^[a-h][1-8]$/.test(name) ? (turned ? 63 - index(name) : index(name)) + 1 : 0);
  return {
    kind: "shader",
    shader: "board",
    params: { start: place(at.last.slice(0, 2)), goal: place(at.last.slice(2, 4)), foot: foot ? 1 : 0 },
    data: { squares: turned ? numbers.reverse() : numbers },
    alt: `${side(p)} to solve. White: ${pieces(at.squares, true)}. Black: ${pieces(at.squares, false)}`,
  };
}

const black = (p) => p.fen.split(" ")[1] === "b";
const side = (p) => (black(p) ? "Black" : "White");
const link = (p) => `https://lichess.org/training/${p.id}`;

// Whether this phone draws shaders. Before Android 13 shader.picture gives null; later, a shader that isn't there is an
// error, and nothing is drawn.
function draws() {
  try {
    return shader.picture({ shader: "none" }) != null;
  } catch (e) {
    return true;
  }
}

// How long the puzzle is today's: until ten minutes past the next midnight UTC. A day old already, half an hour.
const fresh = (p) => (p.day === today ? Math.max(60, Math.ceil((DAY - (Date.now() % DAY)) / 1000) + 600) : 1800);

// ---- the card ----

function showCard(p) {
  const at = after(p, 0);
  const card = draws()
    ? board(p, at, true)
    : { kind: "text", title: "Chess puzzle", text: `White: ${pieces(at.squares, true)}\nBlack: ${pieces(at.squares, false)}` };
  widget.show({
    ...card,
    ...(card.kind === "shader" ? { label: `${side(p)} moves` } : { note: `${side(p)} to move` }),
    tap: { args: "board", page: "plugin", label: "Open the puzzle" },
    menu: [{ label: "Solve on Lichess", url: link(p) }],
    staleAfter: fresh(p),
  });
}

// ---- the page ----

const count = (n) => String(n).replace(/\B(?=(\d{3})+$)/g, ",");
// Lichess names a theme "mateIn2" or "kingsideAttack": in words, "mate in 2".
const theme = (t) => t.replace(/([a-z])([A-Z0-9])/g, "$1 $2").toLowerCase();

function showPage(p, step) {
  const at = after(p, step);
  const all = p.solution.length;
  const cards = [];
  if (draws()) cards.push({ ...board(p, at, false), size: "4x4" });
  cards.push({
    kind: "list",
    title: "Moves",
    ...(step ? { badge: `${step} of ${all}` } : {}),
    items: at.moves.map((m, i) => ({ title: m, trailing: (i % 2 === 0) === black(p) ? "Black" : "White" })),
    empty: `Find the best move for ${side(p)}`,
  });
  cards.push({
    kind: "text",
    title: "Position",
    text: `White: ${pieces(at.squares, true)}\nBlack: ${pieces(at.squares, false)}`,
  });
  const about = [];
  if (p.rating) about.push({ title: "Rating", icon: "leaderboard", trailing: String(p.rating) });
  if (p.plays) about.push({ title: "Times played", icon: "group", trailing: count(p.plays) });
  // What the puzzle is about gives the answer away, so it waits for the last move.
  if (step === all && p.themes.length) about.push({ title: "Themes", icon: "sell", detail: p.themes.map(theme).join(", ").replace(/^./, (c) => c.toUpperCase()) });
  about.push({ title: "Solve on Lichess", icon: "open_in_new", tap: { url: link(p) } });
  cards.push({ kind: "list", title: "About", items: about, ...(p.late ? { footer: "Can't reach Lichess: this is the last puzzle" } : {}) });

  const page_ = {
    title: "Chess puzzle",
    subtitle: `${fmt.day(p.at)}, ${step === all ? "solved" : step ? `move ${step} of ${all}` : `${side(p)} to move`}`,
    cards,
    buttons: [step < all
      ? { label: "Show move", icon: "play_arrow", args: `board ${step + 1} ${p.id}` }
      : { label: "Start over", icon: "replay", args: `board 0 ${p.id}` }],
    refresh: { args: "refresh" },
    staleAfter: fresh(p),
  };
  if (step) page_.previous = { label: step === 1 ? "Start" : `Move ${step - 1}`, args: `board ${step - 1} ${p.id}` };
  return page.show(page_);
}

// ---- the run ----

// On its timer it only fetches for a card: with none on the widgets page there is nothing to keep it for.
if (started === "every" && !allowed("widget")) return;

const act = words[0] || "";
if (act && !["board", "refresh", "solution"].includes(act)) return log(fmt.color("muted", "Usage: puzzle [solution]"));

const p = await load(act === "refresh");
if (started === "widget" || started === "every" || act === "refresh" || p.asked > Date.now() - 60000) showCard(p);
if (started === "widget" || started === "every") return;

if (act !== "solution") {
  // A page left open since yesterday asks for a move of another puzzle: today's starts at its first position.
  const step = words[2] && words[2] !== p.id ? 0 : Math.min(Math.max(parseInt(words[1], 10) || 0, 0), p.solution.length);
  if (showPage(p, step)) return;
}

// Typed, or where no page opens: the board in letters, White in capitals.
if (act === "solution") {
  return log(fmt.bold("Solution"), after(p, p.solution.length).moves.join("  "), { url: link(p) });
}
const at = after(p, 0);
const rows = [0, 1, 2, 3, 4, 5, 6, 7].map((r) => `${8 - r} ${at.squares.slice(r * 8, r * 8 + 8).map((c) => c || ".").join(" ")}`);
if (black(p)) rows.reverse().forEach((r, i) => { rows[i] = `${r[0]} ${r.slice(2).split(" ").reverse().join(" ")}`; });
rows.push(`  ${(black(p) ? "h g f e d c b a" : "a b c d e f g h")}`);
log(`Chess puzzle${p.day === today ? "" : `, ${fmt.day(p.at)}`}: ${side(p)} to move`, rows.join("\n"), {
  url: link(p),
  mono: "1",
  actions: [["Solution", "solution"]],
});
