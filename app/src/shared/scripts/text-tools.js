// text-tools.js — the length of a text, and it in capitals, tidied or sorted: a tap copies one. No network.
// @command
// @desc The words and characters of a text you paste, type or share, and it in upper, lower or title case, tidied or with sorted lines, to copy. text-tools [<text>]
// @usage [paste|clear|copy <version>|<text>]
// @title Text tools
// @icon match_case
// @author Kolahal
// @version 1.0
// @widget list 4x2
// @page show
// @share text
// @uses clipboard
// @tags text, words, count, case, capitals, sort, clipboard
// @requires 1.16.0
//
// Usage:
//   gui text-tools             the page: Paste a copied text, or Type a short one
//   text-tools paste           the copied text's words, characters and versions, in the log
//   text-tools some words      the same of the words typed
//   text-tools                 the same of the text it has
//   text-tools copy upper      copies a version: upper, lower, title, sentence, tidy, line, sorted or unique
//   text-tools clear           forgets the text
//   Share, then Kolahal plugin, in another app gives it a text too
//
// Its widget, once you placed it on the widgets page, shows the number of words and characters and
// the versions of the text. The icon at its top takes the copied text, a tap on a version copies it, and a tap
// elsewhere opens the page, which has the text itself and the number of lines too.
// Only versions that differ from the text are listed, so sorted lines need two lines or more.
//
// The text stays in its store on this phone until another replaces it or Clear removes it. It needs
// the clipboard to take a text and to copy one. A copy that its app marked as sensitive, such as a
// password manager's, is never read: Kolahal keeps it from plugins.

// The longest text it takes, in characters. Capitals can make a text longer (ß becomes SS), and a copy
// has room for 100,000.
const MAX = 50000;

const started = event && event.name;
const cmd = (args[0] || "").toLowerCase();

// ---- the versions -----------------------------------------------------------------------------------------

const LETTER = /\p{L}/u;
// A word: letters, their marks and digits, with an apostrophe, a point or a hyphen inside it.
const WORD = /[\p{L}\p{N}][\p{L}\p{M}\p{N}]*(?:['’.\-_][\p{L}\p{N}][\p{L}\p{M}\p{N}]*)*/gu;
// Chinese and Japanese are written without spaces: each of their characters counts as a word.
const HAN = /[\p{Script=Han}\p{Script=Hiragana}\p{Script=Katakana}]/gu;

// [text] with its first letter as a capital: `"hello` too, but not the h in `3 hours`.
const capital = (text) => {
  const chars = Array.from(text);
  const at = chars.findIndex((c) => LETTER.test(c) || /\p{N}/u.test(c));
  if (at >= 0) chars[at] = chars[at].toUpperCase();
  return chars.join("");
};
const title = (text) => text.toLowerCase().replace(WORD, capital);
const sentence = (text) => text.toLowerCase().split(/((?:[.!?…]["'”’)]*\s+)|\n+)/).map((part, i) => (i % 2 ? part : capital(part))).join("");
const tidy = (text) => text.split("\n").map((line) => line.replace(/\s+/g, " ").trim()).join("\n").replace(/\n{3,}/g, "\n\n").trim();
const oneLine = (text) => text.replace(/\s+/g, " ").trim();

// Lines from A to Z, whatever their capitals and accents, with 2 before 10. Empty lines are left out.
const key = (line) => line.trim().normalize("NFD").replace(/\p{M}/gu, "").toLowerCase().split(/(\d+)/);
const compare = (a, b) => {
  for (let i = 0; i < Math.min(a.length, b.length); i++) {
    if (a[i] === b[i]) continue;
    const by = i % 2 ? Number(a[i]) - Number(b[i]) : 0;
    return by || (a[i] < b[i] ? -1 : 1);
  }
  return a.length - b.length;
};
const sorted = (text) => {
  const lines = text.split("\n").filter((line) => line.trim() !== "");
  return lines.length < 2 ? text : lines.map((line) => ({ line, by: key(line) })).sort((a, b) => compare(a.by, b.by)).map(({ line }) => line).join("\n");
};
// Each line once, where it came first. Empty lines stay: they part the text.
const unique = (text) => {
  const seen = new Set();
  return text.split("\n").filter((line) => {
    const same = line.trim();
    if (same !== "" && seen.has(same)) return false;
    seen.add(same);
    return true;
  }).join("\n");
};

const VERSIONS = [
  { id: "upper", name: "Upper case", icon: "uppercase", make: (text) => text.toUpperCase() },
  { id: "lower", name: "Lower case", icon: "lowercase", make: (text) => text.toLowerCase() },
  { id: "title", name: "Title case", icon: "titlecase", make: title },
  { id: "sentence", name: "Sentence case", icon: "match_case", make: sentence },
  { id: "tidy", name: "Without extra spaces", icon: "format_clear", make: tidy },
  { id: "line", name: "On one line", icon: "wrap_text", make: oneLine },
  { id: "sorted", name: "Sorted lines", icon: "sort_by_alpha", make: sorted },
  { id: "unique", name: "Without repeated lines", icon: "filter_list", make: unique },
];

// ---- the text it has --------------------------------------------------------------------------------------

let text = store.get("text") || "";

const count = (n, one) => `${String(n).replace(/\B(?=(\d{3})+$)/g, ",")}${one ? ` ${one}${n === 1 ? "" : "s"}` : ""}`;
const figures = () => {
  const han = (text.match(HAN) || []).length;
  return {
    words: han + (text.replace(HAN, " ").match(WORD) || []).length,
    characters: Array.from(text).length,
    bare: Array.from(text.replace(/\s/g, "")).length,
    lines: text === "" ? 0 : text.split("\n").length,
  };
};

// Takes [given] as the text. Returns why not, or null.
const take = (given) => {
  const next = String(given || "").replace(/\r\n?/g, "\n");
  if (next.trim() === "") return "There is no text to paste. Copy one first";
  if (next.length > MAX) return `The text is too long: ${count(next.length)} characters, and ${count(MAX)} is the most`;
  text = next;
  store.set("text", text);
  return null;
};

// ---- the card and the page --------------------------------------------------------------------------------

// The start of [version] on one line, as a row shows it. Cut before it is joined, as a text can be long.
const start = (version) => {
  const chars = Array.from(version.slice(0, 600).replace(/\s*\n\s*/g, " · ").replace(/\s+/g, " ").trim());
  return chars.length > 100 ? `${chars.slice(0, 99).join("")}…` : chars.join("");
};
// One row for each version that differs from the text; [copied] is the one just copied.
const rows = (copied) => VERSIONS.map((version) => ({ ...version, result: version.make(text) }))
  .filter(({ result }) => result !== text && result !== "")
  .map(({ id, name, icon, result }) => ({
    title: name, detail: `“${start(result)}”`, icon, // in quotes, as a detail would get a capital
    trailing: id === copied ? fmt.color("good", "Copied") : undefined,
    tap: { args: `copy ${id}`, label: "Copy" },
  }));

const fillWidget = (copied) => {
  const { words } = figures();
  widget.show({
    // The count is the title, which leaves more of the card for the versions.
    title: text === "" ? "Text tools" : count(words, "word"), icon: "match_case",
    items: text === "" ? [] : rows(copied),
    empty: text === "" ? "No text yet" : "No other version of this text",
    emptyDetail: text === "" ? "Copy a text, then tap the icon above" : undefined,
    button: { icon: "content_paste", tap: { args: "paste", label: "Paste" } },
    tap: { args: "show", page: "plugin", label: "Open the text" },
    staleAfter: 604800,
  });
};

const thePage = (copied) => {
  const buttons = [
    { label: "Paste", icon: "content_paste", args: "paste" },
    { label: "Type", icon: "keyboard", args: "type", form: { title: "Type a text", button: "Use", fields: [
      { name: "text", kind: "text", label: "Text", max: 200 },
    ] } },
  ];
  if (text === "") {
    return { title: "Text", subtitle: "Words, capitals and lines", buttons, cards: [
      { kind: "list", items: [], empty: "No text yet. Copy one and tap Paste, or tap Type" },
    ] };
  }
  const { words, characters, bare, lines } = figures();
  buttons.push({ label: "Clear", icon: "delete", args: "clear", danger: true, form: { title: "Forget this text?", button: "Clear" } });
  // A page keeps 2,000 characters of a text. A longer one ends with "…"; its versions are made of all of it.
  const chars = Array.from(text.slice(0, 4000));
  return { title: "Text", subtitle: count(words, "word"), buttons, cards: [
    { kind: "stat", size: "4x1", value: count(characters), label: characters === 1 ? "Character" : "Characters", more: [
      { value: count(bare), label: "Without spaces" }, { value: count(lines), label: lines === 1 ? "Line" : "Lines" },
    ] },
    { kind: "list", title: "Tap to copy", items: rows(copied), empty: "No other version of this text" },
    { kind: "text", title: "The text", text: chars.length > 1900 ? `${chars.slice(0, 1900).join("")}…` : chars.join("") },
  ] };
};
const show = (copied) => { const p = thePage(copied); if (!page.show(p)) page.log(p); };

// ---- the run ----------------------------------------------------------------------------------------------

// On the card and the page a failure is an error, which both show; typed, it is a line.
const fail = (why) => {
  if (started) throw new Error(why);
  log(fmt.color("bad", why));
};

if (started === "share") {
  const why = take(event.text);
  if (why) return log(fmt.color("bad", why));
  fillWidget();
  const { words, characters } = figures();
  return log(`${count(words, "word")}, ${count(characters, "character")}`, "gui text-tools opens the shared text");
}

let copied;
if (cmd === "paste" && args.length === 1) {
  const why = take(clipboard.get());
  if (why) return fail(why);
} else if (cmd === "type" && event && event.values) {
  take(event.values.text);
} else if (cmd === "clear" && args.length === 1) {
  text = "";
  store.set("text", null);
  if (!started) {
    fillWidget();
    return log("Text removed");
  }
} else if (cmd === "copy" && args.length === 2) {
  const version = VERSIONS.find(({ id }) => id === args[1].toLowerCase());
  if (!version) return fail(`No version called ${args[1]}. There are ${VERSIONS.map(({ id }) => id).join(", ")}`);
  if (text === "") return fail("There is no text yet");
  clipboard.set(version.make(text));
  copied = version.id;
  if (!started) return log(`Copied: ${version.name.toLowerCase()}`);
} else if (!started && args.length > 0 && !(cmd === "show" && args.length === 1)) {
  const why = take(argline);
  if (why) return fail(why);
}

fillWidget(copied);
// On the card, Copied shows for a moment, then the card is as before.
if (copied && event && event.widget) {
  await sleep(2000);
  fillWidget();
}
// The page shows for gui text-tools (show), a tap on the card's text and the page's own taps. A tap on the
// card's icon or on one of its versions changes the card alone.
if (started === "widget" || (event && event.widget && cmd !== "show")) return;
show(copied);
