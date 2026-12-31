/**
 * Has a shader written from a description, for the Shader preview's "Describe a shader".
 *
 * The description goes to Kolahal's own server, which has Claude write the shader and keeps nothing of it. The page says so
 * beside the button, and nothing is sent before that button is pressed. The app never uses this.
 *
 * The server answers with status 200 and a space every few seconds while Claude works, then with JSON: a shader, or an error
 * with a sentence to show. So what counts is what the answer says, not its status.
 */

export const MAKER = 'https://kolahal-helper-bot.vercel.app/api/shader';

/** How long a description may be, in characters, as the server has it. */
export const SHORTEST = 2;
export const LONGEST = 500;

/** The server stops at 260 s and says so. After this it isn't going to answer. */
const GIVE_UP = 270_000;
/** Kolahal's limit for a shader, and the most the server takes of a problem. */
const MAX_BYTES = 64 * 1024;
const MAX_PROBLEM = 500;
/** A shader's name, as Kolahal takes it (ShaderCatalog.NAME). */
const NAME = /^[a-z0-9][a-z0-9_-]{0,39}$/;

/** What went wrong, by the server's word for it. The server sends a sentence too, which is shown instead when it is there. */
const SAID = {
	closed: 'Making shaders is turned off at the moment.',
	full: "All of today's shaders are made. Try again tomorrow.",
	'bad-request': `Describe the shader in ${SHORTEST} to ${LONGEST} characters.`,
	'no-shader': "That didn't turn into a shader. Describe what it should look like.",
	'too-long': 'That got too long to finish. Ask for something simpler.',
	timeout: 'That took too long, so it was stopped. Ask for something simpler.',
	failed: "The shader couldn't be made. Try again.",
};

const failure = (error, message) => ({ error, message: message || SAID[error] });

/**
 * What the page says of the shader [name] once it is in the editor. [problem]: it doesn't compile. [checked]: the compiler
 * looked at it; without that, nobody knows whether it works. [text]: Claude's own words about it, or ''.
 */
export function madeWords(name, { problem, checked, text }) {
	if (problem) return `${name} still has a mistake. The log under the code says where`;
	return (checked ? `${name} is ready` : `${name} is written, but not checked: the compiler isn't running`) + (text ? `. ${text}` : '');
}

/** [value] as one line of plain text, or '' when it isn't text. */
const line = (value, most) => (typeof value === 'string' ? value.replace(/\s+/g, ' ').trim().slice(0, most) : '');

/**
 * Asks for the shader that [description] describes: `{ name, code, text }`, or `{ error, message }`. `error` is one of
 * [SAID]'s, or 'cancelled' once [signal] is aborted. It never throws.
 *
 * - [fix]: a shader that came before, with its problem (`{ code, problem }`), to be corrected.
 * - `name` is '' when the server's isn't one that Kolahal takes.
 */
export async function make({ description, fix }, { signal, ask = fetch, giveUp = GIVE_UP } = {}) {
	const stop = new AbortController();
	const cancel = () => stop.abort();
	let late = false;
	const timer = setTimeout(() => {
		late = true;
		stop.abort();
	}, giveUp);
	signal?.addEventListener('abort', cancel, { once: true });
	if (signal?.aborted) stop.abort();
	try {
		const body = { description };
		if (fix) body.fix = { code: fix.code, problem: fix.problem.slice(0, MAX_PROBLEM) };
		const answer = await ask(MAKER, {
			method: 'POST',
			headers: { 'Content-Type': 'application/json' },
			body: JSON.stringify(body),
			signal: stop.signal,
		});
		return read(await answer.json());
	} catch {
		// No connection, one that broke, or an answer that isn't whole: the shader can't be fetched again.
		return failure(signal?.aborted ? 'cancelled' : late ? 'timeout' : 'failed');
	} finally {
		clearTimeout(timer);
		signal?.removeEventListener('abort', cancel);
	}
}

function read(said) {
	if (said?.error !== undefined) {
		return Object.hasOwn(SAID, said.error) ? failure(said.error, said.error === 'failed' ? '' : line(said.message, 200)) : failure('failed');
	}
	const code = said?.code;
	if (typeof code !== 'string' || !code.trim() || new TextEncoder().encode(code).length > MAX_BYTES) return failure('failed');
	return { name: typeof said.name === 'string' && NAME.test(said.name) ? said.name : '', code, text: line(said.text, 400) };
}
