// What a shader file says about itself, and what Kolahal says of it: the app's ShaderMeta, ShaderParam and
// ShaderClock.Pace, and the lines of `shader check` (ShaderCommands.checkLines), written again in JavaScript.
// The Shader preview and the Shader gallery (shader-engine.js) and scripts/check-shaders.mjs use it.
// It follows app/src/main/java/com/mtwabpin/kolahal/shader/: change it with them.

/** The shader's input: the surface it is drawn over. */
export const INPUT = 'content';
/** The alpha of the page a shader reads as its input: a step under opaque (ShaderMeta.PAGE_ALPHA). */
export const PAGE_ALPHA = 254 / 255;
/** The most a file may have, in bytes. */
export const MAX_BYTES = 64 * 1024;
/** Frames a second without `@fps`, and while a touch settles (ShaderClock.FPS). */
export const FPS = 30;
/** The most `@fps` may say (ShaderClock.MAX_FPS). */
export const MAX_FPS = 120;
/** The app's maximum frame rate as it comes (ShaderClock.MOST, `screen.shader-fps`): the preview draws at most this often. */
export const MOST = 60;
/** Without a touch for this long a shader stands still (ShaderClock.IDLE_MS); the most `@settles` says. */
export const IDLE_MS = 60_000;
/** The longest step of the clock from one frame to the next, unless the frames are further apart (ShaderClock.PAUSE_NS). */
export const PAUSE_MS = 250;
/** `touchAge` before any touch (ShaderFrame.NEVER). */
export const NEVER = 1000;
/** The shortest and longest one-off, in seconds (ShaderPlay). */
const ONCE_MIN = 1;
const ONCE_MAX = 10;
const MIN_SETTLES = 0.5;
const MAX_SETTLES = IDLE_MS / 1000;
const MAX_STILL = 120;
/** The most parameters a shader can have, and the most words one can choose from. */
export const MAX_PARAMS = 24;
const MAX_CHOICES = 8;
/** The longest `@param` line that is read, in characters. */
const MAX_PARAM_LINE = 500;

const FLOATS = {
	float: 1, half: 1,
	float2: 2, half2: 2, vec2: 2,
	float3: 3, half3: 3, vec3: 3,
	float4: 4, half4: 4, vec4: 4,
};

/** The theme's colors, by the names of their roles. Each is four numbers, with its alpha. */
export const COLORS = ['bg', 'surface', 'fg', 'dim', 'accent', 'error', 'warn', 'good', 'info', 'link'];

/** The uniforms the host sets, and how many numbers each may hold. */
export const KNOWN = {
	resolution: [2], cell: [2], grid: [2], origin: [2], time: [1], touch: [2], touchAge: [1], dark: [1],
	date: [4], tilt: [2], pressed: [1], battery: [1], charging: [1], progress: [1], wallpaper: [1],
	corner: [1], cutout: [4], seed: [1], turn: [2],
	...Object.fromEntries(COLORS.map((c) => [c, [4]])),
};

const COMMENTS = /\/\/[^\n]*|\/\*[\s\S]*?\*\//g;
const UNIFORM = /(layout\s*\(\s*color\s*\)\s*)?\buniform\s+([A-Za-z_]\w*)\s+([^;]+);/g;
const DIRECTIVE = /^\s*\/\/\s*@([A-Za-z]+)\b[ \t]*(.*)$/;
const ERROR = /error:\s*(\d+):\s*([^\n]*)/;

/** A number as Kotlin's toFloatOrNull reads one; null when it isn't. */
function float(text) {
	const t = text.trim();
	if (!/^[+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?[fFdD]?$/.test(t) && !/^[+-]?(?:NaN|Infinity)$/.test(t)) return null;
	return Number(t.replace(/[fFdD]$/, ''));
}
const int = (text) => (/^[+-]?\d+$/.test(text) ? Number(text) : null);
const finite = (x) => x !== null && Number.isFinite(x);
const clamp = (x, lo, hi) => Math.min(Math.max(x, lo), hi);

/** [x] as people write it: 60, not 60.0. */
const number = (x) => String(x);

/** Each directive and what follows it, by its name in lower case: the first of two wins. */
function directives(source) {
	const tags = new Map();
	for (const line of source.split(/\r\n|\r|\n/)) {
		const m = DIRECTIVE.exec(line);
		if (!m) continue;
		const name = m[1].toLowerCase();
		if (!tags.has(name)) tags.set(name, m[2].trim());
	}
	return tags;
}

/** What follows each `@`[directive] in the header, in order. */
function linesOf(source, directive) {
	const out = [];
	for (const line of source.split(/\r\n|\r|\n/)) {
		const m = DIRECTIVE.exec(line);
		if (m && m[1].toLowerCase() === directive) out.push(m[2].trim());
	}
	return out;
}
const paramLines = (source) => linesOf(source, 'param');
const imageLines = (source) => linesOf(source, 'image');
const dataLines = (source) => linesOf(source, 'data');

/** The most lists of numbers a shader can have, and the most numbers in one (ShaderMeta.Data). */
const MAX_DATA = 4;
const MAX_NUMBERS = 64;
const DATA_LINE = /^([A-Za-z_]\w{0,39})\s+(\d{1,3})$/;

/** The list of numbers a `@data` line says: { name, length }. Null when it can't be read, and for a name that Kolahal sets. */
export function readData(said) {
	const m = DATA_LINE.exec(said.trim());
	if (!m || m[1] === INPUT || m[1] in KNOWN) return null;
	const length = Number(m[2]);
	return length >= 1 && length <= MAX_NUMBERS ? { name: m[1], length } : null;
}

const IMAGE_LINE = /^([A-Za-z_]\w*)(?:\s+(.*))?$/;
// A last word `required` (ShaderMeta.REQUIRED): the shader means little without a photo. It isn't part of the label.
const REQUIRED_WORD = /(?:^|\s)required$/i;

/**
 * The photo an `@image` line says (ShaderMeta.Image): { name, label, size, required }, the uniform of its width and
 * height being the name and `Size`. Optional unless the last word is `required`. Null when it can't be read: no name,
 * or one that Kolahal sets itself.
 */
export function readImage(said) {
	const m = IMAGE_LINE.exec(said.trim());
	if (!m) return null;
	const name = m[1];
	if (name === INPUT || name in KNOWN || `${name}Size` in KNOWN) return null;
	const words = (m[2] ?? '').trim();
	const required = REQUIRED_WORD.test(words);
	const label = (required ? words.replace(REQUIRED_WORD, '') : words).trim() || name[0].toUpperCase() + name.slice(1);
	return { name, label, size: `${name}Size`, required };
}

const imageOf = (source) => { const first = imageLines(source)[0]; return first === undefined ? null : readImage(first); };

const fps = (said) => { const n = int(said); return n !== null && n >= 1 && n <= MAX_FPS ? n : null; };
const settles = (said) => { const n = float(said); return n !== null && n >= MIN_SETTLES && n <= MAX_SETTLES ? n : null; };
const still = (said) => { const n = float(said); return n !== null && n >= 0 && n <= MAX_STILL ? n : null; };

/** The uniforms [source] declares, in order: { name, type, color, array, length, floats }, the length being an array's written as a number. */
export function uniforms(source) {
	const out = [];
	const code = source.replace(COMMENTS, ' ');
	for (const m of code.matchAll(UNIFORM)) {
		const color = !!m[1];
		const type = m[2];
		for (const raw of m[3].split(',').map((s) => s.trim()).filter(Boolean)) {
			const array = raw.includes('[');
			const name = (array ? raw.slice(0, raw.indexOf('[')) : raw).trim();
			const length = array ? int(/\[\s*(\d+)\s*\]/.exec(raw)?.[1] ?? '') : null;
			out.push({ name, type, color, array, length, floats: array ? 0 : FLOATS[type] ?? 0 });
		}
	}
	return out;
}

// ---- ShaderParam ----------------------------------------------------------------------------

const LINE = /^([A-Za-z_]\w{0,39})\s+(\S+)\s*=\s*(\S+)\s*(.*)$/;
const FOLLOW = /(?:^|\s+)@follow\s+(\S.*?)\s*$/;
// A value alone, such as `battery` or `weather.rain`. With a formula there is more (`battery / 20`).
const VALUE = /^[a-z][a-z0-9_-]*(?:\.[a-z][a-z0-9_-]*)?$/;
const RANGE = /^(-?\d+(?:\.\d+)?)\.\.(-?\d+(?:\.\d+)?)$/;
const CHOICE = /^[A-Za-z0-9][A-Za-z0-9-]{0,19}$/;

/**
 * Reads what follows `@param`: { name, title, min, max, default, whole, choices, follow }. `follow` is the value it follows
 * at first (`@follow battery`), null for none and for one with a formula. Null when the line can't be read.
 */
export function readParam(line) {
	const text = line.trim();
	if (text.length > MAX_PARAM_LINE) return null;
	const m = LINE.exec(text);
	if (!m) return null;
	const [, name, values, first, rest] = m;
	const words = rest.replace(FOLLOW, '');
	const followed = FOLLOW.exec(rest)?.[1];
	const follow = followed && VALUE.test(followed) ? followed : null;
	const title = words.trim() || name.replace(/_/g, ' ').replace(/^./, (c) => c.toUpperCase());
	const r = RANGE.exec(values);
	if (r) {
		const min = Number(r[1]);
		const max = Number(r[2]);
		const def = float(first);
		// The app has them as 32-bit numbers: one too large for that, or a span that is, is refused.
		if (!Number.isFinite(Math.fround(Math.fround(max) - Math.fround(min)))) return null;
		if (def === null || min >= max || !(def >= min && def <= max)) return null;
		const whole = !values.replaceAll('..', '').includes('.') && !first.includes('.');
		return param({ name, title, min, max, default: def, whole, choices: [], follow });
	}
	const choices = values.split('|');
	if (choices.length < 2 || choices.length > MAX_CHOICES) return null;
	if (new Set(choices.map((c) => c.toLowerCase())).size !== choices.length) return null;
	if (!choices.every((c) => CHOICE.test(c))) return null;
	const def = choices.indexOf(first);
	if (def < 0) return null;
	return param({ name, title, min: 0, max: choices.length - 1, default: def, whole: true, choices, follow });
}

function param(p) {
	p.clean = (v) => {
		const c = clamp(v, p.min, p.max);
		return p.whole || p.choices.length ? Math.round(c) : c;
	};
	/** [value] in words: at most two decimals. */
	p.text = (v) => {
		const c = p.clean(v);
		if (p.choices.length) return p.choices[Math.round(c)];
		if (p.whole) return String(Math.round(c));
		const s = c.toFixed(2).replace(/0+$/, '').replace(/\.$/, '');
		return s === '-0' ? '0' : s;
	};
	/** What it can be: `0..2`, or its words. */
	p.range = p.choices.length ? p.choices.join(' · ') : `${p.text(p.min)}..${p.text(p.max)}`;
	return p;
}

// ---- ShaderMeta -----------------------------------------------------------------------------

/** What the file says about itself, read from its text without compiling it. */
export function parse(source) {
	const tags = directives(source);
	const said = (...names) => {
		for (const n of names) if (tags.has(n)) return tags.get(n) || null;
		return null;
	};
	const onceSaid = said('once');
	const onceN = onceSaid === null ? null : float(onceSaid);
	const once = finite(onceN) ? clamp(onceN, ONCE_MIN, ONCE_MAX) : null;
	const seen = new Set();
	const params = paramLines(source)
		.map(readParam)
		.filter((p) => p && !seen.has(p.name) && seen.add(p.name))
		.slice(0, MAX_PARAMS);
	const lists = new Set();
	const data = dataLines(source)
		.map(readData)
		.filter((d) => d && !lists.has(d.name) && lists.add(d.name))
		.slice(0, MAX_DATA);
	const all = uniforms(source);
	const meta = {
		title: said('name', 'title'),
		description: said('description', 'desc'),
		animated: tags.has('animated') || once !== null,
		uniforms: all,
		params,
		data,
		once,
		text: tags.has('text'),
		fps: tags.has('fps') ? fps(tags.get('fps')) : null,
		settles: tags.has('settles') ? settles(tags.get('settles')) : null,
		still: said('still') === null ? null : still(said('still')),
		image: imageOf(source),
	};
	const isImage = (n) => meta.image !== null && (n === meta.image.name || n === meta.image.size);
	meta.uses = (name) => all.some((u) => u.name === name);
	meta.declared = (name) => all.find((u) => u.name === name);
	/** The uniforms Kolahal sets for it, in its order. */
	meta.sets = all.map((u) => u.name).filter((n) => n in KNOWN || isImage(n));
	/** The uniforms it declares that nothing sets: each stays 0. */
	meta.unset = all.map((u) => u.name).filter((n) => n !== INPUT && !(n in KNOWN) && !isImage(n) && !params.some((p) => p.name === n) && !data.some((d) => d.name === n));
	meta.pace = pace(meta);
	return meta;
}

/** The header's lines that can't be read, each with what to write instead. The shader works without them. */
export function warnings(source) {
	const tags = directives(source);
	const quoted = (name, said) => (said ? `'@${name} ${said}'` : `'@${name}'`);
	const out = [];
	if (tags.has('fps') && fps(tags.get('fps')) === null) out.push(`${quoted('fps', tags.get('fps'))}: write a whole number from 1 to ${MAX_FPS}`);
	if (tags.has('settles') && settles(tags.get('settles')) === null)
		out.push(`${quoted('settles', tags.get('settles'))}: write the seconds, from ${number(MIN_SETTLES)} to ${number(MAX_SETTLES)}`);
	if (tags.has('still') && still(tags.get('still')) === null) out.push(`${quoted('still', tags.get('still'))}: write the seconds, from 0 to ${number(MAX_STILL)}`);
	const images = imageLines(source);
	if (images.length && readImage(images[0]) === null) out.push(`${quoted('image', images[0])}: write '@image photo Photo', a name that Kolahal doesn't set, then a label`);
	for (const line of images.slice(1)) out.push(`${quoted('image', line)}: a shader takes one photo, so this line is left out`);
	return out;
}

const typeNames = (counts) => counts.map((n) => (n === 1 ? 'float' : `float${n}`)).join(' or ');

/** What keeps [source] from being used, checked before it is compiled. Empty when it can be tried. */
export function problems(source) {
	const out = [];
	if (new TextEncoder().encode(source).length > MAX_BYTES) out.push(`the file is larger than ${MAX_BYTES / 1024} KB`);
	const all = uniforms(source);
	if (!all.some((u) => u.name === INPUT && u.type === 'shader' && !u.array)) out.push(`it needs 'uniform shader ${INPUT};', the surface it draws over`);
	const image = imageOf(source);
	for (const u of all) {
		if (u.name === INPUT) continue;
		const counts = KNOWN[u.name];
		const declared = `${u.type}${u.array ? '[]' : ''}`;
		if (image && u.name === image.name) { if (u.type !== 'shader' || u.array) out.push(`'${u.name}' must be a shader, not ${declared}`); }
		else if (image && u.name === image.size) { if (u.floats !== 2) out.push(`'${u.name}' must be a float2, not ${declared}`); }
		else if (u.type === 'shader') out.push(`'${u.name}': the only shader inputs are ${INPUT} and a photo's ('// @image ${u.name} Photo')`);
		else if (counts && !counts.includes(u.floats)) out.push(`'${u.name}' must be a ${typeNames(counts)}, not ${u.type}${u.array ? '[]' : ''}`);
	}
	if (image) {
		if (!all.some((u) => u.name === image.name)) out.push(`'@image ${image.name}' needs 'uniform shader ${image.name};', the photo`);
		if (!all.some((u) => u.name === image.size)) out.push(`'@image ${image.name}' needs 'uniform float2 ${image.size};', its size`);
	}
	const lines = paramLines(source);
	if (lines.length > MAX_PARAMS) out.push(`it has ${lines.length} parameters, and can have ${MAX_PARAMS}`);
	const seen = new Set();
	for (const line of lines) {
		const p = readParam(line);
		if (!p) {
			out.push(`'@param ${line}' can't be read: write '@param amount 0.0..2.0 = 1.0 Title' or '@param shape a|b = a Title'`);
			continue;
		}
		if (p.name in KNOWN || p.name === INPUT || (image && (p.name === image.name || p.name === image.size))) out.push(`'${p.name}' can't be a parameter: Kolahal sets it`);
		else if (seen.has(p.name)) out.push(`the parameter '${p.name}' is there twice`);
		else if (!all.some((u) => u.name === p.name && u.floats === 1)) out.push(`the parameter '${p.name}' needs 'uniform float ${p.name};'`);
		seen.add(p.name);
	}
	const lists = dataLines(source);
	if (lists.length > MAX_DATA) out.push(`it has ${lists.length} @data lines, and can have ${MAX_DATA}`);
	const unread = (said) => `'@data ${said}' can't be read: write '@data electrons 8', a name that Kolahal doesn't set and 1 to ${MAX_NUMBERS} numbers`;
	for (const line of lists) {
		const d = readData(line);
		if (!d) out.push(unread(line));
		else if (image && (d.name === image.name || d.name === image.size)) out.push(unread(d.name));
		// The parameters' names are in it too.
		else if (seen.has(d.name)) out.push(`the name '${d.name}' is there twice`);
		else if (!all.some((u) => u.name === d.name && u.type === 'float' && u.length === d.length)) out.push(`'@data ${d.name}' needs 'uniform float ${d.name}[${d.length}];'`);
		if (d) seen.add(d.name);
	}
	return out;
}

/** A compiler's message ("error: 12: unknown identifier 'x'", with more lines after): { line, text }. */
export function compileError(message) {
	const m = ERROR.exec(message);
	if (!m) {
		const first = message.split('\n').map((s) => s.trim()).find(Boolean);
		return { line: null, text: first ?? "it doesn't compile" };
	}
	return { line: Number(m[1]), text: m[2].trim() };
}

/** The problem as the log says it: "line 37: unknown identifier 'bgg'". */
export const problemText = (e) => (e.line === null ? e.text : `line ${e.line}: ${e.text}`);
/** The log's first letter in capitals (Shaders.problemLine). */
export const capital = (s) => s.replace(/^./, (c) => c.toUpperCase());

/** Whether a shader can be the live wallpaper; why not, in the app's words (WallpaperChoice.problem), or null. */
export function wallpaperProblem(name, meta) {
	if (meta.once !== null) return `${name} is a one-off: it plays once`;
	if (meta.text) return `${name} works on text, and a wallpaper has none`;
	return null;
}

// ---- ShaderTurn -----------------------------------------------------------------------------

/** The furthest a finger turns a shader up and down: 80 degrees (ShaderTurn.MOST_Y). */
const MOST_TURN_Y = (80 * Math.PI) / 180;

/** `turn` after a drag of [dx], [dy] over a surface [width] wide, from [x], [y]: the width is half a turn (ShaderTurn.drag). */
export function turned([x, y], dx, dy, width) {
	const whole = 2 * Math.PI;
	const across = x + (dx / width) * Math.PI;
	return [across - whole * Math.round(across / whole), clamp(y + (dy / width) * Math.PI, -MOST_TURN_Y, MOST_TURN_Y)];
}

// ---- ShaderClock ----------------------------------------------------------------------------

/** The moment a scene that moves is shown at where it stands still, without `@still`: rain and snow fill the screen by then (ShaderStill.FIRST). */
const STILL_FIRST = 40;
/** The clock of a picture of a shader, in seconds: a one-off part way through, as in the app's lists, a moving one once its screen is full. */
export const pictureSeconds = (meta) => (meta.once !== null ? meta.once * 0.4 : meta.animated ? meta.still ?? STILL_FIRST : 0);

/** How often a shader that moves is drawn (ShaderClock.Pace.of). */
export function pace(meta) {
	if (meta.once !== null) return { fps: meta.fps ?? MAX_FPS, settlesMs: IDLE_MS, readsTouch: false, onlyAfterTouch: false };
	const reads = meta.uses('touch') || meta.uses('touchAge') || meta.uses('pressed');
	const touchClock = meta.animated && meta.uses('touchAge') && !meta.uses('time') && !meta.uses('progress');
	return {
		fps: meta.fps ?? FPS,
		settlesMs: meta.settles !== null ? Math.trunc(meta.settles * 1000) : IDLE_MS,
		readsTouch: reads,
		onlyAfterTouch: touchClock && meta.settles !== null,
	};
}

/** Frames a second while a touch settles (ShaderClock.Pace.touchedFps). */
const touchedFps = (p) => Math.max(p.fps, FPS);

/** Whether a frame of the screen that comes [gapMs] after the last one drawn is one to draw, with [frame] ms between two (ShaderPacer.due). */
export const due = (gapMs, frame) => gapMs >= frame - Math.max(1, frame / 25);

/** The time from one frame to the next, in ms; null when it stands still until the next touch. [sinceTouchMs]: null before one. */
export function frameMs(p, sinceTouchMs) {
	const settling = sinceTouchMs !== null && sinceTouchMs < p.settlesMs;
	if (p.onlyAfterTouch && !settling) return null;
	return 1000 / Math.min(p.readsTouch && settling ? touchedFps(p) : p.fps, MOST);
}

/** How far the clock moves for [gapMs] between two frames [frame] ms apart: a long gap is one step. */
export const step = (gapMs, frame) => clamp(gapMs, 0, Math.max(PAUSE_MS, 2 * frame));

/** How often a shader that moves is drawn, as `shader check` says it. */
export function redrawn(p) {
	const s = p.settlesMs / 1000;
	const seconds = Number.isInteger(s) ? String(s) : String(s);
	if (p.onlyAfterTouch) return `redrawn ${touchedFps(p)} times a second for ${seconds} s after a touch`;
	if (p.readsTouch && p.fps < FPS) return `redrawn ${p.fps} times a second, ${touchedFps(p)} for ${seconds} s after a touch`;
	return `redrawn ${p.fps} times a second`;
}

/** What `shader check` says of one without problems, after "Shader <name> ": "compiles", then a line each. */
export function checkLines(meta) {
	return [
		'compiles',
		meta.sets.length ? `Kolahal sets: ${meta.sets.join(', ')}` : null,
		meta.unset.length ? `Not set by Kolahal, so 0: ${meta.unset.join(', ')}` : null,
		meta.params.length ? `Parameters: ${meta.params.map((p) => `${p.name} ${p.range}`).join(', ')}` : null,
		meta.animated ? `Animated: ${redrawn(meta.pace)}` : null,
	].filter(Boolean);
}
