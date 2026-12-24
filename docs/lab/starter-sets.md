# Starter sets

In Lab, behind `lab.starter-sets`. Apart from the privacy page, the website says nothing of it until it leaves Lab: this is the text to put back then, by page and section.

## scripting/overview.md

### Getting plugins from others

Add:

````md
### Starter sets

At the top of Get more are the starter sets, each a shader and a few plugins that go together, such as **A calm home**.
Its picture shows the shader in your theme. Tap a set for its sheet:

- Under each plugin's name is what it uses, as on the sheet before a single install.
- **Install**, or **Allow and install**, installs all of it, with the plugins switched on. If something can't be
  downloaded or installed, nothing of the set stays.
- What you have already stays as it is. The set's shader is turned on only when you use none.
- **Undo** on the message takes back everything the set brought, except a plugin or shader you changed since.
- A plugin that keeps files gets its folder on its own sheet, in the Plugins tab. To place the plugins' widgets, use
  [Arrange widgets](/guides/widgets/).

A set isn't shown when you have all of it, or while a search or a filter other than **Plugins** and **Shaders** is on.

### Installing one
````

### Your own plugins repository

Add:

````md
The list can have [starter sets](#starter-sets) too, under `sets` in the `index.json`, beside its `scripts` and
`shaders`:

```json
"sets": [
  {
    "name": "calm",
    "title": "A calm home",
    "desc": "A still pond, and the phase of the moon.",
    "shader": "pond",
    "plugins": ["sun", "moon"],
    "lines": ["$ moon", "First quarter"]
  }
]
```

- The `shader` and the 1 to 6 `plugins` are names from the same list. A set that names one the list doesn't have, or one that
  needs a newer Kolahal, isn't shown.
- `lines`, up to 8 of up to 48 characters, are written over the shader in the set's picture. One that begins with `$ ` is
  drawn as a command.
- Kolahal shows up to 8 sets of each source.
````

## scripting/shaders.md

### Getting shaders

Add:

````md
The [starter sets](/scripting/overview/#starter-sets) at the top each install a shader and a few plugins that go with it.
````
