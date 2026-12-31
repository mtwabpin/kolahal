# Kolahal website

The website and user guide for Kolahal, built with [Astro](https://astro.build) and
[Starlight](https://starlight.astro.build). It is published to GitHub Pages by
`.github/workflows/site.yml` on every push to `master` that touches `site/`, once the version in
`package.json` is released: until then the Release run deploys it. (The maintainer's
own notes, on the code and on releases, are in `docs/` at the repository root; they aren't part of
the site.)

```sh
cd site
pnpm install
pnpm dev          # http://localhost:4321/kolahal/
pnpm build        # static site in dist/, then checks every internal link
pnpm preview      # serve dist/
```

## Layout

```
site/
├── astro.config.mjs        site URL, base path, sidebar, theme settings
├── CAPTURES.md             the captures of the app the site needs, and how to take each one
├── scripts/check-links.mjs post-build link, anchor and new-tab checker (part of pnpm build)
├── scripts/check-feed.mjs  post-build check of the blog's feed: its links and one item per post (part of pnpm build)
├── scripts/check-shaders.mjs compiles every shader in Get shaders, and the app's templates, with the Shader preview's CanvasKit (part of pnpm build)
├── scripts/check-gallery.mjs the Shader gallery's logic: the list, search, filters and address, and the uniforms its pictures get (part of pnpm build)
├── scripts/check-rules.mjs what the Script check reads from a plugin, against scripts/plugin-cases.json, which the app's tests read too (part of pnpm build)
├── scripts/check-plugin-files.mjs how the Script check puts a plugin's files together: its main file and modules (part of pnpm build)
├── scripts/copy-rules.mjs  copies kolahal-scripts' tools/rules.mjs for the Script check, or checks the copy
├── public/favicon.svg
└── src/
    ├── assets/             logo, screenshots and scenes (optimized by astro:assets)
    │   └── shots/          the captures of the app by name, one folder for each part (CAPTURES.md)
    ├── components/         Starlight overrides, the home page's sections, the tour's and gallery's parts
    ├── content/docs/       the pages (.md / .mdx); the folder structure is the URL structure
    ├── data/themes.json    the app's built-in themes, exported from the app (tools/export-themes.mjs)
    ├── data/api-names.json the API's names, for the Script check (kept current by SiteScriptCheckTest)
    ├── content/docs/blog/  the blog's posts; a post with a `date` is in the RSS feed, newest first
    ├── lib/rules.mjs       kolahal-scripts' rules, copied (scripts/copy-rules.mjs), with rules.source.json
    ├── lib/plugin-files.mjs which of the files given to the Script check is the main one, and its modules
    ├── lib/lab-tag.mjs     the Lab tag: `<Lab feature="…" />` in a page, .md or .mdx
    ├── lib/rss.mjs         the blog's RSS feed as text: posts in, XML out
    ├── pages/blog/rss.xml.js the feed at /blog/rss.xml, from the docs collection's posts
    ├── gallery.ts          the gallery's pictures, one line each
    ├── links.ts            links that leave the site open in a new tab
    ├── shots.ts            pictures by name, and their light-theme twins
    ├── tools/              what the Shader preview and the Shader gallery share: shader-meta.js (the app's ShaderMeta in JavaScript),
    │                       shader-engine.js (home, the uniforms, compiling and drawing), shader-sample.js (what stands in for a phone),
    │                       shader-list.js (the shared shaders, search and filters), shader-store.js (reading them, kept for the visit),
    │                       shader-pictures.js (the gallery's pictures), canvaskit.mjs
    └── styles/
        ├── tokens.css      the site's colors and type, light and dark (--s-*)
        └── site.css        the look: Starlight mapped to the tokens, and the app's palette (--k-*)
```

## The look

The home page opens on a scene from Kolahal's own shaders, which fades to the next every few
seconds: `mountains`, `pond` and `dunes`, drawn in the site's light or dark theme, with a phone
showing home over the same scene. The page under it is the color the scene fades into. The pictures in
`src/assets/scenes/` are drawn from the shader files in `app/src/shared/shaders/`, so they are
the app's scenes, not illustrations of them: `tools/site-scenes.sh` draws them all again. Headings
are in Bricolage Grotesque, text in Instrument Sans, and JetBrains Mono is kept for code, commands and
what a phone shows. A phone's screen and the theme cards keep the app's own colors, from
`src/data/themes.json`. How every picture is made again, in this theme or another:
`docs/pictures.org` at the repository's root.

The tour (`/tour/`) is a page of short parts, each with screenshots, a command to try and a link to
the guide. Its pictures, the gallery's and the hero's phone are taken by name from
`src/assets/shots/` (`src/shots.ts`): until a capture is there, the page shows one picture fewer.
`CAPTURES.md` lists every capture and how to take it.

## The shader gallery

`/shaders/` lists what kolahal-scripts publishes for the site's version (`version` in `package.json`), read when the page is
opened, as the app reads it: a shader shared later is there without a new build. No picture of it is a file: each is drawn in
the visitor's browser. A shader that needs something of a phone (a photo, the screen time, a touch) gets a sample from
`src/tools/shader-sample.js`, which also has the hour each picture is drawn at. A card opens the Shader preview with
`?shader=<name>`, which is the address to share.

## Features in Lab

A feature that is in the app's Lab (`Lab.kt`) is documented when it is added, in the page and section where it belongs, with its tag
on each heading, list item and table row that is about it: `### Card layouts <Lab feature="card-layouts" />`. The tag's name is the
feature's in `Lab.kt`, in lower case with `-` for `_`. The tag changes neither the heading's text nor its anchor. The feature also has
a line on the Lab page (`reference/lab.md`), which its tags link to, and one on the privacy page, under Features in Lab.
How to open Lab is told on Discord only: the Lab page sends readers there, and no page says how.

When the feature leaves Lab, delete its tags (`grep -rn 'feature="card-layouts"' src/content/docs`) and its line on the Lab page. The
text stays: write it so that it is right without the tag. `SiteLabTest`, among the app's unit tests, fails for a feature without a tag
and for a tag whose feature isn't in Lab. After a change to `lib/lab-tag.mjs` itself, delete `.astro/` and `node_modules/.astro/`:
Astro keeps the pages it rendered before.

## Adding a picture to the gallery

1. Put the picture in `src/assets/` (a new capture in `src/assets/shots/<part>/`, as a PNG).
2. Add one line for it to `src/gallery.ts`, under its section, in the guide's order:
   `{ section: 'widgets', file: 'shots/widgets/page.png', caption: 'The widgets page', alt: 'What it shows', href: '/guides/widgets/#the-widgets-page' },`
3. `pnpm build` checks the link; the picture's size comes from its file.

Links that leave the site open in a new tab: the Markdown link plugin in `astro.config.mjs` does it
for the pages' text, and components use `external()` from `src/links.ts`. `pnpm build` fails on a
link to another site that doesn't.

Links between pages start at the site root without the base (`/reference/commands/#widgets`);
a small plugin in `astro.config.mjs` adds the base, so the site works under any base path and from
URLs with or without the trailing slash. Do not write relative links (`../commands/`): they break
when a page is opened without its slash, and `pnpm build` fails on them, as it does on any broken
link or anchor.

## Hosting somewhere else

`site` and `base` are at the top of `astro.config.mjs`:

```js
const SITE = process.env.DOCS_SITE ?? 'https://mtwabpin.github.io';
const BASE = process.env.DOCS_BASE ?? '/kolahal';
```

For a fork, change them to `https://<user>.github.io` and `/<repo>`, or set `DOCS_SITE` /
`DOCS_BASE` when building. Use `BASE = '/'` for a custom domain or a `<user>.github.io` repository.
The link checker reads `DOCS_BASE` too.

In the repository's **Settings → Pages**, set the source to **GitHub Actions** once.

Dependency versions are pinned exactly in `package.json`, and `pnpm-lock.yaml` is committed;
CI installs with `pnpm install --frozen-lockfile`. The pnpm version is pinned by
`packageManager` in `package.json`; run `corepack enable` once if `pnpm` is not on your PATH.
