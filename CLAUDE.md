# Working on Kolahal

The instructions are in `docs/`. This page only says where, so that nothing is written twice.

- **Before a change**, read its recipe in `docs/developing.org`, under "Common changes": a command, a setting, a plugin function, a
  widget kind and more, each with every place it touches and the test that notices a forgotten one.
- **How a part works**: `docs/codebase-guide.org`. Look for the heading you need; it is long.
- **What is known and open**: `docs/tasks.org`.
- **Release notes**: the skill in `.claude/skills/release-notes`.

## Rules

- Three layers, each using only those below: `ui/`, then `terminal/`, then all other packages (the Model). `LayersTest` checks it.
- **After a fix, look for its sisters.** Search the code for every other place with the same fault, and repair them in the same
  piece of work. Then close the kind of fault: one shared function, and where the source can show it, a test that reads the source
  (`TextCutsTest`, `StoresTest`).
- A change of what is stored that takes several steps (read, decide, write) is one function in the Model, in one transaction.
  `:script` and home write to the same database.
- Text that shows or is stored is cut with `takeWhole`, not `take`.
- A new screen takes the values and functions it needs, not the whole `TerminalViewModel`.
- Never change the copies in `app/src/shared/`: they come from kolahal-scripts (`tools/copy-shared.mjs`).
- One thing in each commit. The message says what was wrong and why, and ends with the tests.

## Checks

- Once after a clone: `git config core.hooksPath .githooks`. The hook keeps the `REVIEWED` line of each source file;
  only the maintainer sets it to `yes`.
- `./gradlew :app:testDebugUnitTest`, then `./gradlew :app:compileDebugAndroidTestKotlin`: one after the other, as side by side they
  run out of memory.
- The device tests change the app's settings and data. Run them on an emulator (`tools/device-tests.sh`), never on a phone in use.
