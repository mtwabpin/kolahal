// @title Template: page (JavaScript)
// @desc A starting point for a page of its own, in JavaScript: a card whose tap opens it, titled lists, Add, and the same page in the log
// @author Kolahal
// @version 1.0
// @command
// @widget stat 2x1
// @page list
// @tags template, widget, javascript, page
// @requires 0.5.38
//
// The JavaScript version of template-page.
// A tap on the card opens the page at once and runs this plugin with "list" to fill it; so does
// `gui template-page-js` (the @page line). Typed, `template-page-js` gets false from page.show, and
// page.log writes the same page to the log. As on every page: the title names the thing and the
// subtitle the part shown; each list has a title, its count as the badge; a figure has a field of
// its own; Add is the one button, Remove is in a row's long-press menu, and Refresh is the page's.
// The ideas stay in store, a time and a text to a line. Nothing leaves the phone.

const ideas = (store.get("ideas") || "").split("\n").filter(Boolean)
  .map((line) => ({ at: Number(line.slice(0, line.indexOf(" "))), text: line.slice(line.indexOf(" ") + 1) }));

const save = () => store.set("ideas", ideas.map((idea) => `${idea.at} ${idea.text}`).join("\n"));
const n = Number(args[1]);
if (args[0] === "add" && event && event.values) {
  ideas.unshift({ at: Math.floor(Date.now() / 1000), text: event.values.text });
  save();
} else if (args[0] === "remove" && ideas[n - 1]) {
  ideas.splice(n - 1, 1);
  save();
}

// The card shows the figure the page's subtitle starts with, and its tap opens the page.
widget.show({ value: ideas.length, label: "Ideas", tap: { args: "list", page: "plugin", label: "Open the ideas" } });
if (event && event.name === "widget") return;

// Newest first, a list for this week and one for the rest; each row's age at its end.
const week = [], earlier = [];
ideas.forEach((idea, i) => {
  const rows = Date.now() / 1000 - idea.at < 7 * 86400 ? week : earlier;
  rows.push({ title: idea.text, trailing: fmt.ago(idea.at), menu: [
    { label: "Remove", args: `remove ${i + 1}`, danger: true, form: { title: "Remove this idea?", button: "Remove" } },
  ] });
});
const cards = [
  { kind: "list", title: "This week", badge: String(week.length), items: week, empty: "None this week. Tap Add to write one" },
];
if (earlier.length) cards.push({ kind: "list", title: "Earlier", badge: String(earlier.length), items: earlier });

const add = { label: "Add", icon: "add", args: "add", form: { title: "New idea", button: "Add", fields: [
  { name: "text", kind: "text", label: "Idea", max: 80 },
] } };
const p = {
  title: "Ideas", subtitle: ideas.length === 1 ? "1 idea" : `${ideas.length} ideas`,
  cards, buttons: [add], refresh: { args: "list" },
};
if (!page.show(p)) page.log(p);
