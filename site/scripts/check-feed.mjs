// Post-build check of the blog's feed (dist/blog/rss.xml, made by src/pages/blog/rss.xml.js): the file
// exists and starts with the XML declaration, each item's link is a page that was built, and there is
// one item for each built blog post (a page under dist/blog/ with a post's date, PageTitle.astro).
// A feed reader gets a dead link or a missing post otherwise, and nothing else in the build reads the
// feed. Part of `pnpm build`, after check-links.mjs. Exits 1 on any problem.
import { readdirSync, readFileSync, existsSync, statSync } from 'node:fs';
import { join, dirname, resolve, relative } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..', 'dist');
const base = (process.env.DOCS_BASE ?? '/kolahal').replace(/\/$/, '');
// The site's home as the feed writes it, ending in a slash: https://mtwabpin.github.io/kolahal/
const home = (process.env.DOCS_SITE ?? 'https://mtwabpin.github.io').replace(/\/$/, '') + base + '/';
const feed = join(root, 'blog', 'rss.xml');

function walk(dir) {
	return readdirSync(dir).flatMap((name) => {
		const p = join(dir, name);
		return statSync(p).isDirectory() ? walk(p) : [p];
	});
}

/** The text of an XML element with its five entities turned back into characters. */
function unescape(text) {
	return text
		.replace(/&lt;/g, '<')
		.replace(/&gt;/g, '>')
		.replace(/&quot;/g, '"')
		.replace(/&apos;/g, "'")
		.replace(/&amp;/g, '&');
}

if (!existsSync(feed)) {
	console.error('no feed: dist/blog/rss.xml was not built');
	process.exit(1);
}
const xml = readFileSync(feed, 'utf8');
const problems = [];
if (!xml.startsWith('<?xml version="1.0"')) {
	problems.push('the feed does not start with the XML declaration <?xml version="1.0" ...?>');
}

const items = [...xml.matchAll(/<item>([\s\S]*?)<\/item>/g)].map((m) => m[1]);
for (const [i, item] of items.entries()) {
	const link = item.match(/<link>([^<]*)<\/link>/)?.[1];
	if (!link) {
		problems.push(`item ${i + 1} has no link`);
		continue;
	}
	const address = unescape(link);
	if (!address.startsWith(home)) {
		problems.push(`item ${i + 1}: ${address} is not under ${home}`);
		continue;
	}
	const path = decodeURI(new URL(address).pathname.slice(base.length));
	const page = path.endsWith('/') ? join(root, path, 'index.html') : join(root, path);
	if (!existsSync(page)) problems.push(`item ${i + 1}: ${address} has no built page (${relative(root, page)})`);
}

// A blog post is a page under blog/ with a date: PageTitle.astro writes it as <time class="k-date">.
const blog = join(root, 'blog');
const posts = existsSync(blog)
	? walk(blog).filter((f) => f.endsWith('index.html') && /<time\b[^>]*\bclass="k-date\b/.test(readFileSync(f, 'utf8')))
	: [];
if (items.length !== posts.length) {
	problems.push(`the feed has ${items.length} item(s), but ${posts.length} blog post(s) were built`);
}

for (const p of problems) console.error(p);
console.log(`checked the feed: ${items.length} item(s), ${problems.length} problem(s)`);
process.exit(problems.length ? 1 : 0);
