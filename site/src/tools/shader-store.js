// The browser's side of the shared shaders (shader-list.js): reads the list and the files, and keeps for the visit, in this
// tab's session storage, what the pages hand to each other: the list, and the gallery's search and filters. Where the
// browser keeps nothing, everything still works, only read again.
import { SOURCE, fromQuery, readList, toQuery } from './shader-list.js';

const LIST = 'kolahal-shaders-list';
const FILTERS = 'kolahal-shaders-filters';
/** How long the list is good for, as in the app. */
const HOUR = 3_600_000;
const TIMEOUT = 20_000;

export function read(key) {
	try {
		return JSON.parse(sessionStorage.getItem(key) ?? 'null');
	} catch {
		return null;
	}
}
/** Keeps [value] for the visit; false when there is no room or no storage. */
export function keep(key, value) {
	try {
		sessionStorage.setItem(key, JSON.stringify(value));
		return true;
	} catch {
		return false;
	}
}

async function get(url) {
	const answer = await fetch(url, { signal: AbortSignal.timeout?.(TIMEOUT) });
	return { status: answer.status, text: answer.ok ? await answer.text() : '' };
}

/** The list as this visit read it for the site's [version], at once; null when it has to be read. */
export function keptList(version) {
	const kept = read(LIST);
	const fits = kept && kept.version === version && Date.now() - kept.at < HOUR && String(kept.list?.base).startsWith(SOURCE);
	return fits && Array.isArray(kept.list.shaders) ? kept.list : null;
}

/** The list for the site's [version]: { base, shaders } (readList). Rejects when it can't be read. */
export async function getList(version) {
	const kept = keptList(version);
	if (kept) return kept;
	const list = await readList(version, get);
	keep(LIST, { version, at: Date.now(), list });
	return list;
}

const codes = new Map();
/** The code of the shader [entry] of [list]. Rejects when it can't be read; asked again, it tries again. */
export function getCode(list, entry) {
	const url = list.base + entry.path;
	if (!codes.has(url)) {
		const code = get(url).then(({ status, text }) => {
			if (status !== 200) throw new Error(`HTTP ${status}`);
			return text;
		});
		code.catch(() => codes.delete(url));
		codes.set(url, code);
	}
	return codes.get(url);
}

/** The gallery's search and filters, as it had them last on this visit. */
export const keptFilters = () => fromQuery(String(read(FILTERS) ?? ''));
export const keepFilters = (f) => keep(FILTERS, toQuery(f));

/** Whether the browser is asked to save data: then nothing large is loaded that wasn't asked for. */
export const savesData = () => navigator.connection?.saveData === true || matchMedia('(prefers-reduced-data: reduce)').matches;
export const wantsStill = () => matchMedia('(prefers-reduced-motion: reduce)').matches;
