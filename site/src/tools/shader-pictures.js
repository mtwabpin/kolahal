// The pictures of the Shader gallery: one still frame of each shader, drawn in the browser when its card comes near the
// screen. One small WebGL canvas, off the page, draws them all, one after another, and each is copied out as a JPEG that
// is kept for the visit. So 125 shaders cost one context, and a phone has at most one frame to draw at a time.
import * as M from './shader-meta.js';
import * as E from './shader-engine.js';
import { PHOTO, drawPhoto, pictureFrame, pictureHasLines, pictureTime } from './shader-sample.js';
import { keep, read } from './shader-store.js';

/** A picture's size, in px: sharp on a phone's card, and few enough to be drawn in a moment. */
export const WIDE = 324;
export const HIGH = 576;

/** A page with nothing to draw with: `why` is 'script' (not downloaded), 'start' (it can't run) or 'webgl' (there is none). */
export class NoPictures extends Error {
	constructor(why) {
		super(`No pictures: ${why}`);
		this.why = why;
	}
}

const canvas = (w, h) => Object.assign(document.createElement('canvas'), { width: w, height: h });

/** What draws the pictures, made by [start]. [base]: CanvasKit's folder. */
export class Pictures {
	constructor(base) {
		this.base = base;
		this.stage = null;
		this.staging = null;
	}

	/** Everything a picture needs, made at the first one and again after the browser took the context away. Rejects with NoPictures. */
	async #start() {
		const ck = await E.loadCanvasKit(this.base).catch((e) => {
			throw new NoPictures(e.where ?? 'start');
		});
		const screen = canvas(WIDE, HIGH);
		const gl = E.webgl(ck, screen);
		const surface = gl && ck.MakeOnScreenGLSurface(gl, WIDE, HIGH, ck.ColorSpace.SRGB);
		if (!surface) {
			gl?.delete();
			throw new NoPictures('webgl');
		}
		gl.setResourceCacheLimitBytes(16 * 1024 * 1024);
		screen.addEventListener('webglcontextlost', () => this.stage?.screen === screen && this.end(), { once: true });
		return { ck, screen, gl, surface, paint: new ck.Paint(), clear: E.clearShader(ck), photo: null, page: canvas(WIDE, HIGH), out: canvas(WIDE, HIGH) };
	}

	/** Frees the context and what is on the graphics chip. The next picture makes them again. */
	end() {
		const s = this.stage;
		this.stage = this.staging = null;
		if (!s) return;
		for (const o of [s.photo, s.clear, s.paint, s.surface]) o?.delete();
		s.gl.delete();
		s.screen.getContext('webgl2')?.getExtension('WEBGL_lose_context')?.loseContext();
	}

	/** Loads what draws, so that a page without it says so before the first picture. Rejects with NoPictures. */
	async ready() {
		if (this.stage) return this.stage;
		this.staging ??= this.#start();
		try {
			this.stage = await this.staging;
		} catch (e) {
			this.staging = null;
			throw e;
		}
		return this.stage;
	}

	/**
	 * The picture of the shader [name], whose code is [code], in a theme's [palette]: a data: address of a JPEG. Null when
	 * it doesn't compile here, or can't be drawn. Rejects with NoPictures, or when the context was lost meanwhile.
	 */
	async draw(name, code, palette) {
		const meta = M.parse(code);
		if (M.problems(code).length) return null;
		if (pictureHasLines(meta)) await Promise.all([400, 600].map((w) => document.fonts.load(`${w} 12px "JetBrains Mono"`))).catch(() => null);
		const { ck, screen, surface, paint, clear, page, out } = await this.ready();
		const made = E.compile(ck, code);
		if (made.problem) return null;
		const size = { w: WIDE, h: HIGH };
		const frame = pictureFrame(name, meta, { ...size, palette });
		E.drawHome(page.getContext('2d', { willReadFrequently: true }), { ...size, scale: frame.scale, palette, time: pictureTime(name), name, lines: pictureHasLines(meta) });
		const image = ck.MakeImageFromCanvasImageSource(page);
		const content = image.makeShaderOptions(ck.TileMode.Decal, ck.TileMode.Decal, ck.FilterMode.Nearest, ck.MipmapMode.None);
		let drawn = true;
		try {
			const c = surface.getCanvas();
			c.clear(ck.TRANSPARENT);
			const uniforms = E.uniformsOf(meta, made, frame);
			E.drawShader(ck, c, paint, { made, meta, uniforms, content, photo: frame.photo && this.#photo(), clear, ...size });
			surface.flush();
			// In the same turn as the drawing: after it the browser may clear the WebGL canvas.
			const g = out.getContext('2d');
			g.fillStyle = palette.background;
			g.fillRect(0, 0, WIDE, HIGH);
			g.drawImage(screen, 0, 0);
		} catch {
			drawn = false;
		}
		for (const o of [content, image, made.effect]) o.delete();
		if (!this.stage || (screen.getContext('webgl2') ?? screen.getContext('webgl'))?.isContextLost()) {
			this.end();
			throw new Error('the context was lost');
		}
		if (!drawn) return null;
		// Waits for the chip too, so the next picture isn't begun before this one is done.
		const blob = await new Promise((done) => out.toBlob(done, 'image/jpeg', 0.86));
		return blob && new Promise((done) => {
			const r = new FileReader();
			r.onload = () => done(r.result);
			r.onerror = () => done(null);
			r.readAsDataURL(blob);
		});
	}

	/** The sample photo as a shader's child, drawn when it is first wanted. */
	#photo() {
		const s = this.stage;
		if (!s.photo) {
			const c = canvas(...PHOTO);
			drawPhoto(c.getContext('2d'));
			const { ck } = s;
			s.photo = ck.MakeImageFromCanvasImageSource(c).makeShaderOptions(ck.TileMode.Clamp, ck.TileMode.Clamp, ck.FilterMode.Linear, ck.MipmapMode.None);
		}
		return s.photo;
	}
}

// ---- Kept for the visit -----------------------------------------------------------------------

/** The most characters of pictures kept, under what browsers give a page: the list and the filters need room too. */
const ROOM = 3_600_000;
let used = null;
const PICTURE = 'kolahal-shaders-picture:';
/** A picture's place: the shader's checksum, so a new version is drawn anew, and the theme. */
const keyOf = (entry, mode) => `${PICTURE}${mode}:${entry.sha256.slice(0, 16)}`;

export const keptPicture = (entry, mode) => {
	const url = read(keyOf(entry, mode));
	return typeof url === 'string' && url.startsWith('data:image/jpeg') ? url : null;
};
export function keepPicture(entry, mode, url) {
	if (used === null) {
		used = 0;
		try {
			for (let i = 0; i < sessionStorage.length; i++) {
				const key = sessionStorage.key(i);
				if (key?.startsWith(PICTURE)) used += sessionStorage.getItem(key)?.length ?? 0;
			}
		} catch {
			used = ROOM;
		}
	}
	if (used + url.length > ROOM) return;
	if (keep(keyOf(entry, mode), url)) used += url.length;
	else used = ROOM;
}
