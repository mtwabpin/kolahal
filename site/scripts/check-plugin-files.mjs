// Checks how the Plugin check sorts the files it is given (src/lib/plugin-files.mjs). Part of `pnpm build`.
import { deepStrictEqual } from 'node:assert';
import { asPlugin, isCode, moduleName } from '../src/lib/plugin-files.mjs';

const main = '-- @title Weather\n-- @modules forecast, icons\nlog(require("forecast"))';
const f = (path, text = 'return 1') => ({ path, text });
const read = (...files) => {
	const p = asPlugin(files);
	return p && [p.main.path, p.modules.map((m) => m.name), p.left];
};

deepStrictEqual(read(f('weather.lua', main)), ['weather.lua', [], []]);
// Loose files, in any order: the line says which is which.
deepStrictEqual(read(f('icons.lua'), f('forecast.lua'), f('weather.lua', main)), ['weather.lua', ['forecast', 'icons'], []]);
// A plugin's folder.
deepStrictEqual(read(f('weather/modules/forecast.lua'), f('weather/modules/other.lua'), f('weather/weather.lua', main)), ['weather/weather.lua', ['forecast', 'other'], []]);
// Two files that have nothing to do with each other: the one with a header is checked.
deepStrictEqual(read(f('b.lua'), f('a.lua', '-- @title A\nlog("a")')), ['a.lua', [], ['b.lua']]);
// Another language's file is no module.
deepStrictEqual(read(f('weather.lua', main), f('forecast.js')), ['weather.lua', [], ['forecast.js']]);
deepStrictEqual(read(f('modules/forecast.lua')), ['modules/forecast.lua', [], []]);
deepStrictEqual(read(), null);
deepStrictEqual([moduleName('a/Up.lua', 'lua'), moduleName('a/up.lua', 'lua'), moduleName('__proto__.lua', 'lua')], [null, 'up', null]);
deepStrictEqual([isCode('w/web/a.js', true), isCode('w/w.js', true), isCode('w/README.md', true), isCode('a.js', false)], [false, true, false, true]);
console.log('The Plugin check sorts its files as it should');
