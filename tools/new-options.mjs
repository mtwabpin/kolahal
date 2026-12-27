// The config options a version adds, as the table its release notes end with (docs/release/notes/README.md).
// It compares the tables of the website's reference page (site/src/content/docs/reference/config.md) with the
// page at a tag, so an option has to be on that page first.
//
//   node tools/new-options.mjs [<tag>]   the options since that tag (default: the last v* tag before this commit)
//
// The descriptions are the page's own, shortened to their first sentence: read them again and write them for
// someone who doesn't know the option. The value after `config set` is to be filled in where it says VALUE.
// Options of a Lab feature (<Lab …> on the page) are left out, as the release notes leave out the Lab.
// Needs git and Node.js only.
import { execFileSync } from 'node:child_process';
import { readFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const PAGE = 'site/src/content/docs/reference/config.md';
const git = (...args) => execFileSync('git', ['-C', root, ...args], { encoding: 'utf8' });
const tag = process.argv[2] ?? git('describe', '--tags', '--abbrev=0', '--match', 'v*', 'HEAD^').trim();

/** The page's options: key → [type, default, description]. */
function options(page) {
	const out = new Map();
	for (const line of page.split('\n')) {
		const cells = line.split(/(?<!\\)\|/).slice(1, -1).map((c) => c.trim());
		const key = /^`([a-z0-9.-]+)`$/.exec(cells[0] ?? '');
		if (key && cells.length >= 4) out.set(key[1], cells.slice(1));
	}
	return out;
}

const before = options(git('show', `${tag}:${PAGE}`));
const lab = (row) => row[2].includes('<Lab');
const added = [...options(readFileSync(join(root, PAGE), 'utf8'))].filter(([key, row]) => !lab(row) && (!before.has(key) || lab(before.get(key))));
if (added.length === 0) {
	console.log(`No options are new since ${tag}`);
	process.exit(0);
}
console.log('## New config options\n\n| Option | Default | What it does | To change it |\n|---|---|---|---|');
for (const [key, [type, preset, text]] of added) {
	const what = text.replace(/\[([^\]]+)\]\([^)]+\)/g, '$1').split(/(?<=\.) /)[0].replace(/\.?$/, '.');
	const value = type === 'bool' ? (preset === '`on`' ? 'off' : 'on') : 'VALUE';
	console.log(`| \`${key}\` | ${preset.replace(/[()]/g, '')} | ${what[0].toUpperCase()}${what.slice(1)} | \`config set ${key} ${value}\` |`);
}
