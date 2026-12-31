// Check of the Shader preview's "Describe a shader" (src/tools/shader-maker.js) with stand-ins for the server: what is sent,
// and what comes of each answer, a broken connection, a cancel and a server that never answers. Nothing goes out. Part of
// `pnpm build`. Exits 1 on any problem.
import { deepStrictEqual as same } from 'node:assert';
import { make, madeWords, MAKER } from '../src/tools/shader-maker.js';

const code = 'uniform shader content;\nhalf4 main(float2 p) { return content.eval(p); }';
let sent;
/** A server that says [body] after the spaces it sends while Claude works. */
const says = (body, status = 200) => async (url, options) => {
	sent = { url, ...options, body: JSON.parse(options.body) };
	return new Response(`   ${typeof body === 'string' ? body : JSON.stringify(body)}`, { status });
};
/** A server that never answers, until the request is stopped. */
const silent = (url, { signal }) => new Promise((_, no) => signal.addEventListener('abort', () => no(signal.reason)));
const error = async (ask, more = {}) => {
	const said = await make({ description: 'rain' }, { ask, ...more });
	if (typeof said.message !== 'string' && said.error !== 'cancelled') throw new Error(`${said.error} has no sentence`);
	return said.error;
};

const cases = {
	'a shader, and only the description is sent': async () => {
		same(await make({ description: 'rain' }, { ask: says({ name: 'rain', code, text: 'Soft\n rain.' }) }), { name: 'rain', code, text: 'Soft rain.' });
		same([sent.url, sent.method, sent.body], [MAKER, 'POST', { description: 'rain' }]);
	},
	'a correction has the code and its problem, cut to what the server takes': async () => {
		await make({ description: 'rain', fix: { code, problem: 'x'.repeat(900) } }, { ask: says({ name: 'rain', code, text: '' }) });
		same([sent.body.description, sent.body.fix.code, sent.body.fix.problem.length], ['rain', code, 500]);
	},
	"a name that Kolahal doesn't take is left out": async () => {
		for (const name of ['../rain', 'Rain Drops', '-rain', 'x'.repeat(41), 7, undefined])
			same((await make({ description: 'rain' }, { ask: says({ name, code, text: 5 }) })), { name: '', code, text: '' });
	},
	"the server's errors, with its sentence": async () => {
		for (const name of ['closed', 'full', 'bad-request', 'no-shader', 'too-long', 'timeout'])
			same(await make({ description: 'rain' }, { ask: says({ error: name, message: 'So it is.' }, 503) }), { error: name, message: 'So it is.' });
		same(await error(says({ error: 'full' }, 429)), 'full');
	},
	'anything else is failed': async () => {
		for (const answer of [{ error: 'other', message: 'x' }, { error: null }, { error: 'toString' }, { name: 'rain' }, { name: 'rain', code: ' ' }, { code: 'x'.repeat(70_000) }, [], 'null', '{"code":"unif', '<html>'])
			same(await error(says(answer)), 'failed');
		same(await error(async () => { throw new TypeError('Failed to fetch'); }), 'failed');
	},
	'a cancel, before and while it waits': async () => {
		const stop = new AbortController();
		setTimeout(() => stop.abort(), 10);
		same(await error(silent, { signal: stop.signal }), 'cancelled');
		same(await error(async (_, { signal }) => { signal.throwIfAborted(); }, { signal: stop.signal }), 'cancelled');
	},
	'a server that never answers': async () => same(await error(silent, { giveUp: 10 }), 'timeout'),
	'only a shader that the compiler looked at is ready': async () => {
		same(madeWords('rain', { problem: false, checked: true, text: 'Soft rain.' }), 'rain is ready. Soft rain.');
		same(madeWords('rain', { problem: false, checked: true, text: '' }), 'rain is ready');
		same(madeWords('rain', { problem: false, checked: false, text: '' }).includes('ready'), false);
		same(madeWords('rain', { problem: true, checked: false, text: 'Soft rain.' }).includes('mistake'), true);
	},
};

let wrong = 0;
for (const [name, run] of Object.entries(cases)) {
	try {
		await run();
	} catch (e) {
		wrong++;
		console.error(`Describe a shader: ${name}\n${e.message}`);
	}
}
if (wrong) process.exit(1);
console.log(`Describe a shader: ${Object.keys(cases).length} cases with stand-ins are right`);
