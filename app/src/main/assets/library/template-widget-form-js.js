// @title Template: widget with forms (JavaScript)
// @desc A starting point for a widget that asks for values, in JavaScript: a list with a + that adds a row, and Remove on a long-press
// @author Kolahal
// @version 1.1
// @widget list 4x2
// @tags template, widget, javascript, form
// @requires 0.5.33
//
// The JavaScript version of template-widget-form.
// A tap on the + opens a sheet that Kolahal draws from the form below. Save runs this plugin
// again with the action's args ("add"), and the values in event.values, by field name.
// A long-press on a row shows its menu: Remove asks first, as its form has no fields.
// The rows stay in store, one to a line. Nothing leaves the phone.

const rows = (store.get("rows") || "").split("\n").filter(Boolean);

const values = event && event.values;
const n = Number(args[1]);
if (args[0] === "add" && values) {
  // form.error keeps the sheet open with the message under the field.
  if (rows.length >= 12) return form.error("The list has 12 rows already", "text");
  rows.push(values.text);
  store.set("rows", rows.join("\n"));
} else if (args[0] === "remove" && rows[n - 1] !== undefined) {
  rows.splice(n - 1, 1);
  store.set("rows", rows.join("\n"));
}

const items = rows.map((text, i) => ({
  title: text,
  menu: [
    { label: "Remove", args: `remove ${i + 1}`, danger: true,
      form: { title: `Remove ${text}?`, button: "Remove" } },
  ],
}));

const add = { args: "add", label: "Add a row", form: { button: "Add", fields: [
  // notIn: "Already in the list" shows as you type, before anything runs.
  { name: "text", kind: "text", label: "Text", max: 80, notIn: rows },
] } };
widget.show({ title: "Rows", items, empty: "Nothing yet. Tap + to add a row", button: { icon: "add", tap: add } });
