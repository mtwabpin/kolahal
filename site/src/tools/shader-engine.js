// How the website draws a shader, as Kolahal does: home as its input, the uniforms the app sets (ShaderUniforms.set),
// and compiling and drawing it with CanvasKit (Skia in WebAssembly, canvaskit.mjs). The Shader preview
// (components/ShaderPreview.astro) and the pictures of the Shader gallery (components/ShaderGallery.astro) share it,
// and scripts/check-gallery.mjs checks it. Nothing here touches the page: the canvases and CanvasKit are given.
import * as M from './shader-meta.js';

// ---- The theme ------------------------------------------------------------------------------

/** '#191724' as three numbers from 0 to 1. */
export const rgb = (hex) => [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16) / 255);
const luminance = (hex) => {
	const [r, g, b] = rgb(hex).map((v) => (v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4));
	return 0.2126 * r + 0.7152 * g + 0.0722 * b;
};
/** Whether a theme's palette is a dark one. */
export const isDark = (palette) => luminance(palette.background) < luminance(palette.text);

/** The shader's names for the theme's roles (WallpaperWriter.colors). */
const ROLE = {
	bg: 'background', surface: 'surface', fg: 'text', dim: 'muted', accent: 'accent',
	error: 'error', warn: 'warn', good: 'good', info: 'info', link: 'link',
};

// ---- Home, drawn as the shader's input --------------------------------------------------------

const FONT_DP = 14;
const LINE_DP = 22;

/** A character's cell, in px, where one dp is [scale] px. */
export function cellOf(scale) {
	const px = FONT_DP * scale;
	return { w: px * 0.6, h: Math.max(LINE_DP * scale, px * 1.2), px };
}

/** The grid as the app works it out when the columns aren't known: what fits, in the middle. */
export function gridOf(w, h, cell) {
	const cols = Math.floor(w / cell.w);
	return { cols, rows: Math.floor(h / cell.h), left: (w - cols * cell.w) / 2 };
}

export const hhmm = (t) => `${String(t.getHours()).padStart(2, '0')}:${String(t.getMinutes()).padStart(2, '0')}`;

/**
 * Draws home on the 2D canvas [g]: the page, and the log's lines over it.
 * - [scale]: px for one dp. [palette]: the theme's. [time]: what the phone's clock says.
 * - [name]: the shader the last line names. [lines]: false for the page alone, as the live wallpaper has it.
 * - [share]: how much of the phone's wallpaper shows through the page, from 0 to 1.
 */
export function drawHome(g, { w, h, scale, palette: p, time: t, name, lines: withLines = true, share = 0 }) {
	const [r, gr, b] = rgb(p.background).map((v) => Math.round(v * 255));
	g.clearRect(0, 0, w, h);
	g.fillStyle = `rgba(${r},${gr},${b},${(1 - share) * M.PAGE_ALPHA})`;
	g.fillRect(0, 0, w, h);
	if (!withLines) return;
	const c = cellOf(scale);
	const { cols, rows, left } = gridOf(w, h, c);
	const ago = (min) => hhmm(new Date(t.getTime() - min * 60_000));
	// The world clock as it was when `clock` was typed, six minutes ago.
	const zone = (offset) => hhmm(new Date(t.getTime() + (offset * 60 + t.getTimezoneOffset() - 6) * 60_000));
	const cmd = (text, time) => ({ text, color: p.text, time, bold: true, bar: p.accent });
	const out = (text, color = p.text, bar = p.accent) => ({ text, color, bar });
	const entries = [
		[cmd('clock', ago(6)), out(`Tokyo     ${zone(9)}`), out(`Lisbon    ${zone(0)}`), out(`London    ${zone(0)}`), out(`New York  ${zone(-5)}`)],
		[cmd('weather', ago(4)), out('Lisbon 14°, clear'), out('Tomorrow 19°, sunny', p.muted)],
		[cmd('open mps', ago(3)), out("No app matches 'mps'", p.error, p.error)],
		[cmd(`shader ${name}`, ago(0)), out(`Shader: ${name}`, p.info), out("'shader off' turns it off", p.muted)],
	];
	// From the bottom up, as the log is: the prompt last, a line over the bottom edge.
	const lines = [];
	for (const e of entries) lines.push(null, ...e);
	const prompt = { text: '', color: p.text };
	lines.push(null, prompt);
	const top = rows - 1 - lines.length;
	const font = (bold) => `${bold ? 600 : 400} ${c.px}px "JetBrains Mono", monospace`;
	g.textBaseline = 'middle';
	lines.forEach((row, i) => {
		const at = top + i;
		if (!row || at < 2) return;
		const y = at * c.h;
		if (row.bar) {
			g.globalAlpha = 0.45;
			g.fillStyle = row.bar;
			g.fillRect(left, y, Math.max(1, 2 * scale), c.h);
			g.globalAlpha = 1;
		}
		const x = left + c.w;
		if (row.bold || row === prompt) {
			g.font = font(true);
			g.fillStyle = p.accent;
			g.fillText('$', x, y + c.h / 2);
		}
		g.font = font(row.bold);
		g.fillStyle = row.color;
		const room = cols - 3 - (row.time ? 6 : 0);
		const words = row.text.length > room ? row.text.slice(0, Math.max(0, room - 1)) + '…' : row.text;
		g.fillText(words, x + (row.bold ? 2 * c.w : 0), y + c.h / 2);
		if (row.time) {
			g.font = font(false);
			g.fillStyle = p.muted;
			g.fillText(row.time, left + (cols - 6) * c.w, y + c.h / 2);
		}
		if (row === prompt) {
			g.fillStyle = p.accent;
			g.fillRect(x + 2 * c.w, y + (c.h - c.px * 1.2) / 2, c.w, c.px * 1.2);
		}
	});
}

// ---- The uniforms -----------------------------------------------------------------------------

/** Whether a shader's clock moves: it is animated, and reads one. */
export const usesClock = (meta) => meta.animated && (meta.uses('time') || meta.uses('touchAge') || meta.uses('progress'));

/** How far a one-off that runs for [once] seconds has come: over and over, with a second between (ShaderUniforms.set). */
export const progress = (seconds, once) => Math.min((seconds % (once + 1)) / once, 1);

/** `date`: the year, the month, the day and the seconds since midnight. */
export const dateOf = (t) => [
	t.getFullYear(), t.getMonth() + 1, t.getDate(),
	t.getHours() * 3600 + t.getMinutes() * 60 + t.getSeconds() + t.getMilliseconds() / 1000,
];

/**
 * The uniforms that a compiled shader declares, as ShaderUniforms.set gives them, for one frame [f]:
 * - `w`, `h`, `scale` (px for one dp), `palette`;
 * - `seconds` (its clock), `touch` ({ x, y, at }: px, and the clock then; or null), `pressed`, `tilt`, `turn`;
 * - `wallpaper`, `battery` (0 to 1), `charging`, `corner`, `cutout`, `date` (dateOf);
 * - `values` (the parameters set, by name), `photo` (its width and height, or null).
 */
export function uniformsOf(meta, { slots, count }, f) {
	const u = new Float32Array(count);
	const put = (name, ...v) => {
		const d = meta.declared(name);
		const s = slots.get(name);
		if (!d || !s || d.floats !== v.length || s.n !== v.length) return;
		u.set(v, s.slot);
	};
	const c = cellOf(f.scale);
	const { cols, rows, left } = gridOf(f.w, f.h, c);
	const seconds = usesClock(meta) ? f.seconds : 0;
	const touch = meta.uses('touch') || meta.uses('touchAge') ? f.touch ?? null : null;
	put('time', seconds);
	if (meta.once !== null) put('progress', progress(seconds, meta.once));
	put('resolution', f.w, f.h);
	put('cell', c.w, c.h);
	put('grid', cols, rows);
	put('origin', left, 0);
	put('dark', isDark(f.palette) ? 1 : 0);
	put('wallpaper', f.wallpaper ? 1 : 0);
	put('touch', touch ? touch.x : -1, touch ? touch.y : -1);
	put('touchAge', !touch ? M.NEVER : meta.animated ? Math.max(0, seconds - touch.at) : 0);
	put('pressed', f.pressed ? 1 : 0);
	put('battery', f.battery);
	put('charging', f.charging ? 1 : 0);
	put('corner', f.corner ?? 0);
	if (!meta.declared('cutout')?.color) put('cutout', ...(f.cutout ?? [0, 0, 0, 0]));
	put('tilt', ...(f.tilt ?? [0, 0]));
	put('turn', ...(f.turn ?? [0, 0]));
	put('seed', 0);
	if (meta.declared('date')?.floats === 4) put('date', ...f.date);
	if (meta.image) put(meta.image.size, ...(f.photo ?? [0, 0]));
	for (const prm of meta.params) put(prm.name, f.values?.get(prm.name) ?? prm.default);
	for (const [name, role] of Object.entries(ROLE)) {
		const d = meta.declared(name);
		if (d && (d.color || d.floats === 4)) put(name, ...rgb(f.palette[role]), 1);
	}
	return u;
}

// ---- How fast it is drawn -----------------------------------------------------------------------

/** Under this many frames a second for SLOW_MS a shader is too heavy, and one that asks for fewer when it gets two thirds of them. */
const SLOW_FPS = 12;
const SLOW_MS = 3000;
/** The least share of the pixels' width and height that is drawn. */
export const THINNEST = 0.3;

/** How often a shader that moves was drawn, for countFrame: since when, at which rate, and how often. */
export const newPace = () => ({ from: 0, last: 0, frames: 0, frame: 0 });

/**
 * Counts in [pace] a frame drawn at [now], of a shader that wants one each [frame] ms, and says what share of the pixels'
 * width and height to draw from here on: [thin], as now, or less once it is too slow. [busy]: how long a frame keeps the page busy, in ms.
 */
export function countFrame(pace, now, frame, thin, busy = 0) {
	// A long gap isn't the shader: the page was hidden, or it has only just begun again. Nor are the frames before a touch,
	// or after it, that it wanted at another rate.
	if (!pace.from || frame !== pace.frame || now - pace.last > 1500 + busy) {
		Object.assign(pace, { from: now, last: now, frames: 0, frame });
		return thin;
	}
	pace.last = now;
	pace.frames++;
	const ms = now - pace.from;
	const fps = (pace.frames * 1000) / ms;
	// Under half of that it doesn't take as long to see.
	if (ms < (fps < SLOW_FPS / 2 ? SLOW_MS / 2 : SLOW_MS)) return thin;
	pace.from = 0;
	if (fps >= Math.min(SLOW_FPS, (1000 / frame) * 0.67) || thin <= THINNEST) return thin;
	// As many fewer as should do, in one step, but never less than half the width at once.
	return Math.max(THINNEST, thin * Math.max(0.5, Math.min(0.8, Math.sqrt(fps / (SLOW_FPS * 1.5)))));
}

// ---- CanvasKit --------------------------------------------------------------------------------

/**
 * Compiles [source] with the CanvasKit [ck]: { effect, slots, count }, or { problem } as compileError words it.
 * `effect.delete()` frees it.
 */
export function compile(ck, source) {
	let message = '';
	const effect = ck.RuntimeEffect.Make(source, (m) => (message = m));
	if (!effect) return { problem: M.compileError(message || "it doesn't compile") };
	const slots = new Map();
	for (let i = 0; i < effect.getUniformCount(); i++) {
		const u = effect.getUniform(i);
		slots.set(effect.getUniformName(i), { slot: u.slot, n: u.columns * u.rows });
	}
	return { effect, slots, count: effect.getUniformFloatCount() };
}

/**
 * Draws a compiled shader over all of [canvas] (a CanvasKit one), [w] x [h] px, with [paint]. [content] is the surface it
 * is drawn over and [photo] its photo, both CanvasKit shaders; [clear], a clear one, is what it gets for a photo that
 * isn't there, as in the app. Throws when CanvasKit refuses it.
 */
export function drawShader(ck, canvas, paint, { made, meta, uniforms, content, photo, clear, w, h }) {
	// Each child in the order the shader declares them.
	const children = meta.uniforms.filter((u) => u.type === 'shader').map((u) => (u.name === M.INPUT ? content : photo ?? clear));
	const shader = made.effect.makeShaderWithChildren(uniforms, children);
	try {
		paint.setShader(shader);
		canvas.drawRect(ck.LTRBRect(0, 0, w, h), paint);
	} finally {
		shader?.delete();
	}
}

/** A clear shader: what a shader gets for a photo while there is none. */
export const clearShader = (ck) => ck.Shader.MakeColor(ck.TRANSPARENT, ck.ColorSpace.SRGB);

let loading = null;
/**
 * CanvasKit from the site's own folder [base], loaded once for the page. Rejects with `where` 'script' when it couldn't be
 * downloaded, and 'start' when the browser can't run it.
 */
export function loadCanvasKit(base) {
	loading ??= new Promise((done, fail) => {
		const no = (where) => fail(Object.assign(new Error(`CanvasKit: ${where}`), { where }));
		const s = document.createElement('script');
		s.src = `${base}canvaskit.js`;
		s.onerror = () => {
			s.remove();
			no('script');
		};
		s.onload = () =>
			Promise.resolve()
				.then(() => window.CanvasKitInit({ locateFile: (f) => base + f }))
				.then(done, () => no('start'));
		document.head.append(s);
	});
	// Try again asks for it again.
	loading.catch(() => (loading = null));
	return loading;
}

/** A WebGL context of CanvasKit's for [canvas], or null where the browser has none. */
export function webgl(ck, canvas) {
	try {
		const handle = ck.GetWebGLContext(canvas, { antialias: 0, depth: 0, stencil: 0, alpha: 1, premultipliedAlpha: 1 });
		return handle ? ck.MakeWebGLContext(handle) : null;
	} catch {
		return null;
	}
}
