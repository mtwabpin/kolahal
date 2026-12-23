/**
 * How many shaders and plugins Get shaders and Get plugins list, and how many plugin templates the app has, for the
 * sentences on the home page that give the number. Counted when the site is built, from the app repository's copies
 * of kolahal-scripts (app/src/shared, made by tools/copy-shared.mjs).
 */
const names = (files: Record<string, unknown>) => Object.keys(files).map((path) => path.replace(/^.*\//, ''));
const isTemplate = (name: string) => name.startsWith('template-');

const shaders = names(import.meta.glob('../../app/src/shared/shaders/*.agsl', { query: '?raw' }));
const plugins = names(import.meta.glob('../../app/src/shared/scripts/*.{lua,js}', { query: '?raw' }));

/** The shaders in Get shaders. */
export const SHADERS = shaders.length;
/** The plugins in Get plugins, which leaves the templates out. */
export const PLUGINS = plugins.filter((n) => !isTemplate(n)).length;
/** The plugin templates: the app has its own copies of them, under Start from a template. */
export const TEMPLATES = plugins.filter(isTemplate).length;

if (!SHADERS || !PLUGINS || !TEMPLATES) throw new Error("counts.ts: the plugins or shaders weren't found in app/src/shared");
