import { getCollection } from 'astro:content';
import { rssFeed } from '../../lib/rss.mjs';

/**
 * The blog's RSS feed, built to blog/rss.xml under the base. Every page of the docs collection under
 * blog/ with a `date` is a post: a new post is in the feed by existing. The posts come from the
 * collection, so a page content.config.ts leaves out is left out here too, and drafts are left out of
 * a production build as Starlight leaves them out of the site.
 */
export async function GET(context) {
	const base = import.meta.env.BASE_URL.replace(/\/$/, '');
	// The site's home with the base, ending in a slash: https://mtwabpin.github.io/kolahal/
	const home = new URL(base + '/', context.site).href;
	const entries = await getCollection(
		'docs',
		({ id, data }) =>
			id.startsWith('blog/') && data.date && (import.meta.env.MODE !== 'production' || data.draft === false),
	);
	// A post's address as the sidebar links it: the base, its id, a trailing slash.
	const posts = entries.map(({ id, data }) => ({
		title: data.title,
		description: data.description,
		link: home + id + '/',
		date: data.date,
	}));
	const xml = rssFeed(
		{
			title: 'Kolahal blog',
			description:
				'Posts about Kolahal, a terminal style launcher for Android, optimized for touch and extensible with scripts and shaders.',
			link: home,
			self: home + 'blog/rss.xml',
		},
		posts,
	);
	return new Response(xml, { headers: { 'Content-Type': 'application/rss+xml; charset=utf-8' } });
}
