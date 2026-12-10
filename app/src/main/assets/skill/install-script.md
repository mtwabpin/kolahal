**A plugin**, on the phone:

1. `plugin new <name>` for Lua, `plugin new <name>.js` for JavaScript. The editor opens with a template. A name is lowercase letters, digits, `-` and `_`, at most 40, and not a built-in command's name.
2. Replace the template with the code, then tap **Save**. Saving points out unknown API names, a call that lacks its `@uses` line, and header lines it can't read. A plugin you made and saved may use what its `@uses` line names. `@every` and `@at` lines set its timers on saving.
3. Run it: a command by its name (`<name> args…`), any plugin with `plugin run <name> [args…]`.
4. As needed: `plugin notify <name> on` lets `notify` post; `plugin pin <name>` shows its status line at the top of home; for a widget, run `widget add` and pick it in the **Kolahal** group. A plugin can't do any of these itself.

**A plugin as a file**: save it as `<name>.lua` or `<name>.js` (the file name is its name, with the rules above), then **Plugins → Add plugin → Import a file**, or put it in the folder picked with `plugin dir` and type `plugin import`. A plugin from a file arrives switched off: `plugin on <name>` switches it on and allows what it declares.
