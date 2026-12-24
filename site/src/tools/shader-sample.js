// What the website shows a shader with where the app would have the phone's own: a photo, the screen time and unlocks a
// parameter follows, and a touch. So a shader that draws one of these looks like itself on a page without a phone.
import * as M from './shader-meta.js';
import { dateOf } from './shader-engine.js';

/**
 * A day and a week of somebody's phone: the values a parameter can follow (ShaderValues, UsageValues), each as the share of
 * its range that the parameter gets. `todos` is the count itself.
 */
const VALUES = {
	battery: 0.8, day: 0.75, todos: 3,
	unlocks: 0.42, 'unlocks.usual': 0.35, screen: 0.4, 'screen.usual': 0.35, away: 0.5,
	...Object.fromEntries([0.35, 0.6, 0.2, 0.75, 0.45, 0.9, 0.4].map((v, i) => [`unlocks.d${i + 1}`, v])),
	...Object.fromEntries([0.55, 0.8, 0.4, 1, 0.65, 0.3, 0.7].map((v, i) => [`screen.d${i + 1}`, v])),
	...Object.fromEntries([0.05, 0, 0.3, 0.55, 0.35, 0.6, 0.9, 0.45].map((v, i) => [`screen.h${i + 1}`, v])),
};

/**
 * The sample a parameter is shown at, or null for its own default. A default that already draws something is the author's
 * sample; only one at the least there is, as "no screen time yet", gets one from here.
 */
export function sampleOf(param) {
	const v = param.follow === null ? undefined : VALUES[param.follow];
	if (v === undefined || param.default !== param.min || param.choices.length) return null;
	return param.clean(param.follow === 'todos' ? v : param.min + v * (param.max - param.min));
}

/** The samples of a shader's parameters, by name: only those that have one. */
export const sampleValues = (meta) => new Map(meta.params.map((p) => [p.name, sampleOf(p)]).filter(([, v]) => v !== null));

/** Whether a shader shows nothing of its own until it is touched (ShaderStill.needsTouch). */
export const needsTouch = (meta) => meta.pace.onlyAfterTouch;

/** A picture's day, in November, and its hour: early evening, with a low sun or the first stars. One whose subject has an hour of its own has that. */
const HOUR = 18;
const HOURS = { 'queen-of-the-night': 23 };
/** The time on the phone in the picture of the shader [name]. */
export const pictureTime = (name) => new Date(2026, 10, 23, HOURS[name] ?? HOUR, 0);

/** How wide a picture's phone is, in dp: a narrow one, so that letters, flakes and leaves can be seen in a small picture. */
const PICTURE_DP = 240;

/** Whether a shader's picture has home's lines: one that works on text, and a one-off, which plays over them. The rest are drawn as the live wallpaper. */
export const pictureHasLines = (meta) => M.wallpaperProblem('', meta) !== null;

/**
 * One frame that shows what a shader is, for a picture [w] x [h] px (uniformsOf): a scene as the
 * live wallpaper, at a moment when it is full. A shader that shows nothing without a touch has just been touched.
 */
export function pictureFrame(name, meta, { w, h, palette }) {
	const seconds = M.pictureSeconds(meta);
	return {
		w, h, palette, seconds,
		scale: w / PICTURE_DP,
		wallpaper: !pictureHasLines(meta),
		touch: needsTouch(meta) ? { x: w * 0.5, y: h * 0.42, at: seconds - Math.min(1.2, (meta.pace.settlesMs / 1000) * 0.3) } : null,
		battery: VALUES.battery,
		date: dateOf(pictureTime(name)),
		values: sampleValues(meta),
		photo: meta.image?.required ? PHOTO : null,
	};
}

/** The sample photo's size, in px. */
export const PHOTO = [360, 640];

/** Draws the sample photo on the 2D canvas [g], PHOTO px large: hills at dusk over water. Drawn here, so it is nobody's. */
export function drawPhoto(g) {
	const [w, h] = PHOTO;
	const down = (stops, y0, y1) => {
		const fill = g.createLinearGradient(0, y0, 0, y1);
		stops.forEach(([at, color]) => fill.addColorStop(at, color));
		return fill;
	};
	const shore = h * 0.6;
	g.fillStyle = down([[0, '#2f3560'], [0.45, '#8a5a83'], [0.8, '#e98f6b'], [1, '#f8cf8e']], 0, shore);
	g.fillRect(0, 0, w, shore);
	g.fillStyle = '#ffe9bd';
	g.beginPath();
	g.arc(w * 0.64, shore * 0.8, w * 0.07, 0, Math.PI * 2);
	g.fill();
	const hill = (color, base, high, turn) => {
		g.fillStyle = color;
		g.beginPath();
		g.moveTo(0, shore);
		for (let x = 0; x <= w; x += 6) g.lineTo(x, shore - base - high * (0.5 + 0.5 * Math.sin((x / w) * 5.2 + turn)));
		g.lineTo(w, shore);
		g.fill();
	};
	hill('#7b5b86', 34, 62, 0.4);
	hill('#4a3d66', 12, 58, 2.6);
	hill('#2b2747', 0, 30, 4.4);
	g.fillStyle = down([[0, '#d98a72'], [0.35, '#7a527f'], [1, '#262a4d']], shore, h);
	g.fillRect(0, shore, w, h - shore);
	// The sun's path on the water.
	g.fillStyle = 'rgba(255, 226, 176, 0.55)';
	for (let i = 0; i < 11; i++) {
		const wide = w * (0.12 + 0.02 * ((i * 7) % 5));
		g.fillRect(w * 0.64 - wide / 2 + ((i * 13) % 9) - 4, shore + 8 + i * i * 1.7, wide, 2.5);
	}
}
