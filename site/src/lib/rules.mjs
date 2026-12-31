// Copied from mtwabpin/kolahal-scripts (1.28.0, 12002a13b080), tools/rules.mjs, by scripts/copy-rules.mjs: change it there.
// The rules a Kolahal script (Lua or JavaScript) or shader (AGSL) is checked by, as plain functions of its
// text: no file system, no compiler, no dependencies. It runs in Node and in a browser.
//
// - tools/check.mjs checks every file of this repository with it, and writes index.json.
// - Kolahal's website copies it for its Script check page (site/src/lib/rules.mjs in the app's repository,
//   with the commit it came from beside it). After a change here, run `node site/scripts/copy-rules.mjs`
//   there. The website's build fails while its copy differs from this branch's file.
//
// Two sets of rules, each issue saying which it is from:
// - "kolahal": what Kolahal's own editor says when a script is saved (ScriptCheck), and what keeps a shader
//   from being used (ShaderMeta.problems and .warnings), in the app's words. A script is saved either way.
//   With them, the few features that an older Kolahal fails at without a word ([olderKolahalIssues]). An
//   `@icon` name is checked in shape only: the font's names aren't here (ICON_NAME).
// - "library": what this repository asks of a script or shader it shares: a full header, the @requires that
//   newer features need, a size that can be read, and so on.
// Syntax isn't checked here: check.mjs has luac and Node for that, the website Lua 5.4 and acorn.
//
// An issue is { line, text, level, rules }: its line, counted from 1; its words, a short first line with any
// hints under it, one to a line ("\n"); "error" or "warning"; "kolahal" or "library". One in a plugin's module
// has `file` too, the module's name (forecast): without it, the issue is in the main file.
// tools/examples.mjs has sample scripts and what each gets, and tools/rules.test.mjs checks them.

// ---- what Kolahal reads -------------------------------------------------------------------------------

/** What may stand before a header line's comment mark, on its line. As `^\s*`, which would read blank lines over and over. */
const LINE_START = '^[^\\S\\n\\r\\u2028\\u2029]*';
// As Kolahal's ScriptMeta.USES: what `@uses` may name.
export const USES = ['internet', 'notifications', 'clipboard', 'apps', 'commands', 'dnd', 'work', 'todos', 'notes', 'reminders', 'calendar', 'feeds', 'usage', 'tty', 'effects', 'termux', 'backup', 'schedule', 'files', 'wallpaper', 'add'];
// As Kolahal's ScriptMeta.withInternet: they need the internet, so naming one declares it too.
const NEED_INTERNET = ['commands', 'termux'];
// As Kolahal's ScriptMeta.EVENTS: what `@on` may name.
export const EVENTS = ['unlock', 'charger', 'unplug', 'wifi', 'offline', 'vpn', 'notification', 'boot', 'headset', 'battery', 'screen-off', 'do-not-disturb', 'ringer', 'power-saver', 'airplane', 'theme', 'alarm', 'todo', 'reminder'];
// As Kolahal's EventTable: the events that came in SINCE.events, and the `@uses` item without which one that tells about your data runs nothing.
export const EVENTS_NEW = EVENTS.slice(EVENTS.indexOf('battery'));
export const EVENTS_NEW_USES = { todo: 'todos', reminder: 'reminders' };
// As Kolahal's ScriptCheck.DIRECTIVES: every `@` line a script's header may have, in its order.
export const DIRECTIVES = ['command', 'desc', 'usage', 'on', 'uses', 'secret', 'option', 'title', 'author', 'version', 'tags', 'every', 'at', 'notify', 'requires', 'widget', 'page', 'shaders', 'web', 'modules', 'data', 'setup', 'share', 'gives', 'icon', 'connects', 'service', 'terms', 'content'];
// As Kolahal's ScriptCheck.SCREEN_REFUSES: a script with a screen of its own runs only when you start it.
export const SCREEN_REFUSES = ['every', 'at', 'on', 'widget', 'share'];
// As Kolahal's ScriptMeta.SHARES: what an @share line may take from another app's share menu.
export const SHARES = ['text', 'link', 'image'];
// As Kolahal's ScriptMeta.PACKAGE: an app's package name after `@on notification`.
const PACKAGE = /^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$/;
// As Kolahal's ScriptCheck.NEEDS: calls Kolahal stops unless the script declares them with `@uses`.
export const NEEDS = [
  // The calls that go online, and the fields that hold a link or a picture (`{ url = link }`).
  ['internet', /(?<![.\w])(http\s*\.\s*(get|request|cached)|rss\s*\.\s*(fetch|fresh)|web\s*\.\s*open|fmt\s*\.\s*link)\b|(?<=[{,]\s{0,60})(url|image)\b(?=\s*(:|=(?![=>])))/],
  ['notifications', /(?<![.\w])notifications\s*\.\s*recent\b/],
  ['clipboard', /(?<![.\w])clipboard\s*\.\s*\w+/],
  ['apps', /(?<![.\w])apps\s*\.\s*list\b/],
  ['commands', /(?<![.\w])launcher\s*\.\s*run\b/],
  ['dnd', /(?<![.\w])device\s*\.\s*(dnd|setDnd)\b/],
  ['work', /(?<![.\w])device\s*\.\s*(work|setWork)\b/],
  ['todos', /(?<![.\w])todos\s*\.\s*(list|setDone)\b/],
  ['notes', /(?<![.\w])notes\s*\.\s*list\b/],
  ['reminders', /(?<![.\w])reminders\s*\.\s*list\b/],
  ['calendar', /(?<![.\w])calendar\s*\.\s*events\b/],
  ['feeds', /(?<![.\w])feeds\s*\.\s*unread\b/],
  ['usage', /(?<![.\w])usage\s*\.\s*(today|days|data|summary|unused)\b/],
  ['tty', /(?<![.\w])tty\s*\.\s*screen\b/],
  ['effects', /(?<![.\w])shader\s*\.\s*play\b/],
  ['termux', /(?<![.\w])termux\s*\.\s*run\b/],
  ['backup', /(?<![.\w])backup\s*\.\s*(text|zip|files)\b/],
  ['schedule', /(?<![.\w])schedule\s*\.\s*(at|list|cancel)\b/],
  ['files', /(?<![.\w])files\s*\.\s*(list|read|write|delete)\b/],
  ['wallpaper', /(?<![.\w])wallpaper\s*\.\s*set\b/],
  ['add', /(?<![.\w])(todos|notes|reminders)\s*\.\s*add\b/],
];
// The most seconds a sleep takes, and a call of it with a plain number, the only one that can be told from the code to be
// too long: `sleep(300)` is from before Kolahal 1.25.0, when it took milliseconds.
const SLEEP_MAX = 5;
const SLEEP_CALL = /(?<![.:\w$])sleep\s*\(\s*((?:\d[\d_]*(?:\.\d*)?|\.\d+)(?:[eE][+-]?\d+)?)\s*\)/g;
const OWN_SLEEP = /\b(?:local|let|const|var|function)\s+sleep\b/;
// As Kolahal's ScriptAccess.label: what the access switches are called, and on its page `header`, a status line's, and
// `notify`, for a script that posts notifications.
export const ACCESS_LABELS = {
  internet: 'Internet', header: 'Pinned at the top', notify: 'Post notifications', notifications: 'Your notifications', apps: 'Your app list', clipboard: 'Clipboard',
  commands: 'Run commands', dnd: 'Do Not Disturb', work: 'Work profile', todos: 'Your todos', notes: 'Your notes',
  reminders: 'Your reminders', calendar: 'Your calendar', feeds: 'Your feeds', usage: 'Your app usage',
  tty: 'Full screen', effects: 'Effects', termux: 'Run commands in Termux', backup: 'Your full backup',
  schedule: 'Choose when it runs', files: 'A folder for its files', wallpaper: 'Change your wallpaper', add: 'Add todos, notes and reminders',
};
// As Kolahal's ScriptAccess.PRIVATE: what an access lets a script read about you, in its order. With the internet it can
// send that away, and Kolahal warns of the two together ([privateWarning]).
export const PRIVATE = {
  notifications: 'notifications', clipboard: 'clipboard', apps: 'app list', work: 'work profile status', todos: 'todos',
  notes: 'notes', reminders: 'reminders', calendar: 'calendar', feeds: 'feeds', usage: 'app usage', termux: 'Termux files',
  backup: 'full backup', files: 'files in its folder',
};
// As Kolahal's WidgetKind.forWidgets, in its order, and WidgetSize. A page has the kinds web and contents too, which no widget has.
export const WIDGET_KINDS = ['stat', 'text', 'list', 'progress', 'chart', 'countdown', 'buttons', 'toggles', 'clock', 'agenda', 'image', 'versus', 'sky',
  'tiles', 'columns', 'table', 'code', 'terminal', 'choice', 'counter', 'share', 'trip', 'deck', 'shader'];
export const WIDGET_SIZES = ['1x1', '2x1', '2x2', '4x1', '4x2', '4x4'];
// As Kolahal's WidgetKind.size: the size a kind gets when its `@widget` line names none.
export const WIDGET_SIZE_OF = {
  stat: '2x1', text: '2x2', list: '4x2', progress: '2x1', chart: '2x2', countdown: '2x1', buttons: '4x1',
  toggles: '4x1', clock: '2x1', agenda: '4x2', image: '2x2', versus: '4x1', sky: '2x2',
  tiles: '4x2', columns: '4x2', table: '4x2', code: '2x2', terminal: '4x2', choice: '4x1', counter: '2x2', share: '4x2', trip: '4x2',
  deck: '4x1', shader: '4x4',
};
// As Kolahal's WidgetKind.sizes: the sizes each kind is made for. Kolahal takes any of WIDGET_SIZES on the
// line, so another one is a warning, not an error.
export const WIDGET_SIZES_OF = {
  stat: ['1x1', '2x1', '2x2', '4x1'],
  text: ['2x1', '2x2', '4x1', '4x2'],
  list: ['2x2', '4x2', '4x4'],
  progress: ['1x1', '2x1', '2x2', '4x1', '4x2'],
  chart: ['2x1', '2x2', '4x2'],
  countdown: ['1x1', '2x1', '2x2'],
  buttons: ['2x1', '2x2', '4x1', '4x2'],
  toggles: ['2x1', '2x2', '4x1'],
  clock: ['2x1', '2x2', '4x1'],
  agenda: ['2x2', '4x2', '4x4'],
  image: ['2x1', '2x2', '4x2', '4x4'],
  versus: ['2x1', '2x2', '4x1', '4x2'],
  sky: ['2x1', '2x2'],
  tiles: ['2x2', '4x1', '4x2', '4x4'],
  columns: ['2x2', '4x1', '4x2', '4x4'],
  table: ['4x2', '2x2', '4x4'],
  code: ['2x2', '4x1', '4x2'],
  terminal: ['2x2', '4x1', '4x2', '4x4'],
  choice: ['2x1', '2x2', '4x1'],
  counter: ['2x1', '2x2', '4x1'],
  share: ['2x2', '4x1', '4x2', '4x4'],
  trip: ['2x2', '4x1', '4x2'],
  deck: ['2x2', '4x1', '4x2'],
  shader: ['2x2', '4x2', '4x4'],
};
// As Kolahal's ShaderValues: a value's name on a `@gives` line, and how many a script may give.
const GIVES_NAME = /^[a-z][a-z0-9_-]{0,19}$/;
const GIVES_MAX = 8;
// As Kolahal's PluginPack: the shaders a plugin brings, in its folder's shaders/ and named on its `@shaders` line, and its
// web files, in web/ and on its `@web` line. At most so many shaders, and so many bytes together; a shader alone has
// MAX_BYTES. Its web files have no limit in number: their sizes only keep a damaged list from filling the phone. Kolahal
// before SINCE.webMore takes fewer and smaller ones (WEB_OLD), and doesn't install a plugin with more.
const PACK_NAME = /^[a-z0-9][a-z0-9-]{0,39}$/;
const WEB_NAME = /^[a-z0-9][a-z0-9-]{0,39}\.(html|css|js|svg)$/;
export const PACK_MAX = 8;
export const PACK_BYTES = 256 * 1024;
export const WEB_FILE_BYTES = 1024 * 1024;
export const WEB_BYTES = 16 * 1024 * 1024;
const WEB_OLD = { files: 12, fileBytes: 64 * 1024, bytes: 256 * 1024 };
// Its modules, in modules/ and on its `@modules` line: each as large as a script, and PACK_BYTES together. A module's name
// is a shader's (PACK_NAME), without the ending.
export const MODULES_MAX = 8;
// As Kolahal's PluginDataFiles: a plugin's data files, in its folder's data/ and on its `@data` line. Its setup downloads them.
const DATA_NAME = /^[a-z0-9][a-z0-9-]{0,39}\.(json|jsonl)$/;
export const DATA_FILES_MAX = 20;
export const DATA_FILE_BYTES = 64 * 1024 * 1024;
export const DATA_BYTES = 256 * 1024 * 1024;
// As Kolahal's WidgetIcons.isName, in shape only: an icon's name is lower-case letters, digits and _, perhaps with
// .fill, at most 48 characters with it (MaterialSymbols.MAX_NAME). Whether the font has the name isn't checked:
// its 4,000 names stay in the app, so `@icon sunn` passes here and Kolahal's editor points it out.
const ICON_NAME = /^(?=.{1,48}$)[a-z0-9_]+(\.fill)?$/;
// As Kolahal's CommandParsing.MAX_INTERVAL_MIN: a week.
const MAX_INTERVAL = 7 * 24 * 60;

// ---- what the library asks for ------------------------------------------------------------------------

export const NAME = /^[a-z0-9_-]{1,40}$/;
// As Kolahal 1.25.0's CommandCatalog.RESERVED_NAMES: the built-in commands and their other names. Kolahal
// doesn't install a script of one of these names. t (Termux) isn't one: it is a command only once it is
// turned on, and until then a plugin may have the name. Each version branch has the list of its Kolahal.
export const RESERVED = [
  '=', '?', 'activity', 'agenda', 'alarm', 'alarms', 'alias', 'allow', 'api', 'apps', 'backup', 'bluetooth',
  'brightness', 'bt', 'cal', 'call', 'calls', 'clear', 'cls', 'config', 'contact', 'contacts', 'crashes',
  'data', 'date', 'decode', 'dial', 'dnd', 'echo', 'edit', 'fastfetch', 'fav', 'favs', 'feed', 'feeds', 'fetch',
  'follow', 'font', 'fresh', 'g', 'gui', 'help', 'hide', 'history', 'home', 'info', 'installs', 'js', 'launch', 'lock', 'log',
  'ls', 'lua', 'map', 'maps', 'media', 'mp', 'mute', 'neofetch', 'next', 'nfc', 'note', 'notes',
  'notifications', 'notifs', 'open', 'pin', 'pins', 'play', 'plugin', 'plugins', 'prefs', 'prev', 'private',
  'reboot', 'remind', 'reminders', 'rename', 'restart', 'ring', 'rotate', 'rss', 'scramble', 'screen-timeout',
  'screentime', 'script', 'scripts', 'search', 'set', 'settings', 'setup', 'shade', 'shader', 'shaders', 'shortcuts',
  'skill.md', 'sms', 'status', 'stopwatch', 'storage', 'store', 'system', 'text', 'theme', 'time',
  'timer', 'todo', 'toggles', 'top', 'torch', 'tour', 'tts', 'tty', 'unalias', 'unfav', 'unfollow', 'unhide', 'uninstall',
  'unlocks', 'unmute', 'unpin', 'update', 'updates', 'url', 'usage', 'vol', 'volume', 'wallpaper', 'web', 'when', 'widget',
  'widgets', 'wifi', 'wiki', 'work', 'youtube', 'yt',
];
const VERSION = /^\d+(\.\d+){0,2}$/;
export const MAX_BYTES = 64 * 1024;
const MAX_LINE = 300; // longer lines are usually minified code, which nobody can review
const REQUIRED = ['title', 'desc', 'author', 'version'];
// As Kolahal's ScriptMeta.secrets: `@secret NAME site[,site] description`.
const SECRET_NAME = /^[A-Za-z][A-Za-z0-9_]{0,39}$/;
const HOST = /^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$/;
// As Kolahal's ScriptMeta.setsStatus, postsNotifications and hasPage, looked for in [namesIn]: they decide which switches
// Kolahal shows, never what a script may do. That comes from its header lines alone.
export const STATUS = /(?<![.:\w])(?:status\b(?!\s*(?::|=(?!=)))|(?<![{,]\s{0,60})status\s*:)/;
export const STATUS_CALL = /(?<![.:\w])(?<!function\s{1,9})status\s*\(/;
// A variable or a parameter of the script's own that has the name.
export const OWN_STATUS = /(?<![.:\w])(?:(?:local|const|let|var)\s+(?:[\w$]+\s*,\s*)*status\b|(?:const|let|var)\s*\{[^{}]*\bstatus\b[^{}]*\}|function\b[^()]*\((?:[^()]*,)?\s*status\s*[,)]|status\s*=>)|\((?:[^()]*,)?\s*status\s*(?:,[^()]*)?\)\s*=>/;
export const NOTIFY = /(?<![.:\w@])notify\b/;
export const PAGE_CALL = /(?<![.:\w])page\.show\b/;
const SHARE_LINE = new RegExp(`${LINE_START}(--|//)\\s*@share\\b(.*)$`, 'gm');
// As Kolahal's ScriptMeta.connects (0.5.36): `@connects api.example.com *.example.com`, or `*` alone for any
// address. A host has no scheme, path or port.
const CONNECTS_HOST = new RegExp(`^(\\*\\.)?${HOST.source.slice(1, -1)}$`);
// As Kolahal's ScriptMeta.isHostPattern, what its editor takes in a `@connects` line: `*`, or a host with or
// without `*.` in front, which may be one word (localhost). The library asks for a dot too (CONNECTS_HOST).
const isHostPattern = (w) => w === '*' || /^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)*$/.test(w.replace(/^\*\./, ''));
// As Kolahal's ScriptMeta.isTermsAddress: an https address with a host.
const isTermsAddress = (s) => {
  try {
    const u = new URL(s);
    return u.protocol === 'https:' && u.hostname !== '';
  } catch {
    return false;
  }
};
// As Kolahal's ScriptCheck.ONLY_ONE: the lines of which only the first counts.
const ONLY_ONE = ['service', 'terms', 'content'];
// As Kolahal's ScriptMeta.content: what a service's answers are; data when there is no @content line.
export const CONTENT = ['ai', 'people', 'data'];
// AI services' API hosts: a script that reaches one says `@content ai`.
export const AI_HOSTS = [
  'api.anthropic.com', 'api.openai.com', 'generativelanguage.googleapis.com', 'api.mistral.ai', 'api.groq.com',
  'openrouter.ai', 'api.deepseek.com', 'api.x.ai', 'api.cohere.com', 'api.perplexity.ai', 'api.together.xyz',
];
// Kolahal's own website, and the domains kept for examples: no outside service.
const OWN_HOSTS = ['mtwabpin.github.io', 'example.com', 'example.org', 'example.net'];
// As Kolahal's ScriptMeta.options: `@option name default description`, read as options.name.
const OPTION_NAME = /^[A-Za-z][A-Za-z0-9_]{0,31}$/;
// As Kolahal's OptionField: `[number 0..20 kg]`, `[date today..]`, `[time]` or `[app]` before an option's description
// says what it takes ([optionField]). An older Kolahal shows the brackets as part of the description, so a shared
// plugin with them needs SINCE.optionKinds: an older Kolahal then keeps the version it has.
const FIELD = /^\[(number|date|time|app)(?:[ \t]+([^\]]*))?\][ \t]*(.*)$/;
const FIELD_OPEN = /^\[(number|date|time|app)(?=[ \t]|$)/;
const FIELD_AS_DEFAULT = /^\[(number|date|time|app)\]?$/;
const FIELD_NUMBER = /^-?\d{1,9}(?:\.\d+)?$/;
const FIELD_NUMBERS = /^(-?\d{1,9}(?:\.\d+)?)?\.\.(-?\d{1,9}(?:\.\d+)?)?$/;
const FIELD_DAYS = /^(today|\d{4}-\d{2}-\d{2})?\.\.(today|\d{4}-\d{2}-\d{2})?$/;
const FIELD_TIME = /^([01]\d|2[0-3]):[0-5]\d$/;
const FIELD_UNIT = /^[^\d.+-]\S*$/;
const UNIT_MAX = 8;
const DECIMALS_MAX = 6;
// The Kolahal each feature came in: an older one stops the script with an error, or reads the line wrong.
const SINCE = {
  secrets: '0.4.0', // @secret, secrets.get
  styles: '0.4.1', // fmt.*, md.*, logs()
  device: '0.4.4', // @uses dnd and work
  options: '0.4.7', // @option, options.*
  screen: '0.5.17', // @uses effects, @gives, and widgets' versus and sky (below); this was also @uses screen
  tty: '0.5.29', // @uses tty (called screen before 0.5.29, which no longer knows that name)
  notifyApps: '0.5.18', // @on notification com.example.chat: an older one runs it for every app's
  webOpen: '0.5.20', // web.open
  requestTimeout: '0.5.23', // http.request's timeout: an older Kolahal stops a request after 30 s
  widgetFields: '0.5.22', // the widget fields of WIDGET_FIELDS_NEW
  versusFields: '0.5.23', // the versus fields of VERSUS_FIELDS_NEW
  chartFields: '0.5.28', // the chart fields of CHART_FIELDS_NEW
  listFields: '0.5.28', // the list fields of LIST_FIELDS_NEW
  unlockLimit: '0.5.28', // device.unlockLimit
  forms: '0.5.33', // form.error, and a form, a menu or a card's button in a widget or a log line's actions
  termux: '1.9.0', // @uses termux, termux.run
  linkButtons: '1.10.0', // a line's button with style link: an older Kolahal stops at that log with "no field 'style'"
  pages: '0.5.38', // page.show, page.log, fmt's time words, a tap's page "plugin", CHART_FIELDS_PAGES, LIST_FIELDS_PAGES
  listEmptyDetail: '1.11.0', // a list's emptyDetail, LIST_FIELDS_EMPTY_DETAIL: an older Kolahal refuses the field
  backup: '1.12.0', // @uses backup, backup.text
  schedule: '1.12.0', // @uses schedule, schedule.at, schedule.list, schedule.cancel
  files: '1.13.0', // @uses files, files.list, files.read, files.write, files.delete
  wallpaper: '1.13.0', // @uses wallpaper, wallpaper.set
  wallpaperHome: '1.15.0', // wallpaper.set's home: an older Kolahal stops at it with "no option home"
  add: '1.14.0', // @uses add, todos.add, notes.add, reminders.add
  share: '1.14.0', // @share: an older Kolahal has no such line
  notifyActions: '1.14.0', // notify's actions: an older Kolahal shows the notification without its buttons
  db: '1.13.0', // db.query, db.exec, db.batch, db.transaction, db.size, db.export
  zip: '1.13.0', // backup.zip, backup.files, files.zip
  base64: '1.13.0', // http.base64
  requestFiles: '1.13.0', // http.request's save and file: an older Kolahal leaves them out
  pack: '1.15.0', // @shaders, @web, shader.redraw, shader.picture, and a card of kind shader or web
  mono: '1.15.0', // fmt.mono
  vpn: '1.15.0', // device.vpn, @on vpn
  pager: '1.15.0', // a page's pager
  main: '1.24.0', // a page button's main
  webMore: '1.28.0', // more or larger web files than WEB_OLD: an older Kolahal doesn't install the plugin
  contents: '1.28.0', // a page's card of kind contents: an older Kolahal refuses the page with "no kind 'contents'"
  back: '1.28.0', // a page's back, run as Back leads to it: an older Kolahal refuses the page with "no field 'back'"
  pictureText: '1.26.0', // shader.picture's text and tall: an older Kolahal stops at it with "no field 'text'"
  requestAuth: '1.12.0', // http.request's auth: an older Kolahal sends the request without it
  events: '1.17.0', // @on battery and the others of EVENTS_NEW: an older Kolahal doesn't know them, and never runs the plugin on them
  modules: '1.17.0', // @modules, require: an older Kolahal runs the main file without them, and stops at require
  optionKinds: '1.18.0', // an option's [number], [date], [time] or [app]: an older Kolahal shows the brackets in its description
  chartHighlight: '1.17.0', // a chart's highlight, CHART_HIGHLIGHT: an older Kolahal refuses the field
  widgetKinds: '1.12.0', // the widget kinds of KINDS_NEW, and a countdown's since
  setup: '1.28.0', // @data, @setup, db.load, db.read, setup.step: an older Kolahal has none of them
};
// Widgets of Kolahal 0.5.17: the versus and sky kinds, a progress widget's gauge, rings and stages, and a
// stat's scene, each found in the code with its kind or field. A stat's `points` and a ring's `unit` and
// `moving` are 0.5.17's too, but their names are also older fields' (a chart's points), so they aren't looked for.
const NOT_DECLARED = '(?<!\\b(?:local|const|let|var)\\s{1,60})(?<![.\\w$])["\']?';
const WIDGETS_NEW = [
  [new RegExp(`${NOT_DECLARED}kind["']?\\s*[:=]\\s*["'\`]\\s*versus\\s*["'\`]`, 'i'), 'a versus widget'],
  [new RegExp(`${NOT_DECLARED}kind["']?\\s*[:=]\\s*["'\`]\\s*sky\\s*["'\`]`, 'i'), 'a sky widget'],
  [new RegExp(`${NOT_DECLARED}style["']?\\s*[:=]\\s*["'\`]\\s*(gauge|rings)\\s*["'\`]`, 'i'), 'a progress widget\'s gauge or rings'],
  [new RegExp(`${NOT_DECLARED}stages["']?\\s*[:=](?!=)`), 'a progress widget\'s stages'],
  [new RegExp(`${NOT_DECLARED}scene["']?\\s*[:=](?!=)`), 'a stat\'s scene'],
];
// The widget kinds of Kolahal 1.12.0. An older one refuses their names. A table was a card of
// a plugin's page before, and still is one there, so only an `@widget` line that names it needs the newer Kolahal.
const KINDS_NEW = ['tiles', 'columns', 'table', 'code', 'terminal', 'choice', 'counter', 'share', 'trip', 'deck'];
const KINDS_OLD = WIDGET_KINDS.filter((k) => !KINDS_NEW.includes(k) && k !== 'shader');
// The same kinds named in the code, on a widget or a page's card. A form's field can be of kind "choice" too
// (Kolahal 0.5.33), so that one counts only on the `@widget` line, as a table does.
const KIND_NAMED = new RegExp(`${NOT_DECLARED}kind["']?\\s*[:=]\\s*["'\`]\\s*(${KINDS_NEW.filter((k) => !['table', 'choice'].includes(k)).join('|')})\\s*["'\`]`, 'gi');
// A countdown's since, the moment it counts up from: Kolahal 1.12.0 too. An older one refuses it: "a countdown
// widget has no field 'since'". It is looked for in a script whose @widget line names countdown, as it is a common word.
const COUNTS_UP = new RegExp(`${NOT_DECLARED}since["']?\\s*[:=](?!=)`);
// A table's mark and strong, 1.12.0's too, on a page as on a widget. They are looked for only between
// the braces of a table card itself, as `mark` is also a versus side's field and a common name for a variable.
const TABLE_NAMED = new RegExp(`${NOT_DECLARED}kind["']?\\s*[:=]\\s*["'\`]\\s*table\\s*["'\`]`, 'gi');
const TABLE_MARK = new RegExp(`${NOT_DECLARED}mark["']?\\s*[:=](?!=)`);
const TABLE_STRONG = new RegExp(`${NOT_DECLARED}strong["']?\\s*[:=](?!=)`);
/** The fields of the object around offset [at] of [text] ([fieldsOf]'s): what is between its braces, without the strings and the objects in it. */
function fieldsAround(text, at) {
  let from = at;
  for (let depth = 0; from > 0 && at - from < CALL_MAX; from--) {
    const c = text[from - 1];
    if (c === '}') depth++;
    else if (c === '{' && depth-- === 0) break;
  }
  let out = '';
  for (let i = from, depth = 0; i < text.length && i - from < CALL_MAX; i++) {
    if (text[i] === '{') depth++;
    else if (text[i] === '}' && depth-- === 0) break;
    else if (depth === 0) out += text[i];
  }
  return out.replace(/"[^"\n]*"|'[^'\n]*'/g, (s) => ' '.repeat(s.length));
}
// Widgets of Kolahal 0.5.22: a footer on every kind, a badge on every kind but buttons and toggles (a versus
// card had one before), a stat's target, a progress widget's details and a versus side's detail, each found in
// the code with its field, in a script whose @widget line names a kind that takes it, as their names are also
// common words (counter's target) or older fields' (a list row's detail). A button's and a toggle's `value` are
// 0.5.22's too, but the name is also older fields' (a stat's value), so they aren't looked for.
const WIDGET_FIELDS_NEW = [
  [new RegExp(`${NOT_DECLARED}footer["']?\\s*[:=](?!=)`), 'a footer', KINDS_OLD],
  [new RegExp(`${NOT_DECLARED}badge["']?\\s*[:=](?!=)`), 'a badge', KINDS_OLD.filter((k) => !['buttons', 'toggles', 'versus'].includes(k))],
  [new RegExp(`${NOT_DECLARED}target["']?\\s*[:=](?!=)`), 'a stat\'s target', ['stat']],
  [new RegExp(`${NOT_DECLARED}details["']?\\s*[:=](?!=)`), 'a progress widget\'s details', ['progress']],
  [new RegExp(`${NOT_DECLARED}detail["']?\\s*[:=](?!=)`), 'a versus side\'s detail', ['versus']],
];
// Widgets of Kolahal 0.5.23: a versus side's clock and lines, each found in the code with its field, in a script
// whose @widget line names versus. A side's own `score` is 0.5.23's too, but the name is also the card's score's,
// so it isn't looked for.
const VERSUS_FIELDS_NEW = [
  [new RegExp(`${NOT_DECLARED}clock["']?\\s*[:=](?!=)`), 'a versus side\'s clock', ['versus']],
  [new RegExp(`${NOT_DECLARED}lines["']?\\s*[:=](?!=)`), 'a versus side\'s lines', ['versus']],
];
// Widgets of Kolahal 0.5.28: a chart's marks (up to 3 `{ at, label }`, `at` from 1, label 12), goal (`{ value,
// label }`, label 16) and series (2 or 3 `{ points, label, color }` in place of points, label 16 and needed), each
// found in the code with its field, in a script whose @widget line names chart, as `goal` is also a common word. An
// older Kolahal refuses them: "a chart widget has no field 'goal'"; for series it says points is needed. The limits
// are Kolahal's to check when the script runs: the values are seldom written out in the code.
const CHART_FIELDS_NEW = [
  [new RegExp(`${NOT_DECLARED}marks["']?\\s*[:=](?!=)`), 'a chart\'s marks', ['chart']],
  [new RegExp(`${NOT_DECLARED}goal["']?\\s*[:=](?!=)`), 'a chart\'s goal', ['chart']],
  [new RegExp(`${NOT_DECLARED}series["']?\\s*[:=](?!=)`), 'a chart\'s series', ['chart']],
];
// Widgets of Kolahal 0.5.28 too: a list row's image (an https link to a small picture at its start) and the
// list's avatars (true: the pictures are round), each found in the code with its field, in a script whose
// @widget line names list, as `image` is also an image card's field and a log line's. An older Kolahal refuses
// them: "item 1 of items: no field 'image'". Whether the link is https is Kolahal's to check when the script
// runs: it is seldom written out in the code.
const LIST_FIELDS_NEW = [
  [new RegExp(`${NOT_DECLARED}image["']?\\s*[:=](?!=)`), 'a list row\'s image', ['list']],
  [new RegExp(`${NOT_DECLARED}avatars["']?\\s*[:=](?!=)`), 'a list\'s avatars', ['list']],
];
// Plugin pages, Kolahal 0.5.38: page.show, and a tap that opens the plugin's page (`page = "plugin"`). An older
// Kolahal has no `page`, so the run stops with an error, and it refuses the tap: "page must be 'log'".
const PAGE_SHOW = /(?<![.\w])page\s*\.\s*show\b/;
const TAP_PAGE = new RegExp(`${NOT_DECLARED}page["']?\\s*[:=]\\s*["'\`]\\s*plugin\\s*["'\`]`);
// A page's pager, Kolahal 1.15.0: how its previous and next show. An older Kolahal refuses the page: "no field
// 'pager'". Kolahal takes the word in any case, with spaces around it. `p.pager = …` counts too.
const PAGE_PAGER = /(?<!\b(?:local|const|let|var)\s{1,60})(?<![\w$])["']?pager["']?\s*[:=](?!=)(?:\s*["'`]([^"'`\n]*)["'`])?/g;
const PAGERS = ['arrows', 'names'];
// A page button's main, Kolahal 1.24.0: the wide one. An older Kolahal refuses the page: "no field 'main'".
const BUTTON_MAIN = new RegExp(`${NOT_DECLARED}main["']?\\s*[:=](?!=)\\s*true\\b`);
// A page's back, Kolahal 1.28.0: its run as Back leads to the page. An older Kolahal refuses the page: "no field 'back'".
const PAGE_BACK = new RegExp(`${NOT_DECLARED}back["']?\\s*[:=](?!=)\\s*\\{`);
// Kolahal 0.5.38 too: page.log, and the time words fmt.clock, fmt.day, fmt.ago and fmt.duration. An older Kolahal
// has none of them, so the run stops with an error, in a plugin without a page too.
const PAGE_LOG = /(?<![.\w])page\s*\.\s*log\b/;
const TIME_WORDS = /(?<![.\w])fmt\s*\.\s*(clock|day|ago|duration)\b/;
// Widgets of Kolahal 0.5.38 too: a chart's zones (as a gauge's, for dots and bars), last (the day of the last
// dot), texts (each point's value in words) and empty (the words in the plot's place), each found in the code
// with its field, in a script whose @widget line names chart, as a gauge and a clock have zones of their own, a
// list and an agenda have empty, and `last` is a common word. An older Kolahal refuses them: "a chart widget has
// no field 'zones'".
const CHART_FIELDS_PAGES = [
  [new RegExp(`${NOT_DECLARED}zones["']?\\s*[:=](?!=)`), 'a chart\'s zones', ['chart']],
  [new RegExp(`${NOT_DECLARED}last["']?\\s*[:=](?!=)`), 'a chart\'s last', ['chart']],
  [new RegExp(`${NOT_DECLARED}texts["']?\\s*[:=](?!=)`), 'a chart\'s texts', ['chart']],
  [new RegExp(`${NOT_DECLARED}empty["']?\\s*[:=](?!=)`), 'a chart\'s empty', ['chart']],
];
// Lists of Kolahal 0.5.38: a row's app (a package name, for that app's icon), found in the code with its field in
// a script whose @widget line names list, as `app` is also a common word. An older Kolahal refuses it: "item 1 of
// items: no field 'app'". A row's app in a plugin of another kind is on a page, which needs 0.5.38 already.
const LIST_FIELDS_PAGES = [
  [new RegExp(`${NOT_DECLARED}app["']?\\s*[:=](?!=)`), 'a row\'s app', ['list']],
];
// Lists of Kolahal 1.11.0: emptyDetail, the smaller muted line under a list's empty words. An older Kolahal
// refuses it: "a list widget has no field 'emptyDetail'". It is found in the code with its field. A plugin's
// @widget line names one kind, the one its card starts as, and widget.show may send another (a stat that has
// nothing to show can send an empty list), so the name, which no other field has, is looked for in a script
// of any kind.
const LIST_FIELDS_EMPTY_DETAIL = [
  [new RegExp(`${NOT_DECLARED}emptyDetail["']?\\s*[:=](?!=)`), 'a list\'s emptyDetail', WIDGET_KINDS],
];
// Charts of Kolahal 1.17.0: highlight, false for bars whose last one doesn't stand out. An older Kolahal refuses it:
// "a chart widget has no field 'highlight'". A chart is found by its kind, on the @widget line or in the code, as a
// page has charts too; there the field is looked for between the braces of the chart's card.
const CHART_NAMED = new RegExp(`${NOT_DECLARED}kind["']?\\s*[:=]\\s*["'\`]\\s*chart\\s*["'\`]`, 'gi');
const CHART_HIGHLIGHT = new RegExp(`${NOT_DECLARED}highlight["']?\\s*[:=](?!=)`);

// ---- shaders (AGSL, Kolahal 0.5.17 and newer) -----------------------------------------------------------

// As Kolahal's ShaderCatalog: a shader's name is one word at the prompt, and none of the `shader` command's
// own words (WORDS). `template-…` is for the templates that come with Kolahal (TEMPLATES).
const SHADER_NAME = /^[a-z0-9][a-z0-9_-]{0,39}$/;
export const SHADER_WORDS = ['ls', 'use', 'on', 'off', 'set', 'reset', 'follow', 'values', 'play', 'words', 'get', 'check', 'reload', 'save', 'edit', 'rm', 'delete'];
const SHADERS_SINCE = '0.5.17';
// As Kolahal's ShaderMeta: how many numbers each type holds, and the uniforms Kolahal sets (KNOWN), with theirs.
const FLOATS = {
  float: 1, half: 1, float2: 2, half2: 2, vec2: 2, float3: 3, half3: 3, vec3: 3, float4: 4, half4: 4, vec4: 4,
};
export const SHADER_COLORS = ['bg', 'surface', 'fg', 'dim', 'accent', 'error', 'warn', 'good', 'info', 'link'];
export const UNIFORMS = {
  resolution: 2, cell: 2, grid: 2, origin: 2, time: 1, touch: 2, touchAge: 1, dark: 1, date: 4, tilt: 2,
  pressed: 1, battery: 1, charging: 1, progress: 1, wallpaper: 1, corner: 1, cutout: 4, seed: 1, turn: 2,
  ...Object.fromEntries(SHADER_COLORS.map((c) => [c, 4])),
};
const SHADER_REQUIRED = [['name', 'title'], ['description', 'desc'], ['author'], ['version'], ['license'], ['requires']];
// As Kolahal's ShaderParam: `// @param amount 0.0..2.0 = 1.0 Title [@follow value]` or `shape a|b = a Title`.
export const PARAMS_MAX = 24;
// Kolahal before 1.3.0 takes up to 8 and refuses a shader with more: one with more needs @requires 1.3.0.
const PARAMS_OLD_MAX = 8;
const PARAMS_SINCE = '1.3.0';
const PARAM_CHOICES_MAX = 8;
const PARAM_LINE = /^([A-Za-z_]\w{0,39})\s+(\S+)\s*=\s*(\S+)\s*(.*)$/;
const PARAM_FOLLOW = /(?:^|\s+)@follow\s+(\S.*?)\s*$/;
const PARAM_RANGE = /^(-?\d+(?:\.\d+)?)\.\.(-?\d+(?:\.\d+)?)$/;
const PARAM_CHOICE = /^[A-Za-z0-9][A-Za-z0-9-]{0,19}$/;
// As Kotlin's String.toFloatOrNull, for the numbers a header has.
const FLOAT = /^[-+]?(NaN|Infinity|(\d+\.?\d*|\.\d+)([eE][-+]?\d+)?[fFdD]?)$/;
const NUMBER = /^[-+]?(\d+\.?\d*|\.\d+)([eE][-+]?\d+)?$/;
// As Kolahal's ShaderValues and UsageValues: the values a parameter can follow. Kolahal's own are one word,
// or one of its usage values; a script's is `<script>.<name>`, from the script's @gives line.
const USAGE_VALUES = [
  'unlocks', 'unlocks.usual', ...[1, 2, 3, 4, 5, 6, 7].map((d) => `unlocks.d${d}`),
  'screen', 'screen.usual', ...[1, 2, 3, 4, 5, 6, 7].map((d) => `screen.d${d}`),
  ...[1, 2, 3, 4, 5, 6, 7, 8].map((h) => `screen.h${h}`), 'away',
];
const OWN_VALUES = ['battery', 'charging', 'day', 'night', 'todos', ...USAGE_VALUES];
const VALUE_GROUPS = ['unlocks', 'screen', 'todos'];
const VALUE_ID = /[a-z0-9_][a-z0-9_-]*\.[a-z][a-z0-9_-]*|[a-z][a-z0-9_]*/g;
// As Kolahal's ShaderClock.FPS, MAX_FPS and IDLE_MS, and ShaderMeta.MIN_SETTLES and MAX_STILL.
const FPS = 30;
const FPS_MAX = 120;
const SETTLES = [0.5, 60];
const STILL_MAX = 120;
// As Kolahal's ShaderMeta.Image: `// @image photo Photo`, a photo the person picks, drawn through `uniform shader photo;`
// with its size in `uniform float2 photoSize;`. One per shader; Kolahal reads it since 1.4.0. Optional: without one
// the shader draws in the theme's colors, and a card draws it as a scene. A last word `required`
// (`// @image photo Photo required`, ShaderMeta.REQUIRED) says it means little without one; it isn't part of the label.
const IMAGE_LINE = /^([A-Za-z_]\w*)(?:\s+(.*))?$/;
const IMAGE_REQUIRED = /(?:^|\s)required$/i;
const IMAGE_SINCE = '1.4.0';
// As Kolahal's ShaderTurn: `uniform float2 turn;`, how far a finger turned the shader over the whole screen. An older Kolahal
// doesn't set it: it stays 0, 0, so the shader is drawn, and a finger doesn't turn it.
const TURN_SINCE = '1.27.0';
// As Kolahal's ShaderMeta: `// @data electrons 8`, numbers a plugin gives a shader, read as `uniform float electrons[8];`.
const DATA_LINE = /^([A-Za-z_]\w{0,39})\s+(\d{1,4})$/;
const DATA_MAX = 4;
const DATA_NUMBERS_MAX = 64;

// ---- code, comments and strings -------------------------------------------------------------------------

// As Kolahal's CodeText, part for part: a plugin's code told from its comments and strings, as Lua 5.4 and QuickJS
// read it. Change the two together: Kolahal's tests run both over one file of cases.

/** The spaces of Kotlin's isWhitespace: a byte order mark isn't one. */
const isSpace = (c) => /[\s\x1c-\x1f]/.test(c) && c !== '\uFEFF';
/** JavaScript's line ends: more than Lua's. */
const endsLine = (c) => c === '\n' || c === '\r' || c === '\u2028' || c === '\u2029';
const isWordChar = (c) => c !== undefined && (/[\p{L}\p{Nd}_$]/u.test(c) || (c >= '\x80' && !isSpace(c) && c !== '\uFEFF'));
/** The words that a `( … )` and then a statement follow: a `/` there starts a regular expression. */
const HEADS = new Set(['if', 'while', 'for', 'with']);
/** The words that a value follows: a `/` there starts a regular expression. */
const BEFORE_VALUE = new Set(['return', 'typeof', 'case', 'in', 'delete', 'void', 'throw', 'new', 'do', 'else', 'instanceof']);
/** Words that are a name in one place and part of the language in another, or that no `/` follows. */
const EITHER = new Set([...HEADS, 'await', 'yield', 'of', 'let', 'break', 'continue', 'debugger', 'default', 'extends', 'class',
  'function', 'import', 'export', 'enum', 'var', 'const', 'switch', 'catch', 'finally', 'try']);

/**
 * The language of a plugin's text by the comment it starts with, or null: what decides how it is read ([namesIn]).
 * [languageOf] guesses more, for the page's own choice of a language.
 */
export function commentLang(code) {
  let i = 0;
  while (i < code.length && isSpace(code[i])) i++;
  return code.startsWith('--', i) ? 'lua' : code.startsWith('//', i) || code.startsWith('/*', i) ? 'js' : null;
}

/**
 * Calls [found] with each part of [code] that isn't code, in order: "comment", "string" or "regex", its start and its
 * end. Code is never taken for one: where it isn't sure, it stops, and all that follows counts as code. With [guess]
 * it goes on instead: a quoted string that no quote closes ends with its line, anything else runs to the end.
 */
export function scanCode(code, lang, guess, found) {
  if (lang === 'lua') scanLua(code, guess, found); else scanJs(code, guess, found);
}

function scanLua(code, guess, found) {
  const n = code.length;
  // The level of the long bracket at [at] (`[[` is 0, `[==[` is 2), or -1 when there is none.
  const level = (at) => {
    if (code[at] !== '[') return -1;
    let k = at + 1;
    while (code[k] === '=') k++;
    return code[k] === '[' ? k - at - 1 : -1;
  };
  const longEnd = (at, l) => { const k = code.indexOf(`]${'='.repeat(l)}]`, at + l + 2); return k < 0 ? -1 : k + l + 2; };
  const lineEnd = (at) => { let k = at; while (k < n && code[k] !== '\n' && code[k] !== '\r') k++; return k; };
  // `\z` skips the spaces and line breaks after it, and a line break of two characters is one, in either order.
  const quotedEnd = (start) => {
    for (let k = start + 1; k < n;) {
      const c = code[k];
      if (c === code[start]) return k + 1;
      if (c === '\n' || c === '\r') return -1;
      if (c !== '\\') { k++; continue; }
      const next = code[k + 1];
      k += 2;
      if (next === 'z') while (k < n && (code[k] === ' ' || (code[k] >= '\t' && code[k] <= '\r'))) k++;
      else if ((next === '\n' || next === '\r') && code[k] !== next && (code[k] === '\n' || code[k] === '\r')) k++;
    }
    return -1;
  };
  for (let i = 0; i < n;) {
    const c = code[i];
    const comment = c === '-' && code[i + 1] === '-';
    const quote = c === '"' || c === "'";
    const l = comment ? level(i + 2) : quote ? -1 : level(i);
    if (!comment && !quote && l < 0) { i++; continue; }
    let end = l >= 0 ? longEnd(comment ? i + 2 : i, l) : comment ? lineEnd(i) : quotedEnd(i);
    if (end < 0) {
      if (!guess) return;
      end = quote ? lineEnd(i) : n;
    }
    found(comment ? 'comment' : 'string', i, end);
    i = end;
  }
}

function scanJs(code, guess, found) {
  if (code.startsWith('#!') && !guess) return;
  const n = code.length;
  let i = 0;
  // What a `/` is after the last token: "divides", "regex", or one of the two ("unsure").
  let slash = 'regex';
  let freshLine = true; // a line break came since the last token, or nothing did
  let afterDot = false; // a word after it is a property: x.return / 2
  let head = false; // the last token is a head's word (HEADS)
  let noRegexTo = 0; // with guess: a regular expression that didn't end was before here, on this line
  const open = []; // ( [ {, i for the ( of a head, $ for a template's ${
  const take = (part, end) => { found(part, i, end); i = end; };
  const token = (s, dot = false, isHead = false) => { slash = s; afterDot = dot; head = isHead; freshLine = false; };
  // A template's text, from its first quote or from the } that ends a ${, to its last quote or the next ${.
  const template = () => {
    for (let k = i + 1; k < n;) {
      if (code[k] === '\\') k += 2;
      else if (code[k] === '`') { take('string', k + 1); token('divides'); return true; }
      else if (code[k] === '$' && code[k + 1] === '{') { take('string', k + 2); open.push('$'); token('regex'); return true; }
      else k++;
    }
    if (guess) take('string', n);
    return guess;
  };
  // Where the regular expression at i ends, with its flags, or -1 when it doesn't on its line. A / in [ … ] doesn't end it.
  const regexEnd = () => {
    let set = false;
    for (let k = i + 1; k < n && !endsLine(code[k]); k++) {
      const c = code[k];
      if (c === '\\') { if (++k >= n || endsLine(code[k])) return -1; }
      else if (c === '[') set = true;
      else if (c === ']') set = false;
      else if (c === '/' && !set) { k++; while (isWordChar(code[k])) k++; return k; }
    }
    return -1;
  };
  const digit = (c) => c >= '0' && c <= '9';
  // A number, with the dot that belongs to it: the first after decimal digits. Any other makes a property of the word
  // after it, as in 0x1.return / 2. False where the scan stops: at the dot of 017., which may be either.
  const number = () => {
    const start = i;
    while (isWordChar(code[i])) i++;
    const digits = code.slice(start, i);
    const decimal = digits.length === 1 || !/^0[^eE]/.test(digits);
    if (!afterDot && /^[\d_]+$/.test(digits) && code[i] === '.') {
      if (!decimal && !guess) return false;
      i++;
      while (isWordChar(code[i])) i++;
    }
    // 1e-3: the exponent's digits are the number's too.
    if (decimal && /[eE]/.test(code[i - 1]) && (code[i] === '+' || code[i] === '-')) {
      i++;
      while (isWordChar(code[i])) i++;
    }
    token('divides');
    return true;
  };
  while (i < n) {
    const c = code[i];
    const next = code[i + 1];
    if (endsLine(c)) { freshLine = true; i++; }
    else if (isSpace(c) || c === '\uFEFF') i++;
    else if (c === '/' && next === '/') { let e = i; while (e < n && !endsLine(code[e])) e++; take('comment', e); }
    else if (c === '/' && next === '*') {
      const k = code.indexOf('*/', i + 2);
      if (k < 0 && !guess) return;
      const end = k < 0 ? n : k + 2;
      if (/[\n\r\u2028\u2029]/.test(code.slice(i, end))) freshLine = true;
      take('comment', end);
    } else if (c === '"' || c === "'") {
      let k = i + 1;
      while (k < n && code[k] !== c && code[k] !== '\n' && code[k] !== '\r') k += code[k] !== '\\' ? 1 : code.startsWith('\r\n', k + 1) ? 3 : 2;
      const closed = k < n && code[k] === c;
      if (!closed && !guess) return;
      take('string', closed ? k + 1 : Math.min(k, n));
      token('divides');
    } else if (c === '`') { if (!template()) return; }
    else if (c === '/') {
      if (slash === 'unsure' && !guess) return;
      const end = slash === 'regex' && i >= noRegexTo ? regexEnd() : -1;
      if (slash === 'regex' && end < 0) {
        if (!guess) return;
        if (i >= noRegexTo) { noRegexTo = i; while (noRegexTo < n && !endsLine(code[noRegexTo])) noRegexTo++; }
      }
      if (end >= 0) { take('regex', end); token('divides'); } else { i++; token('regex'); }
    } else if (digit(c)) { if (!number()) return; }
    else if (isWordChar(c) || c === '#') {
      const start = i++;
      while (isWordChar(code[i])) i++;
      const word = afterDot ? '' : code.slice(start, i);
      // `for await ( … )` is a head too.
      token(BEFORE_VALUE.has(word) ? 'regex' : EITHER.has(word) ? 'unsure' : 'divides', false, HEADS.has(word) || (word === 'await' && head));
    } else {
      if (c === '(' || c === '[' || c === '{') { open.push(c === '(' && head ? 'i' : c); token('regex'); }
      else if (c === ')' || c === ']' || c === '}') {
        const from = open.pop();
        const matches = c === ')' ? from === '(' || from === 'i' : c === ']' ? from === '[' : from === '{' || from === '$';
        if (!matches && !guess) return;
        if (c === '}' && from === '$') { if (!template()) return; continue; }
        token(from === 'i' ? 'regex' : c === '}' ? 'unsure' : 'divides');
      } else if ((c === '+' || c === '-') && next === c) {
        if (!guess && c === '-' && freshLine && code[i + 2] === '>') return;
        // After a value on its line it belongs to the value: n++ / 2.
        const after = slash === 'divides' && !freshLine;
        i++;
        token(after ? 'divides' : 'unsure');
      } else if (c === '.' && next === '.') {
        while (code[i + 1] === '.') i++;
        token('regex');
      } else if (c === '.') token('regex', true);
      else if (c === '\\') {
        if (!guess) return;
        token('divides');
      } else {
        if (!guess && code.startsWith('<!--', i)) return;
        token('regex');
      }
      i++;
    }
  }
}

/** A string of one word, in the quotes of either language. */
const ONE_WORD = /^(?:(["'`])\w+\1|\[(=*)\[\s*\w+\]\2\])$/;
const ONE_WORD_MAX = 60;
/** A field's name in JSON, also where its quotes are escaped. */
const JSON_KEY = /["'](\w{1,40})\\?["']\s*:/g;
/**
 * Whether code of these [names] can run text as code. Lua's sandbox has `load` alone, and a plugin's own
 * `function load()` isn't it. QuickJS has `eval`, and `Function`, which each function's `constructor` is too.
 */
const runsText = (names, lang) => (lang === 'lua'
  ? (/\bfunction\s+load\b/.test(names) ? /\.\s*load\b|["'[]load["'\]]/ : /\bload\b/)
  : /\b(eval|Function)\b|\.\s*constructor\b|["'`]constructor["'`]|\bconstructor\s*:/).test(names);

function namesOf(code, lang) {
  const out = [];
  const comments = [];
  let from = 0;
  scanCode(code, lang, false, (part, start, end) => {
    out.push(code.slice(from, start), ' ');
    from = end;
    if (part === 'comment') comments.push([start, end]);
    if (part !== 'string') return;
    const text = code.slice(start, end);
    if (text.length <= ONE_WORD_MAX && ONE_WORD.test(text)) out.push(text);
    else if (text.includes(':')) for (const key of text.matchAll(JSON_KEY)) out.push(`{${key[1]}:`);
    out.push(' ');
  });
  out.push(code.slice(from));
  const names = out.join('');
  if (!runsText(names, lang)) return names;
  out.length = 0;
  from = 0;
  for (const [start, end] of comments) {
    out.push(code.slice(from, start), ' ');
    from = end;
  }
  return out.join('') + code.slice(from);
}

/**
 * [code] without what is only prose, to search for the names it uses, as Kolahal's CodeText.names: its comments,
 * regular expressions and strings are left out. Of a string this stays: all of it when it is one word
 * (`_G["http"]`, `{ "url": link }`), the names of its fields when it holds JSON, and all of it when the code can run
 * text (`load("return http")`). The code in a template's `${ … }` is code. When its language isn't known
 * ([commentLang]), it is read as both, and what either leaves in stays.
 */
export function namesIn(code) {
  const lang = commentLang(code);
  return lang ? namesOf(code, lang) : ['lua', 'js'].map((l) => namesOf(code, l)).join('\n');
}

/** [code] with the characters of [from] to [to] as spaces, in [out], its characters. Line breaks stay. */
const blank = (out, from, to) => { for (let k = from; k < to; k++) if (out[k] !== '\n') out[k] = ' '; };

/**
 * [code] with its comments, strings and regular expressions turned into spaces, for the editor's hints, as Kolahal's
 * CodeText.codeOnly: a note about `http.get` is not a call, and neither is "kolahal-backup.json" or "notes.txt".
 * Line breaks stay where they are, so every offset keeps its line.
 */
export function codeOnly(code, lang) {
  const out = code.split('');
  scanCode(code, lang, true, (_, start, end) => blank(out, start, end));
  return out.join('');
}

/**
 * [code] for the rules that look for a field and its value (`kind = "table"`) or a call and its first text: its
 * comments and regular expressions are spaces, and of a string that isn't a single word or name only the marks at its
 * ends stay. So a word in a log's text is no field. Every offset is kept.
 */
function fieldsOf(code, lang) {
  const out = code.split('');
  scanCode(code, lang, true, (part, start, end) => {
    if (part !== 'string') return blank(out, start, end);
    const text = code.slice(start, Math.min(end, start + 80));
    if (/^(["'`])\s*[\w-]*\s*\1$/.test(text)) return;
    const long = /^\[=*\[/.exec(text)?.[0].length;
    const closes = code.startsWith('${', end - 2) ? 2 : 1;
    blank(out, start + (long ?? 1), Math.max(start + 1, end - (long ?? closes)));
  });
  return out.join('');
}

// ---- helpers ------------------------------------------------------------------------------------------

/** The lines of [code], as Kotlin's String.lines() splits them. */
const linesOf = (code) => code.split(/\r\n|\n|\r/);
/** One `@` line: its comment mark, its name and what follows. */
const DIRECTIVE_LINE = /^\s*(--|\/\/)\s*@(\w+)\b[ \t]*(.*)$/;
const issue = (line, text, rules, level = 'error') => ({ line, text, level, rules });
/** [issues] of the module [file]. */
const inModule = (file, issues) => issues.map((x) => ({ ...x, file }));
/** Issues in the order they are shown in: the main file's first, each file's by line. */
export const byPlace = (a, b) => (a.file ?? '').localeCompare(b.file ?? '') || a.line - b.line;

/** As Kolahal's CommandParsing.editDistance: Levenshtein's. */
export function editDistance(a, b) {
  let prev = Array.from({ length: b.length + 1 }, (_, i) => i);
  for (let i = 1; i <= a.length; i++) {
    const cur = [i];
    for (let j = 1; j <= b.length; j++) {
      cur[j] = Math.min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (a[i - 1] === b[j - 1] ? 0 : 1));
    }
    prev = cur;
  }
  return prev[b.length];
}

/** As Kolahal's CommandParsing.parseInterval: minutes, 0 for off, or null. */
export function parseInterval(s) {
  const w = (s ?? '').toLowerCase();
  if (w === 'off' || w === '0' || w === 'manual') return 0;
  const m = /^(\d+)([mhd]?)$/.exec(w);
  if (!m) return null;
  const n = Number(m[1]) * ({ h: 60, d: 1440 }[m[2]] ?? 1);
  return n <= MAX_INTERVAL ? n : null;
}

/** As Kolahal's ScriptScheduler.normalizeTime: "8:00" gives "08:00"; null for anything that isn't a time. */
export function normalizeTime(raw) {
  const parts = raw.trim().split(':');
  if (parts.length !== 2 || !parts.every((p) => /^[-+]?\d{1,9}$/.test(p))) return null;
  const [h, m] = parts.map(Number);
  if (!(h >= 0 && h <= 23 && m >= 0 && m <= 59)) return null;
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`;
}

/** Whether [s] is a day of the calendar written as 2026-12-25. */
function isDay(s) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(s)) return false;
  const t = new Date(`${s}T00:00:00Z`);
  return !Number.isNaN(t.getTime()) && t.toISOString().slice(0, 10) === s;
}

/** What a value of [field] ([optionField]'s) is, after "must be", as Kolahal's OptionField.words says it: "a whole number from 0 to 20". */
export function fieldWords({ kind, min = null, max = null, decimals = 0 }) {
  if (kind === 'time') return 'a time';
  if (kind === 'app') return 'an app';
  if (kind === 'date') {
    if (min !== null && max !== null) return `a day from ${min} to ${max}`;
    return min !== null ? `a day from ${min} on` : max !== null ? `a day up to ${max}` : 'a day';
  }
  const range = min !== null && max !== null ? ` from ${min} to ${max}` : min !== null ? `, at least ${min}` : max !== null ? `, at most ${max}` : '';
  return `${decimals ? 'a number' : 'a whole number'}${range}${decimals ? `, with up to ${decimals} ${decimals === 1 ? 'decimal' : 'decimals'}` : ''}`;
}

/**
 * As Kolahal's OptionField.read: the brackets before an option's description, from its default as written ([raw]), whether that
 * is a choice, and what follows it ([rest]). Returns the field { kind, min, max, decimals, unit }, with only what it has, or null
 * for text; the description without the brackets; and what is wrong with them. Brackets that don't read well stay in it.
 */
function optionField(raw, choices, rest) {
  const wrong = (problem) => ({ field: null, desc: rest, problem });
  const early = FIELD_AS_DEFAULT.exec(raw);
  if (early) return wrong(`its default goes before [${early[1]}]`);
  const m = FIELD.exec(rest);
  if (!m) {
    const open = FIELD_OPEN.exec(rest);
    return wrong(open ? `[${open[1]} has no ] at its end` : null);
  }
  const [, kind, inside = '', desc] = m;
  if (choices) return wrong(`[${kind}] doesn't go with choices`);
  const def = raw.replace(/^"(.*)"$/, '$1');
  const words = inside.trim().split(/[ \t]+/).filter(Boolean);
  const ranged = (re) => (words[0] && words[0] !== '..' ? re.exec(words[0]) : null);
  const field = { kind };
  let fits;
  if (kind === 'number') {
    const range = ranged(FIELD_NUMBERS);
    const more = range ? words.slice(1) : words;
    const [unit] = more;
    if (more.length > 1 || (unit && !FIELD_UNIT.test(unit))) return wrong('[number] takes a range and a unit of one word, such as [number 0..20 glasses]');
    if (unit && [...unit].length > UNIT_MAX) return wrong(`its unit has at most ${UNIT_MAX} characters`);
    const [min = '', max = ''] = range?.slice(1) ?? [];
    const decimals = Math.max(...[min, max, FIELD_NUMBER.test(def) ? def : ''].map((n) => (n.split('.')[1] ?? '').length));
    if (decimals > DECIMALS_MAX) return wrong(`at most ${DECIMALS_MAX} digits after the point`);
    if (min && max && Number(min) > Number(max)) return wrong(`its range ${min}..${max} ends before it starts`);
    if (min) field.min = Number(min) || 0;
    if (max) field.max = Number(max) || 0;
    field.decimals = decimals;
    if (unit) field.unit = unit;
    fits = FIELD_NUMBER.test(def) && !(Number(def) < field.min) && !(Number(def) > field.max);
  } else if (kind === 'date') {
    const range = ranged(FIELD_DAYS);
    const [min = '', max = ''] = range?.slice(1) ?? [];
    const bad = (day) => day && day !== 'today' && !isDay(day);
    if (words.length > 1 || (words.length && !range) || bad(min) || bad(max)) {
      return wrong('[date] takes a range of days, such as [date 2026-01-01..2026-12-31] or [date today..]');
    }
    // Which of two days comes first is known when neither is "today". Written so, they sort as days do.
    const known = (day) => day && day !== 'today';
    if (known(min) && known(max) && min > max) return wrong(`its range ${min}..${max} ends before it starts`);
    if (min) field.min = min;
    if (max) field.max = max;
    fits = isDay(def) && !(known(min) && def < min) && !(known(max) && def > max);
  } else {
    if (words.length) return wrong(`[${kind}] has nothing else in its brackets`);
    fits = kind === 'time' ? FIELD_TIME.test(def) : def.trim() !== '';
  }
  if (def !== '' && !fits) {
    const such = { date: ', such as 2026-12-25', time: ', such as 07:30' }[kind] ?? '';
    return wrong(`its default must be ${fieldWords(field)}${such}, or ""`);
  }
  return { field, desc: desc.trim(), problem: null };
}

/** As Kolahal's ScriptMeta.option: what an `@option` line says, from the text after `@option`; null when it names no option. */
function optionLine(rest) {
  const m = /^(\S+)\s*("[^"]*"|\S+)?\s*(.*)$/.exec(rest.trim());
  if (!m || !OPTION_NAME.test(m[1])) return null;
  const [, name, raw = '', words] = m;
  const choices = !raw.startsWith('"') && raw.includes('|') ? [...new Set(raw.split('|').filter(Boolean))] : [];
  const { field, desc, problem } = optionField(raw, choices.length > 0, words.trim());
  return { name, default: choices[0] ?? raw.replace(/^"(.*)"$/, '$1'), choices, desc, field, problem };
}

/** As Kolahal's ScriptMeta.usesNames: the names on one `@uses` (or `@gives`) line, after it. */
const usesNames = (rest) => rest.split(/[, \t]/).map((s) => s.trim().toLowerCase()).filter(Boolean);

/** The text after the first `@<name>` line, trimmed, or null when there is none or it is empty (ScriptMeta.value). */
export function value(code, name) {
  const m = code.match(new RegExp(`${LINE_START}(--|//)\\s*@${name}\\b[ \\t]*(.*)$`, 'm'));
  return m && m[2].trim() ? m[2].trim() : null;
}
/** The text after every `@<name>` line, with the line of each. */
function every(code, name) {
  const out = [];
  linesOf(code).forEach((line, i) => {
    const m = DIRECTIVE_LINE.exec(line);
    if (m && m[2] === name) out.push({ line: i + 1, rest: m[3] });
  });
  return out;
}
const has = (code, name) => new RegExp(`${LINE_START}(--|//)\\s*@${name}\\b`, 'm').test(code);
/** The line of the first `@<name>` line, or 1. */
const lineOf = (code, name) => every(code, name)[0]?.line ?? 1;
/** The line breaks before each place: where each line of the last text asked about starts. */
let lineStarts = { text: null, at: [0] };
/** The line that [offset] of [text] is on. */
function lineAt(text, offset) {
  if (lineStarts.text !== text) {
    const at = [0];
    for (let k = text.indexOf('\n'); k >= 0; k = text.indexOf('\n', k + 1)) at.push(k + 1);
    lineStarts = { text, at };
  }
  let [low, high] = [0, lineStarts.at.length];
  while (high - low > 1) {
    const mid = (low + high) >> 1;
    if (lineStarts.at[mid] <= offset) low = mid; else high = mid;
  }
  return low + 1;
}

/** True when version a is older than b ("0.3.1" < "0.4.0"). */
export function older(a, b) {
  const x = a.split('.').map(Number);
  const y = b.split('.').map(Number);
  for (let i = 0; i < Math.max(x.length, y.length); i++) if ((x[i] ?? 0) !== (y[i] ?? 0)) return (x[i] ?? 0) < (y[i] ?? 0);
  return false;
}

/** Bytes of [code] as UTF-8. */
const sizeOf = (code) => new TextEncoder().encode(code).length;

/** Lines broken at \v, \f, U+0085, U+2028, U+2029 or a lone \r, which Kolahal (Android) breaks at too. */
function oddBreaks(code, rules) {
  const m = /[\v\f\u0085\u2028\u2029]|\r(?!\n)/.exec(code);
  if (!m) return [];
  return [issue(code.slice(0, m.index).split(/\r\n|\n|\r/).length, 'A line break the library doesn\'t take\nOnly \\n or \\r\\n: no \\v, \\f, U+0085, U+2028, U+2029 or a lone \\r', rules)];
}

/** Lines longer than MAX_LINE characters, and a file over MAX_BYTES. */
function sizes(code, bytes, rules) {
  const out = [];
  if (bytes > MAX_BYTES) out.push(issue(1, `The file is ${bytes} bytes\nThe library takes at most ${MAX_BYTES}`, rules));
  code.split('\n').forEach((line, i) => {
    if (line.length > MAX_LINE) out.push(issue(i + 1, `Line ${i + 1} is ${line.length} characters\nAt most ${MAX_LINE}, so it can be read`, rules));
  });
  return out;
}

// ---- scripts --------------------------------------------------------------------------------------------

/** The language of a script or shader: from its file's name when it has one, else from its text. */
export function languageOf(fileName, code = '') {
  const ext = /\.([A-Za-z]+)$/.exec(fileName ?? '')?.[1]?.toLowerCase();
  if (ext === 'lua') return 'lua';
  if (ext === 'js' || ext === 'mjs') return 'js';
  if (ext === 'agsl' || ext === 'sksl') return 'agsl';
  if (/\buniform\s+shader\b|\bhalf4\s+main\s*\(/.test(code)) return 'agsl';
  const marks = [...code.matchAll(new RegExp(`${LINE_START}(--|//)\\s*@\\w+`, 'gm'))].map((m) => m[1]);
  if (marks.length) return marks.filter((m) => m === '--').length >= marks.length / 2 ? 'lua' : 'js';
  if (/^[ \t]*local\s|\bend[ \t]*$|\bthen\b|~=|\.\./m.test(code)) return 'lua';
  return /\b(const|let|function|=>)\b|;[ \t]*$/m.test(code) ? 'js' : 'lua';
}

/** As Kolahal's ScriptMeta.uses: the known names of every `@uses` line, and the internet that some of them need, in USES order. */
export const usesOf = (code) => {
  const named = new Set([...code.matchAll(new RegExp(`${LINE_START}(--|//)\\s*@uses\\b(.*)$`, 'gm'))].flatMap((m) => usesNames(m[2])));
  if (NEED_INTERNET.some((u) => named.has(u))) named.add('internet');
  return USES.filter((u) => named.has(u));
};
/** The hosts on one `@connects` line, after it, in lower case: hosts compare without case. */
const hostsOf = (rest) => rest.toLowerCase().split(/[\s,]+/).filter(Boolean);
/** The hosts of every `@connects` line: several lines add up. */
const connectsOf = (code) => [...new Set(every(code, 'connects').flatMap(({ rest }) => hostsOf(rest)))];
/**
 * What Kolahal shows a switch for by the names in a script's code ([namesIn]), as its ScriptMeta.Parsed reads them. What
 * the script may do isn't here: its `@uses` line says that ([usesOf]). [modules]: the texts of its modules by name, which
 * are read as the main file is, but for the header.
 */
export function readsOf(code, modules = {}) {
  // Where the language isn't known, the word image on an @share line would count: it isn't a picture that it fetches.
  const files = [code, ...Object.values(ownModules(code, modules))].map((text) => namesIn(commentLang(text) ? text : text.replace(SHARE_LINE, '')));
  return {
    status: files.some((names) => STATUS.test(names) && (STATUS_CALL.test(names) || !OWN_STATUS.test(names))),
    notifies: files.some((names) => NOTIFY.test(names)),
    page: has(code, 'page') || files.some((names) => PAGE_CALL.test(names)),
  };
}
/** As Kolahal's ScriptMeta.headerSize: how many lines of [code] come before the first one that is neither a comment nor empty. */
const headerSize = (code) => {
  const at = linesOf(code).findIndex((l) => l.trim() && !/^\s*(--|\/\/)/.test(l));
  return at < 0 ? linesOf(code).length : at;
};
/** The `@modules` lines that count: those of the header. */
const modulesLines = (code) => every(code, 'modules').filter(({ line }) => line <= headerSize(code));
/** As Kolahal's ScriptMeta.modules: the names of its modules, from its header's `@modules` lines. */
const modulesOf = (code) => [...new Set(modulesLines(code).flatMap(({ rest }) => usesNames(rest)).filter((n) => PACK_NAME.test(n)))].slice(0, MODULES_MAX);
/** As Kolahal's ScriptMeta.dataNames: the names of its data files, from its header's `@data` lines. A shader in a string may have an `@data` line of its own. */
const dataOf = (code) => [...new Set(every(code, 'data').filter(({ line }) => line <= headerSize(code)).flatMap(({ rest }) => usesNames(rest)).filter((n) => DATA_NAME.test(n)))];
/** As Kolahal's ScriptMeta.setupNumber: the number that the text after `@setup` says, 1 for none, or null. */
const setupNumber = (rest) => (!rest.trim() ? 1 : /^\+?\d+$/.test(rest.trim()) && Number(rest) >= 1 && Number(rest) < 2 ** 31 ? Number(rest) : null);
/** As Kolahal's ScriptMeta.setup: the number on its header's `@setup` line, or null without the line. */
const setupOf = (code) => {
  const line = every(code, 'setup').find(({ line }) => line <= headerSize(code));
  return line ? setupNumber(line.rest) ?? 1 : null;
};
/** The texts of [modules], by name, that the main file [code] names: the others never run. */
const ownModules = (code, modules = {}) => Object.fromEntries(modulesOf(code).filter((n) => Object.hasOwn(modules, n)).map((n) => [n, modules[n]]));
/** The switches on a script's page in Kolahal, in its order, but for its events ([ACCESS_LABELS]). [reads]: [readsOf]'s. */
export const accessOf = (code, reads = readsOf(code)) => [
  ...usesOf(code).filter((u) => u === 'internet'), ...(reads.status ? ['header'] : []), ...(reads.notifies ? ['notify'] : []),
  ...usesOf(code).filter((u) => u !== 'internet'),
];
/** As Kolahal's ScriptMeta.connects: the hosts its requests may go to. Without an @connects line, any address once it declares the internet. */
export const reachOf = (code) => (has(code, 'connects')
  ? [...new Set(every(code, 'connects').flatMap(({ rest }) => usesNames(rest)).filter(isHostPattern).map((h) => h.replace(/\.+$/, '')))]
  : usesOf(code).includes('internet') ? ['*'] : []);
/** As Kolahal's ScriptAccess.warning, for everything the script asks for: the words about private data with the internet, or null. */
export function privateWarning(access) {
  const items = access.includes('internet') ? Object.keys(PRIVATE).filter((u) => access.includes(u)).map((u) => PRIVATE[u]) : [];
  if (!items.length) return null;
  const list = items.length === 1 ? items[0] : `${items.slice(0, -1).join(', ')} and ${items.at(-1)}`;
  return `This plugin can read your ${list}${items.length > 1 ? ', and' : ' and'} use the internet. Only allow both for a plugin you trust.`;
}
/** As Kolahal's ScriptMeta.isScreen: it says `@uses tty`. */
const isScreen = (code) => usesOf(code).includes('tty');

/**
 * As Kolahal's ScriptMeta.readOn: the text after `@on`. Commas and spaces separate events. The words after
 * `notification`, up to the next comma or event, are the package names of the apps it is for. A word with a dot
 * at the start of a later comma part is one too, of the last `notification`.
 */
export function readOn(rest) {
  const events = [];
  const problems = [];
  let last = null;
  for (const part of rest.split(',')) {
    let apps = null;
    let lead = true;
    for (const word of part.split(/\s+/).filter(Boolean)) {
      const name = word.toLowerCase();
      if (lead && !EVENTS.includes(name) && last !== null && word.includes('.')) apps = last;
      if (EVENTS.includes(name)) {
        lead = false;
        apps = name === 'notification' ? [] : null;
        if (name === 'notification') last = apps;
        events.push([name, apps ?? []]);
      } else if (apps !== null && word.includes('.')) {
        apps.push(word);
        if (!PACKAGE.test(word)) problems.push([word, `@on notification ${word} isn't a package name: letters, digits, _ and dots, such as com.example.chat`]);
      } else if (apps !== null) {
        apps.push(word);
        problems.push([word, `@on ${word} isn't an event or a package name: ${EVENTS.join(', ')}`]);
      } else if (PACKAGE.test(word)) {
        problems.push([word, `@on ${word}: only notification takes package names, as in @on notification ${word}`]);
      } else {
        problems.push([word, `@on ${word} isn't an event: ${EVENTS.join(', ')}`]);
      }
    }
  }
  return { events, problems };
}

/**
 * As Kolahal's ScriptCheck.widgetIssue: what is wrong with the text after `@widget`, or null. A kind only a
 * page has (a table) says where it goes.
 */
function widgetIssue(rest) {
  const words = rest.trim().split(/\s+/);
  const kind = words[0];
  const size = words[1];
  if (!kind) return `@widget needs a kind: ${WIDGET_KINDS.join(', ')}`;
  if (!WIDGET_KINDS.includes(kind.toLowerCase())) return `@widget ${kind} isn't a kind: ${WIDGET_KINDS.join(', ')}`;
  if (size !== undefined && !WIDGET_SIZES.includes(size.toLowerCase().replace('×', 'x'))) return `@widget ${kind} ${size} isn't a size: ${WIDGET_SIZES.join(', ')}`;
  return null;
}

/**
 * As Kolahal's ScriptCheck.firstText: the first argument of the call whose name ends at [at] of [code], when it is a plain text. Null for
 * any other, which only the run knows: a variable, a template with ${…} in it, or a text joined with more.
 */
function firstText(code, at) {
  const text = /\s*(?:\(\s*(["'`])([^"'`\\\n]*)\1(?=\s*[,)])|(["'`])([^"'`\\\n]*)\3)/y;
  text.lastIndex = at;
  const m = text.exec(code);
  if (!m) return null;
  const said = m[2] ?? m[4];
  return (m[1] ?? m[3]) === '`' && said.includes('${') ? null : said;
}

/** As Kolahal's ScriptCheck.requires: each `require` in [code], as { line, name }, whose name is null when it isn't a text. */
function requiresOf(code, lang) {
  const body = codeOnly(code, lang);
  if (/\b(?:local|let|const|var|function)\s+require\b/.test(body)) return [];
  return [...body.matchAll(/(?<![.\w:$])require\b(?!\s*(?::|=(?!=)))/g)].slice(0, REQUIRES_MAX)
    .map((m) => ({ line: lineAt(body, m.index), name: firstText(code, m.index + 'require'.length) }));
}

/**
 * As Kolahal's ScriptCheck.modulesIssues: where the `@modules` line, the `require` calls and the files don't agree.
 * [modules]: the texts of the plugin's modules by name, or undefined when its files aren't known.
 */
function modulesIssues(code, lang, modules) {
  const out = [];
  const add = (line, text, file) => out.push(...(file ? inModule(file, [issue(line, text, 'kolahal')]) : [issue(line, text, 'kolahal')]));
  const named = new Map();
  for (const { line, rest } of modulesLines(code)) {
    for (const n of usesNames(rest)) if (PACK_NAME.test(n) && !named.has(n)) named.set(n, line);
  }
  const own = ownModules(code, modules);
  const called = [[null, code], ...Object.entries(own)].flatMap(([file, text]) => requiresOf(text, lang).map((r) => ({ file, ...r })));
  if (!named.size) {
    // A line that names none has an issue of its own.
    if (called.length && !modulesLines(code).length) add(called[0].line, `require needs a \`${lang === 'lua' ? '--' : '//'} @modules\` line`);
    return out;
  }
  if (named.size > MODULES_MAX) add([...named.values()][0], `@modules names ${named.size} modules: at most ${MODULES_MAX}`);
  for (const { file, line, name } of called) if (name !== null && !named.has(name)) add(line, `require: '${name}' isn't on the @modules line`, file);
  if (!modules) return out;
  for (const name of modulesOf(code)) {
    if (!Object.hasOwn(own, name)) add(named.get(name), `@modules ${name}: its file ${name}.${lang} is missing`);
    else if (!called.some((r) => r.name === name || r.name === null)) add(named.get(name), `@modules ${name} isn't used: nothing requires it`);
  }
  return out;
}

/** A table of the plugin's own by the name of one of the API's, which has the functions it likes. */
const hasOwn = (body, space) => new RegExp(`(?<![.\\w])${space}\\s*=[^=]`).test(body);

/**
 * As Kolahal's ScriptCheck.setupIssues: what the setup calls in [code], the main file [main] or its module [file], need of the
 * main file's header: the `@setup` line, and each data file on the `@data` line.
 */
function setupIssues(main, code, lang, file) {
  const out = [];
  const add = (line, text) => out.push(...(file ? inModule(file, [issue(line, text, 'kolahal')]) : [issue(line, text, 'kolahal')]));
  const body = codeOnly(code, lang);
  const own = { db: hasOwn(body, 'db'), setup: hasOwn(body, 'setup') };
  if (setupOf(main) === null) {
    const call = [...body.matchAll(/(?<![.\w])(db\s*\.\s*load|setup\s*\.\s*step)\b/g)].find((m) => !own[m[0].split('.')[0].trim()]);
    if (call) add(lineAt(body, call.index), `${call[0].replace(/\s/g, '')} needs a \`${lang === 'lua' ? '--' : '//'} @setup\` line`);
  }
  if (own.db) return out;
  const named = dataOf(main).slice(0, DATA_FILES_MAX);
  for (const m of [...body.matchAll(/(?<![.\w])db\s*\.\s*(load|read)\b/g)].slice(0, REQUIRES_MAX)) {
    const name = firstText(code, m.index + m[0].length);
    if (name !== null && !named.includes(name)) add(lineAt(body, m.index), `db.${m[1]}: '${name}' isn't on the @data line`);
  }
  return out;
}

/** [issues] without one said twice on its line, in the order of their lines. */
function tidy(issues) {
  const seen = new Set();
  return issues.filter((x) => !seen.has(`${x.line}\n${x.text}`) && seen.add(`${x.line}\n${x.text}`)).sort((a, b) => a.line - b.line);
}

/**
 * What Kolahal's editor says about [code] when it is saved (ScriptCheck.check), in its words. [api]: the API's
 * names in this language, { names, namespaces }, as the website keeps them (api-names.json); without it, calls
 * aren't checked against the API. [modules]: as [modulesIssues]'. The main file's issues come first.
 */
function editorIssues(code, lang, api, modules) {
  const uses = usesOf(code);
  const between = [
    ...modulesIssues(code, lang, modules), ...setupIssues(code, code, lang),
    ...Object.entries(ownModules(code, modules)).flatMap(([file, text]) => setupIssues(code, text, lang, file)),
  ];
  return [
    ...tidy([...headerIssues(code), ...between.filter((x) => !x.file), ...codeIssues(code, lang, api, uses)]),
    ...Object.entries(ownModules(code, modules)).flatMap(([file, text]) => tidy([
      // A header line does nothing in a module.
      ...linesOf(text).flatMap((line, i) => {
        const name = DIRECTIVE_LINE.exec(line)?.[2];
        return DIRECTIVES.includes(name) ? inModule(file, [issue(i + 1, `@${name} counts for nothing in a module: only the main file has a header`, 'kolahal')]) : [];
      }),
      ...inModule(file, codeIssues(text, lang, api, uses)),
      ...between.filter((x) => x.file === file),
    ])),
  ];
}

/** The part of [editorIssues] about the header of the main file [code]. */
function headerIssues(code) {
  const lines = linesOf(code);
  const out = [];
  const add = (line, text) => out.push(issue(line, text, 'kolahal'));
  // The lines of which only the first counts, as they come.
  const once = new Set();
  lines.forEach((line, i) => {
    const m = DIRECTIVE_LINE.exec(line);
    if (!m) return;
    const [, , name, rest] = m;
    if (!DIRECTIVES.includes(name)) {
      const near = DIRECTIVES.find((d) => editDistance(d, name) <= 2);
      return add(i + 1, `Unknown directive @${name}${near ? `: @${near}?` : ''}`);
    }
    if (name === 'every' && parseInterval(rest.trim()) === null) add(i + 1, `@every ${rest.trim()} isn't an interval: 15m, 1h, 1d or off`);
    if (name === 'at') {
      const bad = rest.split(/[, ]/).filter((t) => t.trim()).find((t) => normalizeTime(t) === null);
      if (bad !== undefined) add(i + 1, `@at ${bad} isn't a time: HH:mm, such as 07:30`);
    }
    if (name === 'on') {
      const { events, problems } = readOn(rest);
      if (problems[0]) add(i + 1, problems[0][1]);
      for (const [event] of events) {
        const use = Object.hasOwn(EVENTS_NEW_USES, event) ? EVENTS_NEW_USES[event] : null;
        if (use && !usesOf(code).includes(use)) add(i + 1, `@on ${event} needs a \`${m[1]} @uses ${use}\` line`);
      }
    }
    if (name === 'uses') {
      const bad = usesNames(rest).find((u) => !USES.includes(u));
      if (bad) add(i + 1, `@uses ${bad} isn't valid: ${USES.join(', ')}`);
    }
    if (name === 'option') {
      const option = optionLine(rest);
      if (option?.problem) add(i + 1, `@option ${option.name}: ${option.problem}`);
    }
    if (name === 'widget') {
      const problem = widgetIssue(rest);
      if (problem) add(i + 1, problem);
    }
    if (name === 'icon') {
      const icon = rest.trim();
      if (!icon) add(i + 1, '@icon needs a name: Icons in the reference lists them');
      else if (!ICON_NAME.test(icon)) add(i + 1, `@icon ${icon} isn't an icon name: Icons in the reference lists them`);
    }
    if (name === 'share') {
      const words = usesNames(rest);
      if (!words.length) add(i + 1, `@share needs what it takes: ${SHARES.join(', ')}`);
      const bad = words.find((w) => !SHARES.includes(w));
      if (bad !== undefined) add(i + 1, `@share ${bad} isn't valid: ${SHARES.join(', ')}`);
    }
    if (name === 'shaders') {
      const names = usesNames(rest);
      if (!names.length) add(i + 1, '@shaders needs the names of the shaders it brings, such as rings, waves');
      const bad = names.find((n) => !PACK_NAME.test(n));
      if (bad !== undefined) add(i + 1, `@shaders ${bad} isn't a name: small letters, digits and -, at most 40`);
    }
    if (name === 'web') {
      const names = usesNames(rest);
      if (!names.length) add(i + 1, '@web needs the names of the web files it brings, such as lesson.html, lesson.css');
      const bad = names.find((n) => !WEB_NAME.test(n));
      if (bad !== undefined) add(i + 1, `@web ${bad} isn't a web file's name: small letters, digits and -, at most 40, then .html, .css, .js or .svg`);
    }
    if (name === 'modules') {
      const names = usesNames(rest);
      if (i >= headerSize(code)) return add(i + 1, '@modules counts only at the top, above the code');
      if (!names.length) add(i + 1, '@modules needs the names of its other code files, such as forecast, icons');
      const bad = names.find((n) => !PACK_NAME.test(n));
      if (bad !== undefined) add(i + 1, `@modules ${bad} isn't a module's name: small letters, digits and -, at most 40, without its ending`);
    }
    if (name === 'data') {
      const names = usesNames(rest);
      const bad = names.find((n) => !DATA_NAME.test(n));
      // Below the header, a shader in a string may have an `@data` line of its own.
      if (i >= headerSize(code)) {
        if (names.some((n) => DATA_NAME.test(n))) add(i + 1, '@data counts only at the top, above the code');
      } else if (!names.length) add(i + 1, '@data needs the names of its data files, such as words.json, birds.jsonl');
      else if (bad !== undefined) add(i + 1, `@data ${bad} isn't a data file's name: small letters, digits and -, at most 40, then .json or .jsonl`);
    }
    if (name === 'setup') {
      if (i >= headerSize(code)) add(i + 1, '@setup counts only at the top, above the code');
      else if (setupNumber(rest) === null) add(i + 1, `@setup ${rest.trim()} isn't a number: @setup, or @setup 2 to set it up again`);
    }
    if (name === 'gives') {
      const bad = usesNames(rest).find((g) => !GIVES_NAME.test(g));
      if (bad) add(i + 1, `@gives ${bad} isn't a name: small letters, digits, - and _, at most 20`);
    }
    if (name === 'connects') {
      const words = usesNames(rest);
      if (!words.length) add(i + 1, '@connects needs a host: api.example.com, *.example.com, or * for any address');
      const bad = words.find((w) => !isHostPattern(w));
      if (bad !== undefined) add(i + 1, `@connects ${bad} isn't a host: no scheme, path or port, such as api.example.com`);
    }
    if (ONLY_ONE.includes(name)) {
      if (once.has(name)) return add(i + 1, `Only the first @${name} line counts`);
      once.add(name);
    }
    if (name === 'service' && !rest.trim()) add(i + 1, '@service needs the service\'s name, such as Urban Dictionary');
    if (name === 'terms' && !isTermsAddress(rest.trim())) add(i + 1, '@terms needs an https address of the service\'s terms');
    if (name === 'content' && !CONTENT.includes(rest.trim().toLowerCase())) {
      add(i + 1, rest.trim() ? `@content ${rest.trim()} isn't a kind: ${CONTENT.join(', ')}` : `@content needs a kind: ${CONTENT.join(', ')}`);
    }
  });

  const data = dataOf(code);
  if (data.length > DATA_FILES_MAX) add(lineOf(code, 'data'), `@data names ${data.length} files: at most ${DATA_FILES_MAX}`);

  // A script with a screen of its own is a command only: these lines count for nothing in it.
  if (isScreen(code)) {
    lines.forEach((line, i) => {
      const m = DIRECTIVE_LINE.exec(line);
      if (!m) return;
      const off = m[2] === 'every' && parseInterval(m[3].trim()) === 0;
      if (SCREEN_REFUSES.includes(m[2]) && !off) add(i + 1, `@${m[2]} doesn't work with @uses tty: a plugin that draws a full screen runs only when you start it`);
    });
  }
  return out;
}

/** The part of [editorIssues] about what one file's [code] calls: what the API doesn't have, or what the plugin's `@uses` lines, [uses], don't declare. */
function codeIssues(code, lang, api, uses) {
  const out = [];
  const add = (line, text) => out.push(issue(line, text, 'kolahal'));
  const comment = lang === 'lua' ? '--' : '//';
  const body = codeOnly(code, lang);
  for (const [use, call] of NEEDS) {
    if (uses.includes(use)) continue;
    const hit = call.exec(body);
    if (hit) add(lineAt(body, hit.index), `${hit[0].replace(/\s/g, '')} needs a \`${comment} @uses ${use}\` line`);
  }
  // A plugin that makes a sleep of its own counts as it likes.
  if (!OWN_SLEEP.test(body)) {
    for (const hit of body.matchAll(SLEEP_CALL)) {
      if (Number(hit[1].replaceAll('_', '')) > SLEEP_MAX) add(lineAt(body, hit.index), `sleep takes seconds, up to ${SLEEP_MAX}: sleep(0.3) waits 300 ms`);
    }
  }
  if (!uses.includes('files')) {
    for (const [index, what] of namedFiles(code, lang)) add(lineAt(code, index), `${what} needs a \`${comment} @uses files\` line`);
  }

  if (api) {
    const names = new Set(api.names);
    const sorted = [...names].sort();
    for (const ns of api.namespaces) {
      // A script that makes its own table of that name fills it, so it is skipped.
      if (new RegExp(`(?<![.\\w])(local\\s+|let\\s+|const\\s+|var\\s+)?${ns}\\s*=[^=]`).test(body)) continue;
      for (const hit of body.matchAll(new RegExp(`(?<![.\\w])${ns}\\s*\\.\\s*([A-Za-z_]\\w*)`, 'g'))) {
        const full = `${ns}.${hit[1]}`;
        if (names.has(full)) continue;
        let near = null;
        let best = Infinity;
        for (const n of sorted) {
          // One that is more than two letters longer or shorter is no near name.
          if (!n.startsWith(`${ns}.`) || Math.abs(n.length - full.length) > 2) continue;
          const d = editDistance(n, full);
          if (d < best) [near, best] = [n, d];
        }
        add(lineAt(body, hit.index), `${full} isn't in the API${near && best <= 2 ? `: ${near}?` : ''}`);
      }
    }
  }
  return out;
}

/** How much of the code from a call on is read for its arguments, and how many calls: enough for any plugin, and odd text ends soon. */
const CALL_MAX = 16 * 1024;
const CALLS_MAX = 150;
/** How many `require` calls of one file are read, as Kolahal's ScriptCheck.REQUIRES_MAX. */
const REQUIRES_MAX = 500;

/**
 * The arguments of each call that [call] finds in [body] ([fieldsOf]'s): from the bracket after its name (a Lua call
 * may take a table without parentheses, `http.request{ … }`) to the one that closes it.
 */
function callArguments(body, call) {
  const out = [];
  for (const m of body.matchAll(call)) {
    if (out.length === CALLS_MAX) break;
    const start = m.index + m[0].length - 1;
    out.push({ index: m.index, text: body.slice(start, bracketEnd(body, start) ?? start + CALL_MAX) });
  }
  return out;
}

/** Where the bracket at [start] of [body] ends, after the one that closes it, or null. */
function bracketEnd(body, start) {
  let depth = 0;
  for (let i = start; i < body.length && i - start < CALL_MAX; i++) {
    if ('({['.includes(body[i])) depth++;
    else if (')}]'.includes(body[i]) && --depth === 0) return i + 1;
  }
  return null;
}

/**
 * A call's own fields: [text], one of [callArguments]' texts, without what stands in a table inside its
 * table, such as the fields of `headers` or `body`.
 */
function ownFields(text) {
  const own = /^\(\s*\{/.test(text) ? 2 : 1;
  let depth = 0;
  let out = '';
  for (const c of text) {
    if ('({['.includes(c)) depth++;
    else if (')}]'.includes(c)) depth--;
    if (depth <= own) out += c;
  }
  return out;
}

/**
 * Where [body] ([fieldsOf]'s) calls wallpaper.set with a `home` among its options, or null: a field of the table
 * written out as its second value, not the word "home" of `where`. Options in a variable aren't seen.
 */
function wallpaperHome(body, lang) {
  const gives = lang === 'js' ? /[{,]\s*(?:["']?home["']?\s*:|home\s*[,}])/ : /[{,;]\s*home\s*=(?!=)/;
  for (const { index, text } of callArguments(body, /(?<![.\w])wallpaper\s*\.\s*set\s*\(/g)) {
    let depth = 0;
    for (let i = 0; i < text.length; i++) {
      if ('({['.includes(text[i])) depth++;
      else if (')}]'.includes(text[i])) depth--;
      else if (depth === 1 && text[i] === ',') {
        const options = text.slice(i + 1).trimStart();
        if (options.startsWith('{') && gives.test(ownFields(options))) return index;
        break;
      }
    }
  }
  return null;
}

/** Where [body] calls shader.picture with a `text` or `tall` of its own, or null. Options in a variable aren't seen. */
function pictureText(body, lang) {
  const gives = lang === 'js' ? /[{,]\s*(?:["']?(?:text|tall)["']?\s*:|(?:text|tall)\s*[,}])/ : /[{,;]\s*(?:text|tall)\s*=(?!=)/;
  return callArguments(body, /(?<![.\w])shader\s*\.\s*picture\s*[({]/g).find(({ text }) => gives.test(ownFields(text)))?.index ?? null;
}

/** The strings of [code], as written with their marks. */
function stringsOf(code, lang) {
  const out = [];
  scanCode(code, lang, true, (part, start, end) => { if (part === 'string') out.push(code.slice(start, end)); });
  return out;
}

/** Where a call gives a field a value: `name = …` in Lua, `name: …` in JavaScript. */
const givesField = (name) => new RegExp(`(?<![.\\w$])["']?${name}["']?\\s*[:=](?!=)\\s*`);

/**
 * Where [code] names a file of the plugin's folder outside `files`, which needs `@uses files` too, as [index, what]
 * pairs: `http.request` with a `save` or `file` that is a text, `wallpaper.set`, `http.base64`, `files.zip` and
 * `db.export` with a text, and `files.zip` with an entry that is one. `save = true` and a run's own file need no folder. A name in a variable can't be told from those, so Kolahal says it in the run.
 */
function namedFiles(code, lang) {
  const out = [];
  const body = fieldsOf(code, lang);
  for (const { index, text } of callArguments(body, /(?<![.\w])http\s*\.\s*request\s*[({]/g)) {
    const own = ownFields(text);
    for (const name of ['save', 'file']) {
      const field = givesField(name).exec(own);
      if (field && /["'`]/.test(own[field.index + field[0].length] ?? '')) out.push([index, `http.request's ${name} with a name`]);
    }
  }
  for (const [call, what] of [
    [/(?<![.\w])wallpaper\s*\.\s*set\s*\(?\s*["'`]/, 'wallpaper.set'],
    [/(?<![.\w])http\s*\.\s*base64\s*\(?\s*["'`]/, 'http.base64'],
    [/(?<![.\w])files\s*\.\s*zip\s*\(?\s*["'`]/, 'files.zip'],
    [/(?<![.\w])db\s*\.\s*export\s*\(?\s*["'`]/, 'db.export'],
  ]) {
    const hit = call.exec(body);
    if (hit) out.push([hit.index, `${what} with a name`]);
  }
  // An entry that is a name, alone in the list or as an entry's `file`. Its `name` and `text` aren't files.
  for (const { index, text } of callArguments(body, /(?<![.\w])files\s*\.\s*zip\s*\(/g)) {
    if (/[{[,]\s*(["'`])(?:\\.|(?!\1)[^\\\n])*\1\s*[,;}\]]/.test(text) || new RegExp(`${givesField('file').source}["'\`]`).test(text)) {
      out.push([index, 'files.zip with a file\'s name']);
    }
  }
  return out;
}

/**
 * Features that an older Kolahal fails at without saying why, checked for the phone as for the library: each
 * needs a `@requires` of the Kolahal it came in.
 * - `http.request` with a `timeout` (0.5.23, up to 60 seconds): an older one stops a request after 30
 *   seconds all the same.
 * - `http.request` with `auth` (1.12.0): an older one leaves it out and sends the request without a sign-in.
 * - `http.request` with `save` or `file` (1.13.0): an older one leaves them out, so nothing is saved or sent.
 * - `form.error` (0.5.33): an older one has no `form`.
 * - A `form` (0.5.33) in a script that calls `widget.show` or gives a log line `actions`, and a `menu` or a
 *   card's `button` (0.5.33) in one that calls `widget.show`: an older one has none of them. Each is found
 *   by its field anywhere in the code, as they are often built in a table of their own before the call.
 */
function olderKolahalIssues(code, lang) {
  const out = [];
  const requires = value(code, 'requires');
  const since = (v) => requires && VERSION.test(requires) && !older(requires, v);
  const comment = lang === 'lua' ? '--' : '//';
  const body = fieldsOf(code, lang);
  const requests = callArguments(body, /(?<![.\w])http\s*\.\s*request\s*[({]/g);
  const timeout = requests
    .find(({ text }) => /(?<![.\w$])["']?timeout["']?\s*[:=](?!=)/.test(text));
  if (timeout && !since(SINCE.requestTimeout)) {
    out.push(issue(lineAt(body, timeout.index), `http.request's timeout needs \`${comment} @requires ${SINCE.requestTimeout}\` or newer\nAn older Kolahal stops a request after 30 s`, 'kolahal'));
  }
  // `auth = …`, or in JavaScript `{ url, auth }` too.
  const auth = requests.map(({ index, text }) => ({ index, text: ownFields(text) }))
    .find(({ text }) => /(?<![.\w$])["']?auth["']?\s*[:=](?!=)/.test(text) || (lang === 'js' && /[{,]\s*auth\s*[,}]/.test(text)));
  if (auth && !since(SINCE.requestAuth)) {
    out.push(issue(lineAt(body, auth.index), `http.request's auth needs \`${comment} @requires ${SINCE.requestAuth}\` or newer\nAn older Kolahal sends the request without it`, 'kolahal'));
  }
  for (const name of ['save', 'file']) {
    const hit = requests.map(({ index, text }) => ({ index, text: ownFields(text) }))
      .find(({ text }) => givesField(name).test(text) || (lang === 'js' && new RegExp(`[{,]\\s*${name}\\s*[,}]`).test(text)));
    if (hit && !since(SINCE.requestFiles)) {
      const hint = name === 'save' ? 'An older Kolahal doesn\'t save the answer' : 'An older Kolahal sends the request without the file';
      out.push(issue(lineAt(body, hit.index), `http.request's ${name} needs \`${comment} @requires ${SINCE.requestFiles}\` or newer\n${hint}`, 'kolahal'));
    }
  }
  if (!since(SINCE.forms)) {
    const needs = (index, what, hint) =>
      out.push(issue(lineAt(body, index), `${what} needs \`${comment} @requires ${SINCE.forms}\` or newer\n${hint}`, 'kolahal'));
    const formError = /(?<![.\w])form\s*\.\s*error\s*\(/.exec(body);
    if (formError) needs(formError.index, 'form.error', 'An older Kolahal has no forms');
    const field = (name) => new RegExp(`${NOT_DECLARED}${name}["']?\\s*[:=](?!=)`);
    const widget = /(?<![.\w])widget\s*\.\s*show\b/.test(body);
    for (const [name, what, hint, where] of [
      ['form', 'A form', 'An older Kolahal has no forms', widget || field('actions').test(body)],
      ['menu', 'A menu', 'An older Kolahal has no menus on a card', widget],
      ['button', 'A card\'s button', 'An older Kolahal has no button in a card\'s title row', widget],
    ]) {
      const hit = where && field(name).exec(body);
      if (hit) needs(hit.index, what, hint);
    }
  }
  return out;
}

/**
 * What a page's description says against the way a page is laid out (the API guide's "How a page is laid out"), as
 * [line, words] pairs, read from [body] ([fieldsOf]'s) and only where the code says it plainly:
 * - a call of page.show that stands alone, so the code can't know that no page opened and write to the log;
 * - in a `cards` written out with two lists or more, a list with no `title` of its own;
 * - a label "Previous" or "Next", which says nothing of where it goes.
 */
function pageIssues(body, lang) {
  const out = [];
  // A value is taken after these: the call's answer is used. After anything else (`then`, `)`, `}`, a name
  // that ends the line before) the call is a statement of its own.
  const taken = lang === 'lua'
    ? /(?:[=(,[{<>+\-*/%^#~]|\.\.|\b(?:return|not|and|or|if|elseif|while|until))$/
    : /(?:[=(,[?:!<>+\-*/%&|^~]|\$\{|\b(?:return|await|void|typeof|yield|in|of|case))$/;
  for (const m of body.matchAll(/(?<![.\w$])page\s*\.\s*show\b/g)) {
    let before = m.index;
    while (before > 0 && !body[before - 1].trim()) before--;
    if (!taken.test(body.slice(Math.max(0, before - 12), before))) {
      out.push([lineAt(body, m.index), 'page.show\'s answer isn\'t used\nWhere it is false, no page opens: page.log writes the page to the log']);
    }
  }
  // Each `cards = { … }` or `cards: [ … ]` written out: its own cards, the text of each at its own level.
  let blocks = 0;
  for (const m of body.matchAll(/(?<![.\w$])["']?cards["']?\s*[:=]\s*([{[])/g)) {
    if (++blocks > CALLS_MAX) break;
    const start = m.index + m[0].length - 1;
    const end = bracketEnd(body, start);
    if (!end) continue;
    // Each card: where it starts, and its text at its own level (nested tables as spaces).
    const cards = [];
    let card = null;
    let depth = 0;
    for (let i = start + 1; i < end - 1; i++) {
      const c = body[i];
      if (')}]'.includes(c)) depth--;
      if (depth === 0 && (c === ',' || c === ';')) {
        if (card) cards.push(card);
        card = null;
        continue;
      }
      if (!card && c.trim()) card = { at: i, text: '' };
      if (card) card.text += depth <= 1 ? c : ' ';
      if ('({['.includes(c)) depth++;
    }
    if (card) cards.push(card);
    const lists = cards.filter((x) => /(?<![.\w$])["']?kind["']?\s*[:=]\s*["'`]list["'`]/.test(x.text));
    if (lists.length < 2) continue;
    for (const { at, text } of lists) {
      // A title in a spread (`...base`) can't be seen here.
      if (/(?<![.\w$])["']?title["']?\s*[:=]/.test(text) || text.includes('...')) continue;
      out.push([lineAt(body, at), 'A list on the page has no title\nWith two lists or more, each has its own title, and its count as its badge']);
    }
  }
  for (const m of body.matchAll(/(?<![.\w$])["']?label["']?\s*[:=]\s*["'`](Previous|Next)["'`]/gi)) {
    out.push([lineAt(body, m.index), `"${m[1]}" doesn't say where it goes\nThe page's previous and next name it, such as November or Fri 11`]);
  }
  const seen = new Set();
  return out.filter(([line, text]) => !seen.has(`${line}\n${text}`) && seen.add(`${line}\n${text}`));
}

/**
 * What this repository asks of a script it shares, besides what Kolahal's editor says ([editorIssues]). Of a module it asks
 * less: what is newer than its plugin's @requires can't be there, as `@modules` needs a newer Kolahal than all of it.
 */
function libraryIssues(name, code, lang, modules = {}) {
  const own = Object.entries(ownModules(code, modules)).map(([file, text]) => ({ file, text, body: fieldsOf(text, lang) }));
  const out = [];
  const add = (line, text, level) => out.push(issue(line, text, 'library', level));
  const body = fieldsOf(code, lang);
  const firstHit = (re) => { const m = re.exec(body); return m ? lineAt(body, m.index) : null; };
  // The text a match of [body] ends with, as written: it ends before its quote.
  const textIn = (m) => code.slice(m.index + m[0].length - 1 - m[1].length, m.index + m[0].length - 1);

  if (name !== undefined && name !== null) {
    if (!NAME.test(name)) add(1, `${name} isn't a name the library takes\nSmall letters, digits, - and _, at most 40`);
    if (RESERVED.includes(name)) add(1, `${name} is a Kolahal command\nKolahal doesn't install a plugin of that name`);
  }
  out.push(...oddBreaks(code, 'library'));
  const missing = REQUIRED.filter((n) => !value(code, n));
  if (missing.length) add(1, `No ${missing.map((n) => `@${n}`).join(', ')} line${missing.length > 1 ? 's' : ''}\nThe library needs @title, @desc, @author and @version`);
  const version = value(code, 'version');
  if (version && !VERSION.test(version)) add(lineOf(code, 'version'), `@version ${version} isn't a version: numbers like 1.2`);
  const requires = value(code, 'requires');
  if (requires && !VERSION.test(requires)) add(lineOf(code, 'requires'), `@requires ${requires} isn't a Kolahal version: such as 0.4.0`);
  // A feature of a newer Kolahal than the script's @requires says.
  const since = (version) => requires && VERSION.test(requires) && !older(requires, version);
  const needs = (line, what, version) => {
    if (!since(version)) add(requires ? lineOf(code, 'requires') : line, `${what}, so it needs \`${lang === 'lua' ? '--' : '//'} @requires ${version}\` or newer`);
  };

  const uses = usesOf(code);
  const onLines = every(code, 'on').map(({ line, rest }) => ({ line, ...readOn(rest) }));
  const appsLine = onLines.find((o) => o.events.some(([e, apps]) => e === 'notification' && apps.some((a) => PACKAGE.test(a))));
  if (appsLine) needs(appsLine.line, '@on notification names apps', SINCE.notifyApps);
  const onVpn = onLines.find((o) => o.events.some(([e]) => e === 'vpn'));
  if (onVpn) needs(onVpn.line, 'It runs @on vpn', SINCE.vpn);
  const onNew = onLines.find((o) => o.events.some(([e]) => EVENTS_NEW.includes(e)));
  if (onNew) needs(onNew.line, `It runs @on ${onNew.events.find(([e]) => EVENTS_NEW.includes(e))[0]}`, SINCE.events);
  const onNotification = onLines.find((o) => o.events.some(([e]) => e === 'notification'));
  if (onNotification && !uses.includes('notifications')) add(onNotification.line, '@on notification needs a `@uses notifications` line');

  // Values for shaders: at most GIVES_MAX, and each one shader.give names declared.
  const gives = every(code, 'gives').flatMap(({ rest }) => usesNames(rest));
  if (new Set(gives).size > GIVES_MAX) add(lineOf(code, 'gives'), `@gives names ${new Set(gives).size} values\nAt most ${GIVES_MAX}`);
  for (const m of body.matchAll(/(?<![.\w])shader\s*\.\s*give\s*\(\s*["'`]([^"'`]*)["'`]/g)) {
    const given = textIn(m);
    if (!gives.includes(given.toLowerCase())) add(lineAt(body, m.index), `shader.give("${given}") needs a \`@gives ${given.toLowerCase()}\` line`);
  }
  for (const { file, text, body: inIt } of own) {
    for (const m of inIt.matchAll(/(?<![.\w])shader\s*\.\s*give\s*\(\s*["'`]([^"'`]*)["'`]/g)) {
      const given = text.slice(m.index + m[0].length - 1 - m[1].length, m.index + m[0].length - 1);
      if (!gives.includes(given.toLowerCase())) {
        out.push(...inModule(file, [issue(lineAt(inIt, m.index), `shader.give("${given}") needs a \`@gives ${given.toLowerCase()}\` line`, 'library')]));
      }
    }
  }
  const giveLine = firstHit(/(?<![.\w])shader\s*\.\s*give\b/);
  if (giveLine && !gives.length) add(giveLine, 'shader.give needs a @gives line');
  if (uses.includes('tty')) needs(lineOf(code, 'uses'), 'It uses tty', SINCE.tty);
  if (uses.includes('termux')) needs(lineOf(code, 'uses'), 'It uses termux', SINCE.termux);
  if (uses.includes('backup')) needs(lineOf(code, 'uses'), 'It uses backup', SINCE.backup);
  if (uses.includes('schedule')) needs(lineOf(code, 'uses'), 'It uses schedule', SINCE.schedule);
  if (uses.includes('files')) needs(lineOf(code, 'uses'), 'It uses files', SINCE.files);
  if (uses.includes('wallpaper')) needs(lineOf(code, 'uses'), 'It uses wallpaper', SINCE.wallpaper);
  const home = wallpaperHome(body, lang);
  if (home !== null) needs(lineAt(body, home), 'It calls wallpaper.set with home', SINCE.wallpaperHome);
  const passage = pictureText(body, lang);
  if (passage !== null) needs(lineAt(body, passage), 'It gives shader.picture a text', SINCE.pictureText);
  if (uses.includes('add')) needs(lineOf(code, 'uses'), 'It uses add', SINCE.add);
  // The files it brings. Whether they are there is [packIssues]' to say: a plugin alone has none to look at.
  for (const line of ['shaders', 'web']) {
    if (has(code, line)) needs(lineOf(code, line), `It has an @${line} line`, SINCE.pack);
    const brings = every(code, line).flatMap(({ rest }) => usesNames(rest));
    const count = new Set(brings).size;
    if (line === 'shaders' && count > PACK_MAX) add(lineOf(code, line), `@${line} names ${count} shaders\nAt most ${PACK_MAX}`);
    if (line === 'web' && count > WEB_OLD.files) needs(lineOf(code, line), `It brings ${count} web files, more than ${WEB_OLD.files}`, SINCE.webMore);
    const twice = brings.find((n, i) => brings.indexOf(n) !== i);
    if (twice) add(lineOf(code, line), `@${line} names ${twice} twice`);
  }
  if (has(code, 'modules')) needs(lineOf(code, 'modules'), 'It has an @modules line', SINCE.modules);
  if (dataOf(code).length) needs(lineOf(code, 'data'), 'It has an @data line', SINCE.setup);
  if (setupOf(code) !== null) needs(lineOf(code, 'setup'), 'It has an @setup line', SINCE.setup);
  const kindOf = every(code, 'option').map(({ line, rest }) => ({ line, option: optionLine(rest) })).find(({ option }) => option?.field);
  if (kindOf) needs(kindOf.line, `Its option ${kindOf.option.name} says what it takes in brackets`, SINCE.optionKinds);
  const requested = every(code, 'modules').flatMap(({ rest }) => usesNames(rest));
  const again = requested.find((n, i) => requested.indexOf(n) !== i);
  if (again) add(lineOf(code, 'modules'), `@modules names ${again} twice`);
  for (const n of Object.keys(modules)) if (!requested.includes(n)) add(lineOf(code, 'modules'), `modules/${n}.${lang} isn't on the plugin's @modules line`);
  const together = own.reduce((n, { text }) => n + sizeOf(text), 0);
  if (together > PACK_BYTES) add(lineOf(code, 'modules'), `The modules are ${together} bytes together\nA plugin can have at most ${PACK_BYTES}`);
  for (const { file, text } of own) out.push(...inModule(file, [...oddBreaks(text, 'library'), ...sizes(text, sizeOf(text), 'library')]));
  const webCard = firstHit(new RegExp(`${NOT_DECLARED}kind["']?\\s*[:=]\\s*["'\`]\\s*web\\s*["'\`]`, 'i'));
  if (webCard) needs(webCard, 'It has a web card', SINCE.pack);
  const contentsCard = firstHit(new RegExp(`${NOT_DECLARED}kind["']?\\s*[:=]\\s*["'\`]\\s*contents\\s*["'\`]`, 'i'));
  if (contentsCard) needs(contentsCard, 'It has a contents card', SINCE.contents);
  const shaderCard = firstHit(new RegExp(`${NOT_DECLARED}kind["']?\\s*[:=]\\s*["'\`]\\s*shader\\s*["'\`]`, 'i'));
  const shaderLine = /^shader(\s|$)/i.test(every(code, 'widget')[0]?.rest.trim() ?? '') ? lineOf(code, 'widget') : null;
  if (shaderCard ?? shaderLine) needs(shaderCard ?? shaderLine, 'It has a shader card', SINCE.pack);
  if (has(code, 'share')) needs(lineOf(code, 'share'), 'It has an @share line', SINCE.share);
  const buttons = callArguments(body, /(?<![.:\w])notify\s*\(/g).find(({ text }) => givesField('actions').test(text));
  if (buttons) needs(lineAt(body, buttons.index), 'Its notification has buttons', SINCE.notifyActions);
  if (uses.includes('effects') || has(code, 'gives')) {
    needs(lineOf(code, uses.includes('effects') ? 'uses' : 'gives'), 'It uses effects or @gives', SINCE.screen);
  }

  // The first @widget line: a size the kind isn't made for, and the newer widgets' kinds and fields.
  const widget = every(code, 'widget')[0];
  if (widget) {
    const [kind = '', size] = widget.rest.trim().split(/\s+/);
    const k = kind.toLowerCase();
    const s = (size ?? '').toLowerCase().replace('×', 'x');
    if (WIDGET_KINDS.includes(k)) {
      if (size && WIDGET_SIZES.includes(s) && !WIDGET_SIZES_OF[k].includes(s)) {
        add(widget.line, `@widget ${kind} ${size}: ${k} is made for ${WIDGET_SIZES_OF[k].join(', ')}\nKolahal draws it at ${s} all the same`, 'warning');
      }
      const found = [
        ...(['versus', 'sky'].includes(k) ? [`a ${k} widget`] : []),
        ...WIDGETS_NEW.filter(([re]) => re.test(body)).map(([, what]) => what),
      ];
      if (found.length) needs(widget.line, `It uses ${[...new Set(found)].join(', ')}`, SINCE.screen);
      const added = WIDGET_FIELDS_NEW.filter(([re, , kinds]) => kinds.includes(k) && re.test(body)).map(([, what]) => what);
      if (added.length) needs(widget.line, `It uses ${added.join(', ')}`, SINCE.widgetFields);
      const versus = VERSUS_FIELDS_NEW.filter(([re, , kinds]) => kinds.includes(k) && re.test(body)).map(([, what]) => what);
      if (versus.length) needs(widget.line, `It uses ${versus.join(', ')}`, SINCE.versusFields);
      const chart = CHART_FIELDS_NEW.filter(([re, , kinds]) => kinds.includes(k) && re.test(body)).map(([, what]) => what);
      if (chart.length) needs(widget.line, `It uses ${chart.join(', ')}`, SINCE.chartFields);
      const list = LIST_FIELDS_NEW.filter(([re, , kinds]) => kinds.includes(k) && re.test(body)).map(([, what]) => what);
      if (list.length) needs(widget.line, `It uses ${list.join(', ')}`, SINCE.listFields);
      const chartPages = CHART_FIELDS_PAGES.filter(([re, , kinds]) => kinds.includes(k) && re.test(body)).map(([, what]) => what);
      if (chartPages.length) needs(widget.line, `It uses ${chartPages.join(', ')}`, SINCE.pages);
      const listPages = LIST_FIELDS_PAGES.filter(([re, , kinds]) => kinds.includes(k) && re.test(body)).map(([, what]) => what);
      if (listPages.length) needs(widget.line, `It uses ${listPages.join(', ')}`, SINCE.pages);
      const listDetail = LIST_FIELDS_EMPTY_DETAIL.filter(([re, , kinds]) => kinds.includes(k) && re.test(body)).map(([, what]) => what);
      if (listDetail.length) needs(widget.line, `It uses ${listDetail.join(', ')}`, SINCE.listEmptyDetail);
    }
  }

  // The widget kinds of Kolahal 1.12.0, on the @widget line or in the code, a countdown that counts up, and a
  // page's table with a marked row or a strong column.
  const lineKind = widget?.rest.trim().split(/\s+/)[0].toLowerCase();
  const named = [...body.matchAll(KIND_NAMED)];
  const newer = [
    ...new Set([...(KINDS_NEW.includes(lineKind) ? [lineKind] : []), ...named.map((m) => m[1].toLowerCase())]),
  ].map((k) => `a ${k} widget`);
  const up = lineKind === 'countdown' ? COUNTS_UP.exec(body) : null;
  if (up) newer.push('a countdown\'s since');
  const tables = lineKind === 'table' ? [] : [...body.matchAll(TABLE_NAMED)].slice(0, CALLS_MAX).map((m) => ({ index: m.index, fields: fieldsAround(body, m.index) }));
  const marked = tables.find((t) => TABLE_MARK.test(t.fields));
  const strong = tables.find((t) => TABLE_STRONG.test(t.fields));
  if (marked) newer.push('a table\'s mark');
  if (strong) newer.push('a table\'s strong');
  if (newer.length) needs(widget?.line ?? lineAt(body, (named[0] ?? marked ?? strong).index), `It uses ${newer.join(', ')}`, SINCE.widgetKinds);

  const charts = lineKind === 'chart' && CHART_HIGHLIGHT.test(body)
    ? [{ index: null }]
    : [...body.matchAll(CHART_NAMED)].slice(0, CALLS_MAX).filter((m) => CHART_HIGHLIGHT.test(fieldsAround(body, m.index)));
  if (charts.length) needs(widget?.line ?? lineAt(body, charts[0].index), 'It uses a chart\'s highlight', SINCE.chartHighlight);

  // API keys: named with @secret, sent only to a site it names, read with secrets.get.
  const secrets = every(code, 'secret').map(({ line, rest }) => ({ line, words: rest.trim().split(/\s+/) }));
  for (const { line, words: [secret = '', hosts = '', ...desc] } of secrets) {
    if (!SECRET_NAME.test(secret)) add(line, `@secret ${secret} isn't a name: letters, digits and _, up to 40, such as OWM_KEY`);
    const sites = hosts.toLowerCase().split(',').filter(Boolean);
    // `*` alone: any site, for a key to a server that you name in an option, such as your own WebDAV folder.
    const anySite = sites.length === 1 && sites[0] === '*';
    if (!anySite && (!sites.length || sites.some((h) => !HOST.test(h)))) add(line, `@secret ${secret} needs the site it is sent to\nSuch as api.example.com, or * alone for any site`);
    if (!desc.length) add(line, `@secret ${secret} needs a few words after the site\nWhat it is and where to get one`);
  }
  const declared = secrets.map(({ words }) => words[0]);
  for (const m of body.matchAll(/\bsecrets\.get\s*\(\s*["'`]([^"'`]*)["'`]/g)) {
    const key = textIn(m);
    if (!declared.includes(key)) add(lineAt(body, m.index), `secrets.get("${key}") needs a \`@secret ${key} <site> <description>\` line`);
  }
  const secretsLine = secrets[0]?.line ?? firstHit(/\bsecrets\.get\s*\(/);
  if (secretsLine) needs(secretsLine, 'It uses secrets', SINCE.secrets);
  const styles = firstHit(/\b(fmt|md)\.\w+\s*\(|\blogs\s*\(/);
  if (styles) needs(styles, 'It uses fmt, md or logs', SINCE.styles);
  if (uses.includes('dnd') || uses.includes('work')) needs(lineOf(code, 'uses'), 'It uses dnd or work', SINCE.device);

  // Settings: each named once, with a default and a description; each one the code reads declared (a
  // misspelt name reads as nil).
  const options = every(code, 'option').map(({ line, rest }) => ({ line, m: /^(\S*)\s*("[^"]*"|\S*)\s*(.*)$/.exec(rest.trim()) }));
  const optionNames = [];
  for (const { line, m: [, option, def, desc] } of options) {
    if (!OPTION_NAME.test(option)) add(line, `@option ${option} isn't a name: letters, digits and _, up to 32, such as city`);
    else if (optionNames.includes(option)) add(line, `@option ${option} is there twice`);
    else if (!def) add(line, `@option ${option} needs its default after the name\n"" for none`);
    else if (!desc) add(line, `@option ${option} needs a few words after its default\nWhat it sets`);
    optionNames.push(option);
  }
  const read = new Map();
  for (const m of body.matchAll(/\boptions\.(\w+)/g)) if (!read.has(m[1])) read.set(m[1], lineAt(body, m.index));
  for (const [option, line] of read) {
    if (!optionNames.includes(option)) add(line, `options.${option} needs a \`@option ${option} <default> <description>\` line`);
  }
  for (const { file, body: inIt } of own) {
    for (const m of inIt.matchAll(/\boptions\.(\w+)/g)) {
      if (optionNames.includes(m[1]) || read.has(m[1])) continue;
      read.set(m[1], 1);
      out.push(...inModule(file, [issue(lineAt(inIt, m.index), `options.${m[1]} needs a \`@option ${m[1]} <default> <description>\` line`, 'library')]));
    }
  }
  if (options.length || read.size) needs(options[0]?.line ?? [...read.values()][0], 'It has options', SINCE.options);
  const webOpen = firstHit(/(?<![.\w])web\s*\.\s*open\b/);
  if (webOpen) needs(webOpen, 'It calls web.open', SINCE.webOpen);
  for (const [ns, names, version] of [
    ['db', 'query|exec|batch|transaction|size|export', SINCE.db],
    ['db', 'load|read', SINCE.setup],
    ['setup', 'step', SINCE.setup],
    ['backup', 'zip|files', SINCE.zip],
    ['files', 'zip', SINCE.zip],
    ['http', 'base64', SINCE.base64],
    ['shader', 'redraw|picture', SINCE.pack],
    ['fmt', 'mono', SINCE.mono],
    ['device', 'vpn', SINCE.vpn],
  ]) {
    const hit = new RegExp(`(?<![.\\w])${ns}\\s*\\.\\s*(${names})\\b`).exec(body);
    if (hit) needs(lineAt(body, hit.index), `It calls ${ns}.${hit[1]}`, version);
  }
  const unlockLimit = firstHit(/(?<![.\w])device\s*\.\s*unlockLimit\b/);
  if (unlockLimit) needs(unlockLimit, 'It calls device.unlockLimit', SINCE.unlockLimit);
  const linkButton = firstHit(/(?<![.\w$])["']?style["']?\s*[:=]\s*["'`]link["'`]/);
  if (linkButton) needs(linkButton, 'It has a link button', SINCE.linkButtons);
  const pageShow = firstHit(PAGE_SHOW);
  if (pageShow) needs(pageShow, 'It calls page.show', SINCE.pages);
  const tapPage = firstHit(TAP_PAGE);
  if (tapPage) needs(tapPage, 'A tap opens its page', SINCE.pages);
  const pageLog = firstHit(PAGE_LOG);
  if (pageLog) needs(pageLog, 'It calls page.log', SINCE.pages);
  // Only beside a page: `pager` may be a name of the code's own elsewhere.
  const pagers = pageShow || pageLog ? [...body.matchAll(PAGE_PAGER)] : [];
  if (pagers.length) needs(lineAt(body, pagers[0].index), 'It uses a page\'s pager', SINCE.pager);
  for (const m of pagers) {
    const word = m[1] === undefined ? null : textIn(m);
    if (word !== null && !PAGERS.includes(word.trim().toLowerCase())) add(lineAt(body, m.index), `pager must be ${PAGERS.join(' or ')}, not '${word}'`);
  }
  const main = pageShow || pageLog ? firstHit(BUTTON_MAIN) : 0;
  if (main) needs(main, 'A page\'s button is its main one', SINCE.main);
  const back = pageShow || pageLog ? firstHit(PAGE_BACK) : 0;
  if (back) needs(back, 'It uses a page\'s back', SINCE.back);
  const timeWord = TIME_WORDS.exec(body);
  if (timeWord) needs(lineAt(body, timeWord.index), `It calls fmt.${timeWord[1]}`, SINCE.pages);

  // Its page: `gui <name>` opens it only for a plugin with an @page line, and runs the plugin with the first
  // line's words, so the code compares the first word with a string of its own (`args[1] == "month"`).
  const pageLine = every(code, 'page')[0];
  const gui = `gui ${name ?? '<name>'}`;
  const pageModule = own.find((m) => PAGE_SHOW.test(m.body));
  const showsPage = pageShow || pageModule;
  if (!pageShow && pageModule && !pageLine) {
    out.push(...inModule(pageModule.file, [issue(lineAt(pageModule.body, PAGE_SHOW.exec(pageModule.body).index), `page.show needs a \`${lang === 'lua' ? '--' : '//'} @page\` line\n${gui} opens the page only with one, and runs the plugin with its words`, 'library')]));
  }
  if (pageShow && !pageLine) {
    add(pageShow, `page.show needs a \`${lang === 'lua' ? '--' : '//'} @page\` line\n${gui} opens the page only with one, and runs the plugin with its words`);
  }
  if (pageLine && !showsPage) add(pageLine.line, `@page needs a page.show call\nWithout one ${gui} has no page to open`);
  const pageWord = pageLine?.rest.trim().split(/\s+/)[0];
  if (showsPage && pageWord) {
    const word = new RegExp(`(?<![\\w-])${pageWord.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}(?![\\w-])`);
    if (![code, ...own.map((m) => m.text)].some((text) => stringsOf(text, lang).some((s) => word.test(s)))) {
      add(pageLine.line, `@page ${pageWord}: the code never reads "${pageWord}"\n${gui} runs the plugin with it to open the page`, 'warning');
    }
  }

  if (pageShow) out.push(...pageIssues(body, lang).map(([line, text]) => issue(line, text, 'library', 'warning')));
  for (const { file, body: inIt } of own) if (PAGE_SHOW.test(inIt)) out.push(...inModule(file, pageIssues(inIt, lang).map(([line, text]) => issue(line, text, 'library', 'warning'))));

  // The hosts it reaches and the service it names (Kolahal 0.5.36). An older Kolahal ignores these lines.
  // Kolahal's editor checks how each line is written ([editorIssues]); the library asks besides for a host
  // with a dot, * alone, and what a service needs.
  const mark = lang === 'lua' ? '--' : '//';
  const connects = every(code, 'connects');
  const hosts = connectsOf(code);
  for (const { line, rest } of connects) {
    for (const h of hostsOf(rest)) {
      if (h !== '*' && isHostPattern(h) && !CONNECTS_HOST.test(h)) add(line, `@connects ${h} isn't a host: such as api.example.com, *.example.com or *\nNo https://, path or port`);
    }
  }
  if (hosts.includes('*') && hosts.length > 1) add(lineOf(code, 'connects'), '@connects * stands alone\nIt covers every host');
  const content = value(code, 'content');
  const ai = hosts.find((h) => AI_HOSTS.includes(h));
  if (ai && content?.toLowerCase() !== 'ai') add(lineOf(code, content ? 'content' : 'connects'), `It reaches ${ai}, an AI service, so it needs a \`${mark} @content ai\` line`);
  if (hosts.some((h) => h !== '*' && !OWN_HOSTS.includes(h))) {
    const unsaid = ['service', 'terms'].filter((n) => !value(code, n));
    if (unsaid.length) add(lineOf(code, 'connects'), `No ${unsaid.map((n) => `@${n}`).join(', ')} line${unsaid.length > 1 ? 's' : ''}\nKolahal's notice names the service and links its terms or privacy page`, 'warning');
  }

  // Kolahal takes `@every off`; a shared script that suggests no timer has no @every line.
  const everyLine = every(code, 'every')[0];
  if (everyLine && parseInterval(everyLine.rest.trim()) === 0) add(everyLine.line, `@every ${everyLine.rest.trim()}: the library takes 15m, 1h or 1d\nOr no @every line`);

  out.push(...sizes(code, sizeOf(code), 'library'));
  return out.sort(byPlace);
}

/** What Kolahal reads from a script's header (ScriptMeta), for people: what it is, how it runs, what it asks for. [modules]: as [readsOf]'s. */
export function scriptHeader(code, modules) {
  const screen = isScreen(code);
  const uses = usesOf(code);
  const reads = readsOf(code, modules);
  const access = accessOf(code, reads);
  const onLines = every(code, 'on').map(({ rest }) => readOn(rest));
  const named = new Set(onLines.flatMap((o) => o.events.map(([e]) => e)));
  const notification = onLines.flatMap((o) => o.events).filter(([e]) => e === 'notification');
  const apps = notification.length && notification.every(([, a]) => a.length)
    ? [...new Set(notification.flatMap(([, a]) => a).filter((a) => PACKAGE.test(a)))] : null;
  const widgetWords = (value(code, 'widget') ?? '').split(/[ \t]/).filter(Boolean);
  const kind = WIDGET_KINDS.includes(widgetWords[0]?.toLowerCase()) ? widgetWords[0].toLowerCase() : null;
  const size = (widgetWords[1] ?? '').toLowerCase().replace('×', 'x');
  const everyMin = screen ? null : parseInterval(value(code, 'every'));
  const at = screen ? [] : [...new Set((value(code, 'at') ?? '').split(/[, ]/).filter((t) => t.trim()).map(normalizeTime).filter(Boolean))].sort();
  return {
    title: value(code, 'title'),
    desc: code.match(new RegExp(`${LINE_START}(--|//)[ \\t]*@desc[ \\t]+(.+)$`, 'm'))?.[2]?.trim() || null,
    author: value(code, 'author'),
    version: value(code, 'version'),
    requires: value(code, 'requires'),
    tags: (value(code, 'tags') ?? '').split(',').map((t) => t.trim().toLowerCase()).filter(Boolean),
    command: has(code, 'command') || screen,
    screen,
    widget: !screen && kind ? { kind, size: WIDGET_SIZES.includes(size) ? size : WIDGET_SIZE_OF[kind] } : null,
    events: screen ? [] : EVENTS.filter((e) => named.has(e)),
    apps: screen ? null : apps,
    every: everyMin || null,
    at,
    notify: has(code, 'notify'),
    uses,
    internet: uses.includes('internet'),
    status: reads.status,
    notifies: reads.notifies,
    hasPage: reads.page,
    access,
    reach: reachOf(code),
    warning: privateWarning(access),
    connects: connectsOf(code),
    service: value(code, 'service'),
    terms: value(code, 'terms'),
    content: CONTENT.includes(value(code, 'content')?.toLowerCase()) ? value(code, 'content').toLowerCase() : 'data',
    secrets: every(code, 'secret').map(({ rest }) => /^(\S+)\s+([^\s,]+(?:\s*,\s*[^\s,]+)*)/.exec(rest.trim()))
      .filter((m) => m && SECRET_NAME.test(m[1]))
      .map(([, n, hosts]) => ({ name: n, hosts: hosts.split(',').map((h) => h.trim().toLowerCase()).filter(Boolean) })),
    // Of two lines with one name, the first counts.
    options: every(code, 'option').map(({ rest }) => optionLine(rest)).filter((o, i, all) => o && all.findIndex((x) => x?.name === o.name) === i)
      .map(({ problem, ...option }) => option),
    shaders: [...new Set(every(code, 'shaders').flatMap(({ rest }) => usesNames(rest)).filter((n) => PACK_NAME.test(n)))],
    web: [...new Set(every(code, 'web').flatMap(({ rest }) => usesNames(rest)).filter((n) => WEB_NAME.test(n)))],
    modules: modulesOf(code),
    data: dataOf(code).slice(0, DATA_FILES_MAX),
    setup: setupOf(code),
    gives: [...new Set(every(code, 'gives').flatMap(({ rest }) => usesNames(rest)).filter((g) => GIVES_NAME.test(g)))].slice(0, GIVES_MAX),
  };
}

/**
 * Checks a script. [name]: its name, as its folder's or file's, without the extension; without one, the
 * library's rules for names are left out. [lang]: "lua" or "js", else read from [fileName] or the code.
 * [api]: { names, namespaces } in that language, to check calls against the API as Kolahal's editor does.
 * [modules]: the texts of its other code files by name, { forecast: "…" }, {} when it has none; without it, only
 * [code] is checked, and a file it names isn't missed.
 * Returns the issues by the "kolahal" and the "library" rules, and what Kolahal reads from the header.
 */
export function checkScript({ name, code, lang, fileName, api, modules } = {}) {
  const l = lang ?? languageOf(fileName, code);
  return {
    lang: l,
    kolahal: [...editorIssues(code, l, api, modules), ...olderKolahalIssues(code, l)].sort(byPlace),
    library: libraryIssues(name, code, l, modules),
    header: scriptHeader(code, modules),
  };
}

/**
 * What is wrong between a plugin's `@shaders` line and [files], the shaders in its folder's shaders/ as { name, bytes }, and
 * between its `@web` line and [web], the files in web/, whose names have their endings: each one named has its file, each
 * file is named, and together they aren't too large. Web files larger than an older Kolahal takes need `@requires`, as more
 * of them do ([libraryIssues]). Each shader itself is [checkShader]'s, with `pack`. The same between its `@data` line and
 * [data], the files in data/, which may be much larger.
 */
export function packIssues(code, files, web = [], data = []) {
  const out = [];
  const together = (list) => list.reduce((n, f) => n + f.bytes, 0);
  const header = scriptHeader(code);
  for (const [line, list, ending, what] of [['shaders', files, '.agsl', 'shaders'], ['web', web, '', 'web files']]) {
    const add = (text) => out.push(issue(lineOf(code, line), text, 'library'));
    const named = header[line];
    for (const n of named) if (!list.some((f) => f.name === n)) add(`@${line} names ${n}, and there is no ${line}/${n}${ending}`);
    for (const f of list) if (!named.includes(f.name)) add(`${line}/${f.name}${ending} isn't on the plugin's @${line} line`);
    const bytes = together(list);
    const most = line === 'web' ? WEB_BYTES : PACK_BYTES;
    if (bytes > most) add(`The ${what} are ${bytes} bytes together\nThe library takes at most ${most}`);
  }
  for (const f of web) if (!f.bytes || f.bytes > WEB_FILE_BYTES) out.push(issue(lineOf(code, 'web'), `web/${f.name} is ${f.bytes} bytes\nA file has 1 to ${WEB_FILE_BYTES}`, 'library'));
  const requires = value(code, 'requires');
  if (!(requires && VERSION.test(requires) && !older(requires, SINCE.webMore))) {
    const large = web.find((f) => f.bytes > WEB_OLD.fileBytes);
    const what = large ? `web/${large.name} is over ${WEB_OLD.fileBytes / 1024} KB`
      : together(web) > WEB_OLD.bytes ? `The web files are over ${WEB_OLD.bytes / 1024} KB together` : null;
    const mark = commentLang(code) === 'js' ? '//' : '--';
    if (what) out.push(issue(lineOf(code, requires ? 'requires' : 'web'), `${what}, so it needs \`${mark} @requires ${SINCE.webMore}\` or newer`, 'library'));
  }
  const add = (text) => out.push(issue(lineOf(code, 'data'), text, 'library'));
  const mb = (n) => n / (1024 * 1024);
  for (const n of header.data) if (!data.some((f) => f.name === n)) add(`@data names ${n}, and there is no data/${n}`);
  for (const f of data) {
    if (!header.data.includes(f.name)) add(`data/${f.name} isn't on the plugin's @data line`);
    if (!f.bytes) add(`data/${f.name} is empty`);
    if (f.bytes > DATA_FILE_BYTES) add(`data/${f.name} is ${f.bytes} bytes\nA data file has at most ${mb(DATA_FILE_BYTES)} MB`);
  }
  if (together(data) > DATA_BYTES) add(`The data files are ${together(data)} bytes together\nA plugin can have at most ${mb(DATA_BYTES)} MB`);
  return out;
}

// ---- shaders --------------------------------------------------------------------------------------------

/** The shader's header, as ShaderMeta reads it: each `// @name value` by its name in lower case, the first of two, with its line. */
function shaderTags(code) {
  const tags = new Map();
  linesOf(code).forEach((line, i) => {
    const m = /^\s*\/\/\s*@([A-Za-z]+)\b[ \t]*(.*)$/.exec(line);
    if (m && !tags.has(m[1].toLowerCase())) tags.set(m[1].toLowerCase(), { value: m[2].trim(), line: i + 1 });
  });
  return tags;
}

/** [code] with its comments made spaces, so offsets and lines stay where they were. */
const uncommented = (code) => code.replace(/\/\/[^\n]*|\/\*[\s\S]*?\*\//g, (c) => c.replace(/[^\n]/g, ' '));

/** As ShaderMeta.uniforms: each uniform [code] declares, with its line. */
function uniformsOf(code) {
  const body = uncommented(code);
  return [...body.matchAll(/(layout\s*\(\s*color\s*\)\s*)?\buniform\s+([A-Za-z_]\w*)\s+([^;]+);/g)]
    .flatMap((m) => m[3].split(',').map((n) => n.trim()).filter(Boolean).map((n) => ({
      name: n.replace(/\[.*/, '').trim(), type: m[2], color: !!m[1], array: n.includes('['), line: lineAt(body, m.index),
    })));
}
const floatsOf = (u) => (u.array ? 0 : FLOATS[u.type] ?? 0);
const toFloat = (s) => (FLOAT.test(s) ? Number(s.replace(/[fFdD]$/, '')) : null);

/** As ShaderParam.read: the parameter the text after `@param` makes, or null when it can't be read. */
export function readParam(text) {
  const m = PARAM_LINE.exec(text.trim());
  if (!m) return null;
  const [, name, values, first, rest] = m;
  const follow = PARAM_FOLLOW.exec(rest)?.[1] ?? null;
  const words = rest.replace(PARAM_FOLLOW, '').trim();
  const title = words || name.replace(/_/g, ' ').replace(/^./, (c) => c.toUpperCase());
  const range = PARAM_RANGE.exec(values);
  if (range) {
    const [min, max] = [Number(range[1]), Number(range[2])];
    const def = toFloat(first);
    if (def === null || min >= max || !(def >= min && def <= max)) return null;
    return { name, title, min, max, default: def, whole: !values.replace('..', '').includes('.') && !first.includes('.'), choices: [], follow };
  }
  const choices = values.split('|');
  if (choices.length < 2 || choices.length > PARAM_CHOICES_MAX) return null;
  if (new Set(choices.map((c) => c.toLowerCase())).size !== choices.length || !choices.every((c) => PARAM_CHOICE.test(c))) return null;
  const def = choices.indexOf(first);
  if (def < 0) return null;
  return { name, title, min: 0, max: choices.length - 1, default: def, whole: true, choices, follow };
}

/** As ShaderParam.range: what a parameter can be, `0..2` or its words. */
export function paramRange(p) {
  if (p.choices.length) return p.choices.join(' · ');
  const text = (v) => (p.whole ? String(Math.round(v)) : v.toFixed(2).replace(/0+$/, '').replace(/\.$/, '').replace(/^-0$/, '0'));
  return `${text(p.min)}..${text(p.max)}`;
}

/** What is wrong with the value a `@follow` names ([ShaderValues.parse]), or null when Kolahal reads one. */
function followProblem(text) {
  const id = [...text.toLowerCase().matchAll(VALUE_ID)].map((m) => m[0]).find((w) => OWN_VALUES.includes(w) || w.includes('.'));
  if (!id) return `it names no value: ${OWN_VALUES.slice(0, 4).join(', ')}, unlocks, screen, away… or a plugin's, such as weather.rain`;
  if (VALUE_GROUPS.includes(id.split('.')[0]) && !OWN_VALUES.includes(id)) return `${id} isn't one of Kolahal's values`;
  return null;
}

/** The header's `@image` lines, in order: their line and what follows `@image`. */
function imageLines(code) {
  const lines = [];
  linesOf(code).forEach((l, i) => {
    const m = /^\s*\/\/\s*@([A-Za-z]+)\b[ \t]*(.*)$/.exec(l);
    if (m && m[1].toLowerCase() === 'image') lines.push({ line: i + 1, text: m[2].trim() });
  });
  return lines;
}

/**
 * As ShaderMeta.image: the photo an `@image` line says ({ name, label, size, required }), or null when it can't be
 * read. Optional unless its last word is `required`.
 */
function readImage(text) {
  const m = IMAGE_LINE.exec(text.trim());
  if (!m) return null;
  const name = m[1];
  if (name === 'content' || name in UNIFORMS || `${name}Size` in UNIFORMS) return null;
  const words = (m[2] ?? '').trim();
  const required = IMAGE_REQUIRED.test(words);
  const label = (required ? words.replace(IMAGE_REQUIRED, '') : words).trim() || name[0].toUpperCase() + name.slice(1);
  return { name, label, size: `${name}Size`, required };
}

/** The header's `@data` lines, in order: their line, what follows `@data`, and the { name, count } it says, or null when it can't be read. */
function dataLines(code) {
  const lines = [];
  linesOf(code).forEach((l, i) => {
    const m = /^\s*\/\/\s*@data\b[ \t]*(.*)$/i.exec(l);
    if (!m) return;
    const text = m[1].trim();
    const [, name, count] = DATA_LINE.exec(text) ?? [];
    const read = name && name !== 'content' && !(name in UNIFORMS) && Number(count) >= 1 && Number(count) <= DATA_NUMBERS_MAX;
    lines.push({ line: i + 1, text, data: read ? { name, count: Number(count) } : null });
  });
  return lines;
}

/** The photo [code]'s first `@image` line says, or null. */
const imageOf = (code) => { const first = imageLines(code)[0]; return first ? readImage(first.text) : null; };

/** As ShaderSuits.read: how well it works over each surface, as `@suits` says ({ dark: 'good' }). What can't be read is left out. */
function readSuits(text) {
  const out = {};
  for (const part of (text ?? '').split(',')) {
    const [surface, fit, ...rest] = part.trim().toLowerCase().split(/\s+/);
    if (['dark', 'light', 'wallpaper', 'apps'].includes(surface) && ['good', 'fair', 'poor'].includes(fit) && !rest.length) out[surface] = fit;
  }
  return out;
}

/** As ShaderMeta: what a shader's header says, and what Kolahal makes of it (ShaderCommands.checkLines). */
export function shaderHeader(code) {
  const tags = shaderTags(code);
  // As ShaderMeta.parse's said: the first name that is there, null when its text is empty.
  const said = (...names) => names.map((n) => tags.get(n)?.value).find((v) => v !== undefined) || null;
  const onceText = said('once');
  const once = onceText !== null && toFloat(onceText) !== null && Number.isFinite(toFloat(onceText)) ? toFloat(onceText) : null;
  const uniforms = uniformsOf(code);
  const params = [];
  for (const m of linesOf(code).map((l) => /^\s*\/\/\s*@([A-Za-z]+)\b[ \t]*(.*)$/.exec(l)).filter((m) => m && m[1].toLowerCase() === 'param')) {
    const p = readParam(m[2].trim());
    if (p && !params.some((q) => q.name === p.name) && params.length < PARAMS_MAX) params.push(p);
  }
  const int = (s) => (/^[-+]?\d+$/.test(s ?? '') ? Number(s) : null);
  const fps = int(tags.get('fps')?.value);
  const settles = toFloat(tags.get('settles')?.value ?? '');
  const animated = tags.has('animated') || once !== null;
  const uses = (n) => uniforms.some((u) => u.name === n);
  // As ShaderClock.Pace.of: a one-off shader is drawn as often as it can be, unless it says, whatever is touched.
  const fpsRead = fps !== null && fps >= 1 && fps <= FPS_MAX ? fps : null;
  const settlesRead = settles !== null && settles >= SETTLES[0] && settles <= SETTLES[1] ? settles : null;
  const pace = once !== null ? { fps: fpsRead ?? FPS_MAX, settles: SETTLES[1], readsTouch: false, onlyAfterTouch: false } : {
    fps: fpsRead ?? FPS,
    settles: settlesRead ?? SETTLES[1],
    readsTouch: uses('touch') || uses('touchAge') || uses('pressed'),
    onlyAfterTouch: animated && uses('touchAge') && !uses('time') && !uses('progress') && settlesRead !== null,
  };
  const seconds = String(pace.settles);
  const touched = Math.max(pace.fps, FPS);
  const image = imageOf(code);
  const data = dataLines(code).map((d) => d.data).filter(Boolean);
  const isImage = (n) => image !== null && (n === image.name || n === image.size);
  return {
    title: said('name', 'title'),
    desc: said('description', 'desc'),
    author: said('author'),
    version: said('version'),
    license: said('license'),
    requires: said('requires'),
    tags: (said('tags') ?? '').split(',').map((t) => t.trim()).filter(Boolean),
    animated,
    once,
    params,
    uniforms,
    image,
    data,
    sets: uniforms.map((u) => u.name).filter((n) => n in UNIFORMS || isImage(n)),
    unset: uniforms.map((u) => u.name).filter((n) => n !== 'content' && !(n in UNIFORMS) && !isImage(n) && !params.some((p) => p.name === n) && !data.some((d) => d.name === n)),
    tilt: uses('tilt'),
    suits: readSuits(said('suits')),
    redrawn: !animated ? null
      : pace.onlyAfterTouch ? `redrawn ${touched} times a second for ${seconds} s after a touch`
        : pace.readsTouch && pace.fps < touched ? `redrawn ${pace.fps} times a second, ${touched} for ${seconds} s after a touch`
          : `redrawn ${pace.fps} times a second`,
  };
}

/** The header's `@param` lines, read or not: their line and what follows `@param`. */
function paramLines(code) {
  const lines = [];
  linesOf(code).forEach((l, i) => {
    const m = /^\s*\/\/\s*@([A-Za-z]+)\b[ \t]*(.*)$/.exec(l);
    if (m && m[1].toLowerCase() === 'param') lines.push({ line: i + 1, text: m[2].trim() });
  });
  return lines;
}

/** What keeps a shader from being used (ShaderMeta.problems), and the header lines it leaves out (.warnings), in Kolahal's words. */
function shaderAppIssues(code) {
  const out = [];
  const add = (line, text, level = 'error') => out.push(issue(line, text, 'kolahal', level));
  if (sizeOf(code) > MAX_BYTES) add(1, `the file is larger than ${MAX_BYTES / 1024} KB`);
  const all = uniformsOf(code);
  if (!all.some((u) => u.name === 'content' && u.type === 'shader' && !u.array)) add(1, 'it needs \'uniform shader content;\', the surface it draws over');
  const image = imageOf(code);
  for (const u of all) {
    if (u.name === 'content') continue;
    const count = UNIFORMS[u.name];
    const declared = `${u.type}${u.array ? '[]' : ''}`;
    if (image && u.name === image.name) { if (u.type !== 'shader' || u.array) add(u.line, `'${u.name}' must be a shader, not ${declared}`); }
    else if (image && u.name === image.size) { if (floatsOf(u) !== 2) add(u.line, `'${u.name}' must be a float2, not ${declared}`); }
    else if (u.type === 'shader') add(u.line, `'${u.name}': the only shader inputs are content and a photo's ('// @image ${u.name} Photo')`);
    else if (count !== undefined && floatsOf(u) !== count) add(u.line, `'${u.name}' must be a ${count === 1 ? 'float' : `float${count}`}, not ${u.type}${u.array ? '[]' : ''}`);
  }
  if (image) {
    const at = imageLines(code)[0].line;
    if (!all.some((u) => u.name === image.name)) add(at, `'@image ${image.name}' needs 'uniform shader ${image.name};', the photo`);
    if (!all.some((u) => u.name === image.size)) add(at, `'@image ${image.name}' needs 'uniform float2 ${image.size};', its size`);
  }
  const lines = paramLines(code);
  if (lines.length > PARAMS_MAX) add(lines[PARAMS_MAX].line, `it has ${lines.length} parameters, and can have ${PARAMS_MAX}`);
  const seen = new Set();
  for (const { line, text } of lines) {
    const p = readParam(text);
    if (!p) { add(line, `'@param ${text}' can't be read: write '@param amount 0.0..2.0 = 1.0 Title' or '@param shape a|b = a Title'`); continue; }
    if (p.name in UNIFORMS || p.name === 'content' || (image && (p.name === image.name || p.name === image.size))) add(line, `'${p.name}' can't be a parameter: Kolahal sets it`);
    else if (seen.has(p.name)) add(line, `the parameter '${p.name}' is there twice`);
    else if (!all.some((u) => u.name === p.name && floatsOf(u) === 1)) add(line, `the parameter '${p.name}' needs 'uniform float ${p.name};'`);
    seen.add(p.name);
  }
  // The numbers a plugin gives: each line needs its array, of that size.
  const data = dataLines(code);
  if (data.length > DATA_MAX) add(data[DATA_MAX].line, `it has ${data.length} @data lines, and can have ${DATA_MAX}`);
  const given = new Set();
  for (const { line, text, data: d } of data) {
    if (!d) { add(line, `'@data ${text}' can't be read: write '@data electrons 8', a name that Kolahal doesn't set and 1 to ${DATA_NUMBERS_MAX} numbers`); continue; }
    if (given.has(d.name) || seen.has(d.name)) add(line, `'${d.name}' is there twice`);
    else if (!new RegExp(`\\buniform\\s+float\\s+${d.name}\\s*\\[\\s*${d.count}\\s*\\]\\s*;`).test(uncommented(code))) {
      add(line, `'@data ${d.name}' needs 'uniform float ${d.name}[${d.count}];'`);
    }
    given.add(d.name);
  }
  // The header's lines that can't be read: left out, and the shader works without them.
  const tags = shaderTags(code);
  const quoted = (n, s) => (s ? `'@${n} ${s}'` : `'@${n}'`);
  const fps = tags.get('fps');
  if (fps && !(/^[-+]?\d+$/.test(fps.value) && Number(fps.value) >= 1 && Number(fps.value) <= FPS_MAX)) add(fps.line, `${quoted('fps', fps.value)}: write a whole number from 1 to ${FPS_MAX}`, 'warning');
  const settles = tags.get('settles');
  const s = settles && toFloat(settles.value);
  if (settles && !(s !== null && s >= SETTLES[0] && s <= SETTLES[1])) add(settles.line, `${quoted('settles', settles.value)}: write the seconds, from ${SETTLES[0]} to ${SETTLES[1]}`, 'warning');
  const still = tags.get('still');
  const t = still && toFloat(still.value);
  if (still && !(t !== null && t >= 0 && t <= STILL_MAX)) add(still.line, `${quoted('still', still.value)}: write the seconds, from 0 to ${STILL_MAX}`, 'warning');
  const images = imageLines(code);
  if (images.length && !image) add(images[0].line, `${quoted('image', images[0].text)}: write '@image photo Photo', a name that Kolahal doesn't set, then a label`, 'warning');
  for (const { line, text } of images.slice(1)) add(line, `${quoted('image', text)}: a shader takes one photo, so this line is left out`, 'warning');
  return out.sort((a, b) => a.line - b.line);
}

/**
 * What this repository asks of a shader it shares, besides what keeps Kolahal from using it ([shaderAppIssues]).
 * [pack]: a plugin brings it. It has the plugin's author, version, license and @requires, and no one picks a photo for it.
 */
function shaderLibraryIssues(name, code, pack) {
  const out = [];
  const add = (line, text, level) => out.push(issue(line, text, 'library', level));
  if (pack) {
    if (!PACK_NAME.test(name)) add(1, `${name} isn't a name the library takes\nSmall letters, digits and -, at most 40, starting with a letter or digit`);
  } else if (name !== undefined && name !== null) {
    if (!SHADER_NAME.test(name)) add(1, `${name} isn't a name the library takes\nSmall letters, digits, - and _, at most 40, starting with a letter or digit`);
    if (SHADER_WORDS.includes(name)) add(1, `${name} is a word of the shader command`);
    if (name.startsWith('template-')) add(1, `${name}: template-… names are for the templates that come with Kolahal`);
  }
  out.push(...oddBreaks(code, 'library'));
  const tags = shaderTags(code);
  const said = (...names) => names.map((n) => tags.get(n)?.value).find((v) => v) ?? null;
  const missing = (pack ? SHADER_REQUIRED.slice(0, 1) : SHADER_REQUIRED).filter((names) => !said(...names)).map((names) => `@${names[0]}`);
  if (missing.length) add(1, `No ${missing.join(', ')} line${missing.length > 1 ? 's' : ''}\n${pack ? 'A shader that a plugin brings needs @name' : 'The library needs @name, @description, @author, @version, @license and @requires'}`);
  const version = said('version');
  if (version && !VERSION.test(version)) add(tags.get('version').line, `@version ${version} isn't a version: numbers like 1.2`);
  const requires = said('requires');
  if (requires && (!VERSION.test(requires) || older(requires, SHADERS_SINCE))) add(tags.get('requires').line, `@requires ${requires}: ${SHADERS_SINCE} or newer\nThe first Kolahal with shaders`);
  const params = paramLines(code).length;
  if (params > PARAMS_OLD_MAX && requires && VERSION.test(requires) && older(requires, PARAMS_SINCE)) {
    add(tags.get('requires').line, `It has ${params} parameters, so it needs \`// @requires ${PARAMS_SINCE}\` or newer\nKolahal before ${PARAMS_SINCE} takes up to ${PARAMS_OLD_MAX}, and refuses a shader with more`);
  }
  const image = imageOf(code);
  if (image && requires && VERSION.test(requires) && older(requires, IMAGE_SINCE)) {
    add(tags.get('requires').line, `It has an @image line, so it needs \`// @requires ${IMAGE_SINCE}\` or newer\nKolahal before ${IMAGE_SINCE} refuses its photo's uniform`);
  }
  if (image && pack) add(imageLines(code)[0].line, 'A shader that a plugin brings can\'t have an @image line\nPeople pick a photo in the Shaders tab, which doesn\'t list it');
  const header = shaderHeader(code);
  if (header.data.length && requires && VERSION.test(requires) && older(requires, SINCE.pack)) {
    add(tags.get('requires').line, `It has an @data line, so it needs \`// @requires ${SINCE.pack}\` or newer`);
  }
  if (requires && VERSION.test(requires) && older(requires, TURN_SINCE) && header.uniforms.some((u) => u.name === 'turn')) {
    add(tags.get('requires').line, `It reads turn, so it needs \`// @requires ${TURN_SINCE}\` or newer\nKolahal before ${TURN_SINCE} draws it, but a finger doesn't turn it`);
  }
  linesOf(code).forEach((l, i) => {
    const m = /^\s*\/\/\s*@([A-Za-z]+)\b[ \t]*(.*)$/.exec(l);
    const p = m && m[1].toLowerCase() === 'param' && readParam(m[2].trim());
    const problem = p && p.follow && followProblem(p.follow);
    if (problem) add(i + 1, `@param ${p.name} @follow ${p.follow}: ${problem}\nKolahal leaves it out`, 'warning');
  });
  for (const u of header.uniforms) {
    if (u.name === 'content' || header.params.some((p) => p.name === u.name) || header.data.some((d) => d.name === u.name)) continue;
    if (image && (u.name === image.name || u.name === image.size)) continue;
    if (!(u.name in UNIFORMS) && u.type !== 'shader') add(u.line, `uniform ${u.name}: Kolahal doesn't set it, so it stays 0\nMake it a const, or a @param`);
    if (u.color && floatsOf(u) < 3) add(u.line, `uniform ${u.name}: layout(color) needs three or four numbers`);
  }
  const time = header.uniforms.find((u) => u.name === 'time');
  if (time && !header.animated) add(time.line, 'It reads time, which only moves in a shader with // @animated (or @once)');
  if (!/\bhalf4\s+main\s*\(|\bfloat4\s+main\s*\(|\bvec4\s+main\s*\(/.test(uncommented(code))) add(1, 'It needs a half4 main(float2 xy) function');
  // Its size is Kolahal's rule (shaderAppIssues).
  out.push(...sizes(code, 0, 'library'));
  return out.sort((a, b) => a.line - b.line);
}

/**
 * Checks a shader, as [checkScript] a script. [name]: its file's name without `.agsl`; without one, the rules for names are
 * left out. [pack]: a plugin brings it ([shaderLibraryIssues]).
 */
export function checkShader({ name, code, pack = false } = {}) {
  return {
    lang: 'agsl',
    kolahal: shaderAppIssues(code),
    library: shaderLibraryIssues(name, code, pack),
    header: shaderHeader(code),
  };
}

/** An issue in one line, for a terminal or a GitHub annotation: its hints after its first line, as sentences. */
export const oneLine = (x) => x.text.split('\n').map((s, i) => (i ? s.replace(/^./, (c) => c.toUpperCase()) : s)).join('. ');
