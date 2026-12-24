# Plugins with several files

In Lab, behind `lab.plugin-files`. Apart from the privacy page, the website says nothing of it until it leaves Lab: this is the text to put back then, by page and section.

Plugins with modules run, install, update and are backed up without the switch, so *Several code files* in `scripting/overview.md` is on the website already. Only the editor's part waits here.

## scripting/editor.md

### Symbol bar

Add:

````md
- The button at the end of the row is for the plugin's [other code files](/scripting/overview/#several-code-files).
````

### Several files

Add, after **Symbol bar**:

````md
## Several files

A plugin can have [modules](/scripting/overview/#several-code-files), more code files beside its main one. The button at the end of
the symbol bar adds the first one. After that it is **Files**, a menu:

- Tap a file to open it. Files with unsaved changes have a `*`. Each has its own cursor and undo steps.
- **Add file** makes a module, up to 8.
- **Rename** and **Delete** are for the module that is open.
- **Restore** brings back a module you deleted, until you close the editor.

**Save**, **Run** and **Close** save all the files. When an error is in a module, a tap on its message opens that file at the line.
````

### Editing elsewhere

In place of:

````md
For longer plugins, you may prefer a computer. The editor opens a plugin's main file, so its
[modules](/scripting/overview/#several-code-files) are edited this way too. You can:
````

this:

````md
For longer plugins, you may prefer a computer. You can:
````

## scripting/overview.md

### Several code files

Under **Changing it**, in place of its first line and the three steps:

````md
The [plugin editor](/scripting/editor/#several-files) adds, opens, renames and deletes modules. You can also change them
elsewhere:

1. Change the file on the computer or in a text editor. If you no longer have the files, open the plugin's sheet and tap
   **Export**: it saves them all as a zip, laid out as above.
2. Zip the folder and pick the zip again, as when you added it. The same name updates the plugin.
3. Turn the plugin on again: new code always arrives switched off.
````
