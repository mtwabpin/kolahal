// Which of the files someone gives the Plugin check is what, as plain functions: scripts/check-plugin-files.mjs tests them.
import { languageOf, scriptHeader } from './rules.mjs';

const CODE = /\.(lua|js|mjs|agsl|sksl)$/i;
const MODULE = /^([a-z0-9][a-z0-9-]{0,39})\.(lua|js)$/;
const lastOf = (path) => path.replace(/^.*\//, '');

/** Whether the file at [path] is one to check: code, and not in a plugin's `web` or `shaders` folder ([inFolder]). */
export const isCode = (path, inFolder) => CODE.test(path) && !(inFolder && /(^|\/)(web|shaders|node_modules|\.[^/]*)\//.test(path));

/** The module's name in [path], `forecast` for `modules/forecast.lua`, when it can be one in [lang]. Else null. */
export function moduleName(path, lang) {
	const m = MODULE.exec(lastOf(path));
	return m && m[2] === lang ? m[1] : null;
}

/** The modules that the main file [code] names. */
export const namedIn = (code) => scriptHeader(code).modules;

/**
 * [files], as { path, text }, as one plugin: its `main` file, its `modules` as { name, text }, and the paths `left` out.
 * - The main file is outside a `modules` folder. Of several there, it is the one whose `@modules` line names another; then
 *   the one with a header; then the first.
 * - A file in the main file's language is a module when the line names it, or when it is in the `modules` folder: the check
 *   then says that the line doesn't.
 * Null without a main file.
 */
export function asPlugin(files) {
	const inModules = (f) => /(^|\/)modules\/[^/]*$/.test(f.path);
	const outside = files.filter((f) => !inModules(f));
	const candidates = outside.length ? outside : files;
	const names = (f) => files.some((o) => o !== f && namedIn(f.text).includes(moduleName(o.path, languageOf(f.path, f.text)) ?? ''));
	const main = candidates.find(names) ?? candidates.find((f) => /^\s*(--|\/\/)\s*@(title|command|desc|modules)\b/m.test(f.text)) ?? candidates[0];
	if (!main) return null;
	const lang = languageOf(main.path, main.text);
	const listed = namedIn(main.text);
	const modules = new Map();
	const left = [];
	// The modules folder's file goes before one of the same name beside the main file.
	for (const f of [...files.filter(inModules), ...outside]) {
		if (f === main) continue;
		const name = moduleName(f.path, lang);
		if (name && !modules.has(name) && (listed.includes(name) || inModules(f))) modules.set(name, f.text);
		else left.push(f.path);
	}
	// In the line's order, then the others.
	const order = [...listed.filter((n) => modules.has(n)), ...[...modules.keys()].filter((n) => !listed.includes(n))];
	return { main, modules: order.map((name) => ({ name, text: modules.get(name) })), left };
}
