// The shaders shared in kolahal-scripts, as the Shader gallery and the Shader preview read them: which list, what of it
// can be shown, and the search and filters, which are kept in the gallery's address. It reads the list as the app does
// (ScriptSources.read, SharedShaders.parse, GetMoreList). Nothing here touches the page; scripts/check-gallery.mjs checks it.

/** Where kolahal-scripts publishes its lists and files. The same host as the site, and it answers any other one too. */
export const SOURCE = 'https://mtwabpin.github.io/kolahal-scripts/';
/** The same files on GitHub, for a page that can't show them. */
export const REPO = 'https://github.com/mtwabpin/kolahal-scripts/tree/main/shaders';

/** The newest `format` of an index.json that this reads (ScriptCatalog.FORMAT). */
const FORMAT = 1;
const NAME = /^[a-z0-9][a-z0-9_-]{0,39}$/;
const SHA = /^[0-9a-f]{64}$/;

/** A version's three numbers: `1.17.1` for 1.17.1 and 1.17.1-dev. Null for anything else (ScriptSources.folderOf). */
export function folderOf(version) {
	const parts = version.trim().replace(/^v/, '').split('-')[0].split('.');
	return parts.length === 3 && parts.every((p) => /^\d+$/.test(p)) ? parts.map(Number).join('.') : null;
}

/**
 * Reads the list for Kolahal [version] with [get], which gives { status, text } for an address: the one in the version's
 * folder, and the general one only when the version has none (404 or 410). Throws when neither can be read.
 * Gives { base, shaders }: the files are under `base`, the folder the list came from.
 */
export async function readList(version, get) {
	const folder = folderOf(version);
	const from = async (base) => {
		const { status, text } = await get(`${base}index.json`);
		if (status === 404 || status === 410) return null;
		if (status !== 200) throw new Error(`HTTP ${status}`);
		return { base, shaders: parseList(text) };
	};
	const own = folder && (await from(`${SOURCE}${folder}/`));
	const list = own || (await from(SOURCE));
	if (!list) throw new Error('no list');
	return list;
}

/**
 * The shaders of an index.json, by title: { name, path, title, desc, author, tags, animated, once, live, suits, requires,
 * sha256 }. An entry whose name, file or checksum isn't as it should be is left out. Throws when [text] isn't a list.
 */
export function parseList(text) {
	const root = JSON.parse(text);
	if (!root || typeof root !== 'object' || !Number.isInteger(root.format) || root.format > FORMAT) throw new Error('not a list');
	const str = (v) => (typeof v === 'string' ? v.trim() : '');
	const seen = new Set();
	const shaders = [];
	for (const e of Array.isArray(root.shaders) ? root.shaders : []) {
		const name = str(e?.name);
		const path = `shaders/${name}/${name}.agsl`;
		const sha256 = str(e?.sha256).toLowerCase();
		if (!NAME.test(name) || str(e.path) !== path || !SHA.test(sha256) || seen.has(name)) continue;
		seen.add(name);
		const tags = [...new Set((Array.isArray(e.tags) ? e.tags : []).map((t) => String(t).trim().toLowerCase()).filter(Boolean))];
		const once = Number(e.once) > 0;
		shaders.push({
			name, path, sha256, tags, once,
			title: str(e.title) || name,
			desc: str(e.desc),
			author: str(e.author),
			animated: e.animated === true,
			// One that works on text can't be a wallpaper either. The list doesn't say which those are; their tag does.
			live: !once && !tags.includes('text'),
			suits: e.suits && typeof e.suits === 'object' ? e.suits : {},
			requires: str(e.requires),
		});
	}
	return shaders.sort((a, b) => {
		const [x, y] = [a.title.toLowerCase(), b.title.toLowerCase()];
		return x < y ? -1 : x > y ? 1 : a.name < b.name ? -1 : 1;
	});
}

// ---- The search and the filters ---------------------------------------------------------------

/** What a shader can be, in the chips' order and with the app's words (ShaderPage.Filter). Turning one on turns off its [not]. */
export const LOOKS = [
	{ id: 'animated', label: 'Animated', not: 'still', has: (s) => s.animated },
	{ id: 'still', label: 'Still', not: 'animated', has: (s) => !s.animated },
	{ id: 'dark', label: 'Dark theme', has: (s) => s.suits.dark === 'good' },
	{ id: 'light', label: 'Light theme', has: (s) => s.suits.light === 'good' },
	{ id: 'live', label: 'Live wallpaper', has: (s) => s.live },
	{ id: 'once', label: 'One-off', has: (s) => s.once },
];

/** No search and no filter. `is`: ids of LOOKS; `tag`: one tag, or ''. */
export const none = () => ({ q: '', is: [], tag: '' });
export const isNone = (f) => !f.q.trim() && !f.is.length && !f.tag;

/** The filters with the look [id] turned on, or off if it was on. */
export function toggled(f, id) {
	if (f.is.includes(id)) return { ...f, is: f.is.filter((i) => i !== id) };
	const { not } = LOOKS.find((l) => l.id === id);
	const on = [...f.is.filter((i) => i !== not), id];
	return { ...f, is: LOOKS.map((l) => l.id).filter((i) => on.includes(i)) };
}

/** The shaders that have every word of the search, in the name, title, description, author or tags, and match every filter. */
export function found(shaders, f) {
	const words = f.q.toLowerCase().split(/\s+/).filter(Boolean);
	const looks = LOOKS.filter((l) => f.is.includes(l.id));
	return shaders.filter((s) => {
		if (f.tag && !s.tags.includes(f.tag)) return false;
		if (!looks.every((l) => l.has(s))) return false;
		if (!words.length) return true;
		const text = [s.name, s.title, s.desc, s.author, ...s.tags].join(' ').toLowerCase();
		return words.every((w) => text.includes(w));
	});
}

/** The chips: each look with how many shaders it leaves. One that would leave nothing isn't there, unless it is on. */
export const chips = (shaders, f) =>
	LOOKS.map((l) => {
		const on = f.is.includes(l.id);
		return { id: l.id, label: l.label, on, count: found(shaders, on ? f : toggled(f, l.id)).length };
	}).filter((c) => c.on || c.count > 0);

/** The tags that several shaders share, the commonest first, each with how many it leaves beside the other filters. */
export function tagsOf(shaders, f) {
	const all = new Map();
	for (const s of shaders) for (const t of s.tags) all.set(t, (all.get(t) ?? 0) + 1);
	const left = new Map();
	for (const s of found(shaders, { ...f, tag: '' })) for (const t of s.tags) left.set(t, (left.get(t) ?? 0) + 1);
	return [...all]
		.filter(([t, n]) => t === f.tag || (n > 1 && left.has(t)))
		.sort(([a, x], [b, y]) => y - x || (a < b ? -1 : 1))
		.map(([tag]) => ({ tag, count: left.get(tag) ?? 0 }));
}

/** The filters as the gallery's address has them: `?q=rain&is=still,light&tag=water`, or '' for none. */
export function toQuery(f) {
	const p = new URLSearchParams();
	if (f.q.trim()) p.set('q', f.q.trim());
	if (f.is.length) p.set('is', f.is.join(','));
	if (f.tag) p.set('tag', f.tag);
	const text = p.toString().replaceAll('%2C', ',');
	return text ? `?${text}` : '';
}

/** The filters an address has. What it can't have is left out. */
export function fromQuery(search) {
	const p = new URLSearchParams(search);
	let f = { ...none(), q: (p.get('q') ?? '').slice(0, 100), tag: (p.get('tag') ?? '').trim().toLowerCase().slice(0, 40) };
	for (const id of (p.get('is') ?? '').split(',')) if (LOOKS.some((l) => l.id === id) && !f.is.includes(id)) f = toggled(f, id);
	return f;
}

// ---- One shader ------------------------------------------------------------------------------

/** The shader an address of the preview names (`?shader=jellyfish`); null for none, or what can't be a name. */
export function nameIn(search) {
	const name = (new URLSearchParams(search).get('shader') ?? '').trim().toLowerCase();
	return NAME.test(name) ? name : null;
}

/** The shaders before and after [name] in the list that the filters [f] leave, or in the whole one when it isn't there. */
export function around(shaders, f, name) {
	let list = found(shaders, f);
	let at = list.findIndex((s) => s.name === name);
	if (at < 0) {
		list = shaders;
		at = list.findIndex((s) => s.name === name);
	}
	if (at < 0) return null;
	return { at: at + 1, of: list.length, before: list[(at + list.length - 1) % list.length], after: list[(at + 1) % list.length] };
}

/** Whether a version is newer than another; false when either isn't one (ScriptMeta.isNewer). */
export function isNewer(wanted, current) {
	const [a, b] = [folderOf(wanted), folderOf(current)].map((v) => v?.split('.').map(Number));
	if (!a || !b) return false;
	const i = a.findIndex((n, k) => n !== b[k]);
	return i >= 0 && a[i] > b[i];
}
