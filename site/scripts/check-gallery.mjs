// Checks what the Shader gallery and the Shader preview work out for the shared shaders: which list is read and what of it
// is taken, the search, the filters and the addresses, and what a picture is drawn with. The shaders are the copies in
// app/src/shared/shaders. A few pictures are drawn, small and without a graphics chip, to see that a shader which needs
// something of a phone isn't empty. Part of `pnpm build`; `pnpm check-gallery` runs it alone.
import { deepStrictEqual as same, ok, rejects, throws } from 'node:assert';
import { createHash } from 'node:crypto';
import { readdirSync, readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import * as L from '../src/tools/shader-list.js';
import * as M from '../src/tools/shader-meta.js';
import * as E from '../src/tools/shader-engine.js';
import * as S from '../src/tools/shader-sample.js';

const site = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const dir = join(site, '..', 'app', 'src', 'shared', 'shaders');
const codes = new Map(readdirSync(dir).filter((f) => f.endsWith('.agsl')).map((f) => [f.slice(0, -5), readFileSync(join(dir, f), 'utf8')]));

// An index.json as kolahal-scripts' tools/check.mjs makes it, from the files' headers.
const line = (code, name) => new RegExp(`^// @${name}\\b[ \\t]*(.*)$`, 'm').exec(code)?.[1];
const entry = (name, code) => ({
	name,
	path: `shaders/${name}/${name}.agsl`,
	title: line(code, 'name'),
	desc: line(code, 'description'),
	author: line(code, 'author'),
	tags: line(code, 'tags').split(',').map((t) => t.trim()),
	animated: M.parse(code).animated,
	suits: Object.fromEntries(line(code, 'suits').split(',').map((s) => s.trim().split(' '))),
	requires: line(code, 'requires'),
	...(M.parse(code).once === null ? {} : { once: M.parse(code).once }),
	sha256: createHash('sha256').update(code).digest('hex'),
});
const index = { format: 1, scripts: [], shaders: [...codes].map(([n, c]) => entry(n, c)) };
const text = JSON.stringify(index);

// ---- The list -----------------------------------------------------------------------------------
same(['1.17.1', '1.18.0-dev', 'v1.2.3', '1.17', 'dev', ''].map(L.folderOf), ['1.17.1', '1.18.0', '1.2.3', null, null, null]);
const server = (answers) => {
	const asked = [];
	const get = async (url) => {
		asked.push(url.slice(L.SOURCE.length));
		return answers[url.slice(L.SOURCE.length)] ?? { status: 404, text: '' };
	};
	return { asked, get };
};
let s = server({ '1.17.1/index.json': { status: 200, text }, 'index.json': { status: 200, text } });
const list = await L.readList('1.17.1', s.get);
same([s.asked, list.base, list.shaders.length], [['1.17.1/index.json'], `${L.SOURCE}1.17.1/`, codes.size]);
// A version without a folder of its own reads the general list; one whose list is broken doesn't.
s = server({ 'index.json': { status: 200, text } });
same([(await L.readList('9.0.0', s.get)).base, s.asked], [L.SOURCE, ['9.0.0/index.json', 'index.json']]);
await rejects(L.readList('1.17.1', server({ '1.17.1/index.json': { status: 500, text: '' }, 'index.json': { status: 200, text } }).get));
await rejects(L.readList('1.17.1', server({}).get));
throws(() => L.parseList('<html>'));
throws(() => L.parseList('{"format":2,"shaders":[]}'));
throws(() => L.parseList('null'));
const good = index.shaders[0];
const odd = [good, good, { ...good, name: '../x' }, { ...good, name: 'b' }, { ...good, name: 'c', path: 'shaders/c/c.agsl', sha256: 'no' }, null, 7, { name: 'd', path: 'shaders/d/d.agsl', sha256: good.sha256 }];
same(L.parseList(JSON.stringify({ format: 1, shaders: odd })).map((e) => [e.name, e.title, e.tags]), [[good.name, good.title, good.tags], ['d', 'd', []]]);

// ---- The search, the filters and the address --------------------------------------------------------
const all = list.shaders;
const names = (f) => L.found(all, { ...L.none(), ...f }).map((e) => e.name);
same(names({}).length, all.length);
ok(names({ q: 'rain' }).includes('rain') && names({ q: 'RAIN  window' }).includes('rain-window') && !names({ q: 'rain window' }).includes('aura'));
same(names({ q: 'zzz' }), []);
same(names({ is: ['animated'] }).length + names({ is: ['still'] }).length, all.length);
// What the app lets be a live wallpaper, in the words of the file, is what the list's tags say.
same(new Set(names({ is: ['live'] })), new Set([...codes].filter(([n, c]) => M.wallpaperProblem(n, M.parse(c)) === null).map(([n]) => n)));
ok(names({ tag: 'jellyfish' }).every((n) => codes.get(n).includes('jellyfish')));
same(L.toggled(L.toggled(L.none(), 'animated'), 'still').is, ['still']);
same(L.toggled(L.toggled(L.none(), 'live'), 'dark').is, ['dark', 'live']);
same(L.toggled(L.toggled(L.none(), 'live'), 'live'), L.none());
for (const f of [L.none(), { q: 'a & b', is: ['still', 'light'], tag: 'screen time' }, { q: '', is: ['live'], tag: '' }]) same(L.fromQuery(L.toQuery(f)), f);
same(L.toQuery({ q: ' rain ', is: ['still', 'light'], tag: 'water' }), '?q=rain&is=still,light&tag=water');
same(L.fromQuery('?is=still,animated,no,once&tag=Water'), { q: '', is: ['animated', 'once'], tag: 'water' });
// Each chip and tag says how many it leaves, and none leaves nothing.
const still = L.toggled(L.none(), 'still');
for (const c of L.chips(all, still)) same(c.count, c.on ? names(still).length : L.found(all, L.toggled(still, c.id)).length);
ok(L.chips(all, still).every((c) => c.count > 0) && !L.chips(all, still).some((c) => c.id === 'once'));
const tags = L.tagsOf(all, still);
ok(tags.length > 5 && tags.every((t) => t.count === names({ ...still, tag: t.tag }).length && t.count > 0));
ok(L.tagsOf(all, { ...still, q: 'zzz', tag: 'water' }).some((t) => t.tag === 'water' && t.count === 0));

same(['?shader=jellyfish', '?x=1&shader=Rain-Window', '?shader=', '', '?shader=../x', '?shader=%3Cb%3E'].map(L.nameIn), ['jellyfish', 'rain-window', null, null, null, null]);
const jelly = { ...L.none(), tag: 'jellyfish' };
const first = L.found(all, jelly)[0];
const at = L.around(all, jelly, first.name);
same([at.at, at.of, at.before.name, at.after.name], [1, names(jelly).length, names(jelly).at(-1), names(jelly)[1]]);
same(L.around(all, jelly, 'rain').of, all.length);
same(L.around(all, jelly, 'nothing'), null);
same([L.isNewer('1.18.0', '1.17.1'), L.isNewer('1.9.0', '1.17.1'), L.isNewer('1.17.1', '1.17.1-dev'), L.isNewer('', '1.17.1')], [true, false, false, false]);

// ---- What a picture is drawn with ------------------------------------------------------------------
const palettes = JSON.parse(readFileSync(join(site, 'src', 'data', 'themes.json'), 'utf8')).themes['rose-pine'];
const require = createRequire(import.meta.url);
const wasm = dirname(require.resolve('canvaskit-wasm/bin/canvaskit.wasm'));
const ck = await require('canvaskit-wasm')({ locateFile: (file) => join(wasm, file) });

const size = { w: 36, h: 64 };
/** The uniforms of the shader [name]'s picture, by name. */
function given(name, mode = 'dark') {
	const meta = M.parse(codes.get(name));
	const made = E.compile(ck, codes.get(name));
	ok(!made.problem, name);
	const u = E.uniformsOf(meta, made, S.pictureFrame(name, meta, { ...size, palette: palettes[mode] }));
	ok(u.length === made.count && u.every(Number.isFinite), name);
	const out = Object.fromEntries([...made.slots].map(([k, { slot, n }]) => [k, [...u.slice(slot, slot + n)].map((v) => Math.round(v * 1000) / 1000)]));
	made.effect.delete();
	return out;
}
for (const name of codes.keys()) {
	const u = given(name);
	const meta = M.parse(codes.get(name));
	if (u.resolution) same(u.resolution, [36, 64], name);
	if (u.dark) same([u.dark, given(name, 'light').dark], [[1], [0]], name);
	if (u.wallpaper) same(u.wallpaper, [M.wallpaperProblem(name, meta) ? 0 : 1], name);
	if (u.progress) same(u.progress, [0.4], name);
	// A scene that moves is some time in, so that it isn't empty.
	if (u.time && meta.animated && meta.once === null) ok(u.time[0] >= 20, name);
}
same(given('pond').time, [41.5]);
same(given('photo-frame').photoSize, S.PHOTO);
same(given('rain').photoSize, [0, 0]);
// Its hours are 0 until the phone knows better; a default that draws something is kept.
ok(given('day-ring').h7[0] > 0 && given('kintsugi').d1[0] === 0.35 && given('koi').rest[0] === 480);
ok(given('ink').touchAge[0] > 0 && given('ink').touchAge[0] < 4 && given('fireflies').touchAge[0] === M.NEVER);

// How many pixels are drawn once frames that take [ms] each were counted for 12 s, with a touch at [touchAt].
const thinned = (name, ms, touchAt) => {
	const { pace } = M.parse(codes.get(name));
	const counted = E.newPace();
	let thin = 1;
	for (let now = ms, last = 0; now < 12_000; now += ms) {
		const frame = M.frameMs(pace, now >= touchAt ? now - touchAt : null);
		if (frame === null || !M.due(now - last, frame)) continue;
		last = now;
		thin = E.countFrame(counted, now, frame, thin, ms);
	}
	return thin;
};
// One drawn 10 times a second, and 30 after a touch, isn't slow because it was just touched.
for (let at = 3000; at < 6200; at += 50) same([at, thinned('aura', 1000 / 60, at), thinned('contour', 1000 / 60, at)], [at, 1, 1]);
// One that really is slow is drawn at fewer.
ok(thinned('aura', 250, Infinity) < 1 && thinned('aura', 250, 5000) < 1 && thinned('fireflies', 200, Infinity) < 1);

// Drawn small, over the page alone: each has something on it.
const surface = ck.MakeSurface(size.w, size.h);
const paint = new ck.Paint();
const clear = E.clearShader(ck);
const [r, g, b] = E.rgb(palettes.dark.background);
const content = ck.Shader.MakeColor(ck.Color4f(r, g, b, M.PAGE_ALPHA), ck.ColorSpace.SRGB);
const photo = ck.Shader.MakeColor(ck.Color4f(0.9, 0.5, 0.4, 1), ck.ColorSpace.SRGB);
for (const name of ['ink', 'day-ring', 'photo-frame', 'hearts', 'pond']) {
	const meta = M.parse(codes.get(name));
	const made = E.compile(ck, codes.get(name));
	const frame = S.pictureFrame(name, meta, { ...size, palette: palettes.dark });
	const c = surface.getCanvas();
	c.clear(ck.TRANSPARENT);
	E.drawShader(ck, c, paint, { made, meta, uniforms: E.uniformsOf(meta, made, frame), content, photo: frame.photo && photo, clear, ...size });
	surface.flush();
	const px = c.readPixels(0, 0, { width: size.w, height: size.h, colorType: ck.ColorType.RGBA_8888, alphaType: ck.AlphaType.Unpremul, colorSpace: ck.ColorSpace.SRGB });
	let drawn = 0;
	for (let i = 0; i < px.length; i += 4) if (Math.abs(px[i] - r * 255) + Math.abs(px[i + 1] - g * 255) + Math.abs(px[i + 2] - b * 255) > 12) drawn++;
	ok(drawn > size.w * size.h * 0.02, `${name} is empty: ${drawn} pixels`);
	made.effect.delete();
}
console.log(`The Shader gallery has ${all.length} shaders, and their pictures get what they need`);
