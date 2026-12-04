// The blog's RSS 2.0 feed as text (src/pages/blog/rss.xml.js serves it). Kept apart from Astro so it
// can be read and checked alone: posts in, XML out. No full text: the posts use components a feed
// reader can't show, so each item has the post's description.

/**
 * Escapes text for XML: in element text and in attribute values (quotes too). The control characters
 * XML 1.0 doesn't allow (all below U+0020 but tab, line feed and carriage return) are dropped: one of
 * them in a title would make a strict reader refuse the whole feed.
 */
export function escapeXml(text) {
	return String(text)
		.replace(/[\x00-\x08\x0B\x0C\x0E-\x1F]/g, '')
		.replace(/&/g, '&amp;')
		.replace(/</g, '&lt;')
		.replace(/>/g, '&gt;')
		.replace(/"/g, '&quot;')
		.replace(/'/g, '&apos;');
}

/** A date in RFC 822 form, in UTC ("Wed, 25 Nov 2026 00:00:00 GMT"), as RSS 2.0 asks. */
export function rfc822(date) {
	return new Date(date).toUTCString();
}

/**
 * The feed. `channel`: { title, description, link (the site's home), self (the feed's own address) }.
 * `posts`: { title, description, link (absolute), date }, in any order; they come out newest first,
 * and posts of the same date in the order of their links (by code point, A before B): a link is the
 * one thing no two posts share, and the collection's own order can change from one build to the
 * next. lastBuildDate is the newest post's date, not the time of the build, so the same posts give
 * the same file.
 */
export function rssFeed(channel, posts) {
	const items = [...posts].sort(
		(a, b) => new Date(b.date) - new Date(a.date) || (a.link < b.link ? -1 : a.link > b.link ? 1 : 0),
	);
	const lines = [
		'<?xml version="1.0" encoding="UTF-8"?>',
		'<rss version="2.0" xmlns:atom="http://www.w3.org/2005/Atom">',
		'<channel>',
		`<title>${escapeXml(channel.title)}</title>`,
		`<description>${escapeXml(channel.description)}</description>`,
		`<link>${escapeXml(channel.link)}</link>`,
		'<language>en</language>',
		`<atom:link href="${escapeXml(channel.self)}" rel="self" type="application/rss+xml"/>`,
	];
	if (items.length) lines.push(`<lastBuildDate>${rfc822(items[0].date)}</lastBuildDate>`);
	for (const post of items) {
		lines.push(
			'<item>',
			`<title>${escapeXml(post.title)}</title>`,
			`<link>${escapeXml(post.link)}</link>`,
			`<guid isPermaLink="true">${escapeXml(post.link)}</guid>`,
			`<pubDate>${rfc822(post.date)}</pubDate>`,
		);
		if (post.description) lines.push(`<description>${escapeXml(post.description)}</description>`);
		lines.push('</item>');
	}
	lines.push('</channel>', '</rss>', '');
	return lines.join('\n');
}
