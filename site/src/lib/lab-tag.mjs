/**
 * The Lab tag: `<Lab feature="card-layouts" />` in a page's Markdown, in .md and .mdx alike, marks a heading, a list
 * item or a table row as a feature that is still in Lab. It becomes a small link to the feature's line on the Lab page
 * (reference/lab.md). There, the same tag at the start of a line is only the place the link goes to.
 *
 * - `feature` is the name in the app's Lab.kt in lower case, with "-" for "_". A unit test (SiteLabTest) compares them.
 * - The word "Lab" is drawn by site.css, not written in the page: a heading has the same text and anchor with the tag
 *   and without it. A screen reader hears "In Lab" once, from the link's label.
 */
const LAB_PAGE = '/reference/lab/';
const TAG = /^\s*<Lab\s+feature="([a-z][a-z-]*)"\s*\/>\s*$/;
/** Material Symbols Rounded "science" (Apache License 2.0), as in the app: app/src/main/res/drawable/ic_experiment.xml. */
const FLASK =
	'M5 21Q3.73 21 3.19 19.86Q2.65 18.73 3.45 17.75L9 11V5H8Q7.58 5 7.29 4.71Q7 4.42 7 4Q7 3.57 7.29 3.29Q7.58 3 8 3H16Q16.43 3 16.71 3.29Q17 3.57 17 4Q17 4.42 16.71 4.71Q16.43 5 16 5H15V11L20.55 17.75Q21.35 18.73 20.81 19.86Q20.28 21 19 21ZM5 19H19L13 11.7V5H11V11.7Z';

const element = (tagName, properties, children = []) => ({ type: 'element', tagName, properties, children });

const tag = (feature) =>
	element('a', { className: ['lab-tag'], href: `${LAB_PAGE}#${feature}`, ariaLabel: 'In Lab', dataPagefindIgnore: '' }, [
		element('span', { ariaHidden: 'true' }, [
			element('svg', { viewBox: '0 0 24 24', width: '14', height: '14', fill: 'currentColor' }, [element('path', { d: FLASK })]),
		]),
	]);

/** Sätteri hast plugin (astro.config.mjs). It runs before the one that adds the site's base to links. */
export function labTag({ fileURL } = {}) {
	const onLabPage = /\/reference\/lab\.mdx?$/.test(fileURL?.pathname ?? '');
	const replace = (node, feature, ctx) => {
		const parent = ctx.parent(node);
		// The space before the tag would be a "-" at the end of the heading's anchor.
		if (/^h[1-6]$/.test(parent?.tagName ?? '')) {
			const before = parent.children[ctx.indexOf(node) - 1];
			if (before?.type === 'text') ctx.replaceNode(before, { type: 'text', value: before.value.trimEnd() });
		}
		ctx.replaceNode(node, onLabPage ? element('span', { id: feature }) : tag(feature));
	};
	const jsx = {
		filter: ['Lab'],
		visit(node, ctx) {
			const feature = node.attributes?.find((a) => a.name === 'feature')?.value;
			if (typeof feature !== 'string') throw new Error('<Lab> needs feature="…"');
			replace(node, feature, ctx);
		},
	};
	return {
		name: 'lab-tag',
		raw(node, ctx) {
			const feature = TAG.exec(node.value)?.[1];
			if (feature) replace(node, feature, ctx);
			else if (/<Lab\b/.test(node.value)) throw new Error(`Not a Lab tag: ${node.value}`);
		},
		mdxJsxTextElement: jsx,
		mdxJsxFlowElement: jsx,
	};
}
