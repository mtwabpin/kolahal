/**
 * How many shaders, plugins and templates come with Kolahal, counted from the app's files when the
 * site is built, for the sentences on the home page that give the number.
 */
const names = (files: Record<string, unknown>) => Object.keys(files).map((path) => path.replace(/^.*\//, ''));
const isTemplate = (name: string) => name.startsWith('template-');

const shaders = names(import.meta.glob('../../app/src/main/assets/shaders/*.agsl', { query: '?raw' }));
const library = names(import.meta.glob('../../app/src/main/assets/library/*.{lua,js}', { query: '?raw' }));

/** The shaders to use (ShaderCatalog.BUNDLED), without the templates beside them. */
export const SHADERS = shaders.filter((n) => !isTemplate(n)).length;
/** The library's plugins, templates and all, as the library's page counts them. */
export const PLUGINS = library.length;
/** The library's templates. */
export const TEMPLATES = library.filter(isTemplate).length;

if (!SHADERS || !PLUGINS || !TEMPLATES) throw new Error("counts.ts: the app's shaders or library weren't found in app/src/main/assets");
