import pkg from '../package.json';

/**
 * The release these pages describe, and its APKs on GitHub (the full build and the Play build). The version is site/package.json's,
 * which every release bumps together with the app, so the links follow each release.
 */
export const VERSION: string = pkg.version;

const REPO = 'https://github.com/mtwabpin/kolahal';
const DOWNLOAD = `${REPO}/releases/download/v${VERSION}`;

export const APK = `${DOWNLOAD}/kolahal-${VERSION}.apk`;
export const PLAY_APK = `${DOWNLOAD}/kolahal-${VERSION}-play.apk`;
export const RELEASES = `${REPO}/releases`;

/**
 * Whether the site offers the APKs on GitHub. Off while Kolahal is in alpha testing on Google Play: the site
 * offers only the alpha test and the Play Store. Turn it on when Kolahal is public on Google Play, and the site
 * is back as it was: the APK buttons, sideloading, the Play Protect help, the full build next to the Play build,
 * `update` and the other download notes. Pages that change with it: `<name>.alpha.mdx` replaces `<name>.mdx`
 * while it is off (content.config.ts), and `<Downloads>` shows or hides a part of a page (components/Downloads.astro).
 *
 * To preview the other state without changing this file: `PUBLIC_DIRECT_DOWNLOADS=true pnpm build` (or `=false`).
 */
const DIRECT_DOWNLOADS_ON = false;

const override = import.meta.env.PUBLIC_DIRECT_DOWNLOADS;
export const DIRECT_DOWNLOADS: boolean = override === 'true' ? true : override === 'false' ? false : DIRECT_DOWNLOADS_ON;

/** Kolahal's page on the Play Store. */
export const PLAY_STORE = 'https://play.google.com/store/apps/details?id=com.mtwabpin.kolahal';

/**
 * Whether Kolahal is public on Google Play (in production), not only in the closed test. Independent of
 * DIRECT_DOWNLOADS: all four pairs work. Turn it on once Google has approved production and the release is out
 * there (docs/release/README.org → Going public). With it on:
 * - no banner about the test (components/Banner.astro);
 * - the home page's first button and its Install row go to the Play Store page (Hero.astro, NextSteps.astro);
 * - the install page says to install from Google Play: `<PlayPublic>` shows or hides a part of a page
 *   (components/PlayPublic.astro), and routeData.ts gives the page a description to match;
 * - the test's page (getting-started/play-testing) is left out of the site and the sidebar, and its address
 *   sends people to the install page (content.config.ts, astro.config.mjs);
 * - the release workflow links the Play Store page instead of the test: .github/workflows/release.yml reads
 *   the line below, so keep its form, `const PLAY_PUBLIC_ON = true;` or `= false;`.
 *
 * To preview the other state without changing this file: `PUBLIC_PLAY_PUBLIC=true pnpm build` (or `=false`).
 */
const PLAY_PUBLIC_ON = false;

// process.env too: astro.config.mjs reads this file as well, and its import.meta.env has no PUBLIC_ values.
const playOverride = import.meta.env.PUBLIC_PLAY_PUBLIC ?? process.env.PUBLIC_PLAY_PUBLIC;
export const PLAY_PUBLIC: boolean = playOverride === 'true' ? true : playOverride === 'false' ? false : PLAY_PUBLIC_ON;
