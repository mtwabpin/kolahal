import { defineRouteMiddleware } from '@astrojs/starlight/route-data';
import { DIRECT_DOWNLOADS, PLAY_PUBLIC } from './release';

/**
 * Starlight route middleware (astro.config.mjs → routeMiddleware). It does two things: it marks the sections in Lab in
 * "On this page", and it keeps the install page's description right. Front matter can't follow a switch, so once
 * Kolahal is public on Google Play (PLAY_PUBLIC, release.ts) this gives the install page a description that says
 * so, in the page's meta tags too. While PLAY_PUBLIC is off it leaves that page alone.
 */
const INSTALL = DIRECT_DOWNLOADS
	? 'Install Kolahal from Google Play or download the APK, then make it your home app.'
	: 'Install Kolahal from Google Play, then make it your home app.';

/** A heading with the Lab tag (src/lib/lab-tag.mjs): its words, without the tag. */
const LAB_HEADING = /^#{2,6}\s+(.+?)\s*<Lab\s+feature="[^"]+"\s*\/>\s*$/gm;
const words = (text: string) => text.replace(/[`*_\\]/g, '').trim();

interface TocItem {
	text: string;
	children: TocItem[];
}

/** "On this page" lists the headings as plain text, without their tags: a section in Lab says so after its name. */
function markLab(items: TocItem[], inLab: Set<string>) {
	for (const item of items) {
		if (inLab.has(words(item.text))) item.text += ' · Lab';
		markLab(item.children, inLab);
	}
}

export const onRequest = defineRouteMiddleware((context) => {
	const route = context.locals.starlightRoute;
	const inLab = new Set([...(route.entry.body ?? '').matchAll(LAB_HEADING)].map((m) => words(m[1])));
	if (inLab.size && route.toc) markLab(route.toc.items, inLab);
	if (!PLAY_PUBLIC || route.id !== 'getting-started/install') return;
	route.entry.data.description = INSTALL;
	for (const tag of route.head) {
		const attrs = tag.attrs;
		if (tag.tag === 'meta' && attrs && (attrs.name === 'description' || attrs.property === 'og:description')) {
			attrs.content = INSTALL;
		}
	}
});
