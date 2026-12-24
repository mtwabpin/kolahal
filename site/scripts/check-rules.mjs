// Checks what the Script check page reads from a plugin's code (src/lib/rules.mjs) against plugin-cases.json: the
// status line and notifications its code names, its @uses, the calls that lack their @uses line, and the warning
// about private data. `events` are those its @on lines run it on. A case with `modules` has the texts of the
// plugin's other code files by name, and `says` has all that Kolahal's editor says of it, each with its place:
// `2: …` in the main file, `forecast:2: …` in a module. `options` are its options, each as its name, its default, what
// it takes (`text`, `choice`, `number 0..20 kg 0` with how many decimals last, `date today..`, `time`, `app`) and its
// description. The app's SiteScriptCheckTest runs the app's own reading over the same cases,
// so the page and the app say the same. Part of `pnpm build`; `node scripts/check-rules.mjs [<rules.mjs>]` runs it alone.
import { readFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const rules = resolve(process.argv[2] ?? join(here, '../src/lib/rules.mjs'));
const { NEEDS, checkScript } = await import(pathToFileURL(rules));
const takes = ({ choices, field }) => {
	if (!field) return choices.length ? 'choice' : 'text';
	const range = `${field.min ?? ''}..${field.max ?? ''}`;
	if (field.kind === 'number') return `number ${range} ${field.unit ?? ''} ${field.decimals}`;
	return field.kind === 'date' ? `date ${range}` : field.kind;
};
const cases = JSON.parse(readFileSync(join(here, 'plugin-cases.json'), 'utf8'));

let failed = 0;
for (const { about, lang, code, reads, uses = [], events = [], needs = [], warning = null, modules, says, options } of cases) {
	const { header, kolahal } = checkScript({ code, lang, modules });
	const has = { status: header.status, notify: header.notifies };
	// As its page lists them: the internet, pinning, notifications, then what else it declares.
	const access = [
		...uses.filter((u) => u === 'internet'),
		...[['status', 'header'], ['notify', 'notify']].filter(([r]) => reads.includes(r)).map(([, a]) => a),
		...uses.filter((u) => u !== 'internet'),
	];
	const lacks = NEEDS.map(([use]) => use).filter((use) => kolahal.some((x) => x.text.endsWith(`@uses ${use}\` line`)));
	for (const [what, got, want] of [
		['reads', Object.keys(has).filter((k) => has[k]), reads],
		['access', header.access, access],
		['events', header.events, events],
		['needs @uses', lacks, needs],
		['warning', header.warning, warning],
		...(options ? [['options', header.options.map((o) => [o.name, o.default, takes(o), o.desc]), options]] : []),
		...(says ? [['says', kolahal.map((x) => `${x.file ? `${x.file}:` : ''}${x.line}: ${x.text}`), says]] : []),
	]) {
		if (JSON.stringify(got) === JSON.stringify(want)) continue;
		failed++;
		console.error(`${about} (${lang}): ${what} ${JSON.stringify(got)}, expected ${JSON.stringify(want)}\n${code}\n`);
	}
}
if (failed) {
	console.error(`${failed} of the plugin cases are read another way by ${rules}`);
	process.exit(1);
}
console.log(`${cases.length} plugin cases read as the app reads them`);
