import { defineRouteMiddleware } from '@astrojs/starlight/route-data';
import { DIRECT_DOWNLOADS, PLAY_PUBLIC } from './release';

/**
 * Starlight route middleware (astro.config.mjs → routeMiddleware). Front matter can't follow a switch, so once
 * Kolahal is public on Google Play (PLAY_PUBLIC, release.ts) this gives the install page a description that says
 * so, in the page's meta tags too. While PLAY_PUBLIC is off it changes nothing.
 */
const INSTALL = DIRECT_DOWNLOADS
	? 'Install Kolahal from Google Play or download the APK, then make it your home app.'
	: 'Install Kolahal from Google Play, then make it your home app.';

export const onRequest = defineRouteMiddleware((context) => {
	const route = context.locals.starlightRoute;
	if (!PLAY_PUBLIC || route.id !== 'getting-started/install') return;
	route.entry.data.description = INSTALL;
	for (const tag of route.head) {
		const attrs = tag.attrs;
		if (tag.tag === 'meta' && attrs && (attrs.name === 'description' || attrs.property === 'og:description')) {
			attrs.content = INSTALL;
		}
	}
});
