// Kolahal's plugins and shaders are in their own repository, kolahal-scripts. This keeps the app's copies of them:
//
// - app/src/shared/scripts/<name>.lua or .js and app/src/shared/shaders/<name>.agsl: every shared plugin and shader, for
//   the tests only (app/build.gradle.kts), so each is checked against this version of the app. Never in the app.
// - app/src/shared/source.json: the branch and commit they came from, and the SHA-256 of each file.
// - app/src/main/assets/shaders-1.15.zip, the box: the shaders that came with Kolahal until 1.15 (BOX), which an update
//   from it writes as the person's own files. In the app.
//
//   node tools/copy-shared.mjs <checkout>   copy them from a kolahal-scripts checkout, on the branch named after the
//                                           app's next version. It must have no uncommitted changes
//   node tools/copy-shared.mjs --check      exit 1 when a copy was changed here, or isn't the file on GitHub now, on the
//                                           branch it came from (main, once that is gone)
//
// The same files give the same bytes: the box has its files in the order of their names, with one fixed time. Another
// Node.js may pack them differently, so a box that already holds the right files is left as it is.
//
// The copies are renewed when a release is prepared (docs/release/README.org). Plugins and shaders change without the
// app, so no workflow runs --check: a push to kolahal-scripts never fails a build here. When GitHub can't be reached, it
// says so and goes on. KOLAHAL_SHARED_OFFLINE=1 checks only for changes made here. Needs git and Node.js 22.2 or newer.
import { createHash } from 'node:crypto';
import { execFileSync } from 'node:child_process';
import { existsSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { basename, dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { crc32, deflateRawSync, inflateRawSync } from 'node:zlib';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const REPO = 'mtwabpin/kolahal-scripts';
const SHARED = join(root, 'app/src/shared');
const SOURCE = join(SHARED, 'source.json');
const BOX_FILE = join(root, 'app/src/main/assets/shaders-1.15.zip');

// The shaders that came with Kolahal 1.15. The list is closed: a shader shared later doesn't go in the box.
const BOX = [
	'aura', 'aurora', 'blossom', 'breath', 'candle', 'cherry-fall', 'clockwork', 'comet', 'contour', 'crt', 'day-ring',
	'dunes', 'dusk', 'eink', 'fireflies', 'flurries', 'foil', 'frost', 'graph', 'hearts', 'hearts-bounce',
	'hearts-falling', 'hearts-fireworks', 'hearts-fountain', 'hearts-poppers', 'hearts-stream', 'hourglass', 'ink',
	'kintsugi', 'koi', 'lamp', 'lanterns', 'lcd', 'leaf-fall', 'lighthouse', 'mandala', 'meadow', 'mountains', 'night',
	'northern-lights', 'paper', 'paper-boats', 'photo-frame', 'plant-shadow', 'pond', 'pulse', 'rain', 'rain-eaves',
	'rain-valley', 'rain-window', 'record', 'riso', 'scan-line', 'seismograph', 'snowfall', 'spill', 'stained-glass',
	'starry', 'trace', 'trails', 'windows', 'woods',
];

const sha256 = (bytes) => createHash('sha256').update(bytes).digest('hex');
const gitIn = (dir, ...args) => execFileSync('git', ['-C', dir, ...args], { encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'] });
const fail = (text) => {
	console.error(text);
	process.exit(1);
};

/** The shared plugins and shaders committed in [checkout], by their path in app/src/shared. What a plugin brings (its shaders and web folders) isn't among them. */
function sharedIn(checkout) {
	const files = new Map();
	for (const path of gitIn(checkout, 'ls-files', 'scripts', 'shaders').split('\n').sort()) {
		const m = /^(scripts|shaders)\/([a-z0-9_-]+)\/\2\.(lua|js|agsl)$/.exec(path);
		if (m) files.set(`${m[1]}/${m[2]}.${m[3]}`, readFileSync(join(checkout, path)));
	}
	return files;
}

/** The files of the box, by name, out of the shared [files]. */
function boxOf(files) {
	const missing = BOX.filter((name) => !files.has(`shaders/${name}.agsl`));
	if (missing.length) fail(`No shader ${missing.join(', ')} there\nThe box needs every shader that came with Kolahal 1.15`);
	return new Map(BOX.map((name) => [`${name}.agsl`, files.get(`shaders/${name}.agsl`)]));
}

/** A zip of [files], in their order, each with the time 1 January 1980 0:00, the first a zip can say. */
function zip(files) {
	const DATE = 0x21;
	const parts = [];
	const directory = [];
	let offset = 0;
	for (const [name, bytes] of files) {
		const packed = deflateRawSync(bytes, { level: 9 });
		// What a file's own header and its line in the directory share: version, flags, deflate, time, date, CRC, sizes, name length.
		const shared = Buffer.alloc(26);
		shared.writeUInt16LE(20, 0);
		shared.writeUInt16LE(8, 4);
		shared.writeUInt16LE(DATE, 8);
		shared.writeUInt32LE(crc32(bytes), 10);
		shared.writeUInt32LE(packed.length, 14);
		shared.writeUInt32LE(bytes.length, 18);
		shared.writeUInt16LE(Buffer.byteLength(name), 22);
		const local = Buffer.concat([Buffer.from('PK\x03\x04', 'latin1'), shared, Buffer.from(name), packed]);
		const tail = Buffer.alloc(14);
		tail.writeUInt32LE(offset, 10);
		directory.push(Buffer.concat([Buffer.from('PK\x01\x02', 'latin1'), Buffer.from([20, 0]), shared, tail, Buffer.from(name)]));
		parts.push(local);
		offset += local.length;
	}
	const list = Buffer.concat(directory);
	const end = Buffer.alloc(22);
	end.write('PK\x05\x06', 0, 'latin1');
	end.writeUInt16LE(files.size, 8);
	end.writeUInt16LE(files.size, 10);
	end.writeUInt32LE(list.length, 12);
	end.writeUInt32LE(offset, 16);
	return Buffer.concat([...parts, list, end]);
}

/** The files in a zip that [zip] made, by name. */
function unzip(bytes) {
	const files = new Map();
	let at = 0;
	while (bytes.readUInt32LE(at) === 0x04034b50) {
		const packed = bytes.readUInt32LE(at + 18);
		const name = at + 30;
		const data = name + bytes.readUInt16LE(at + 26) + bytes.readUInt16LE(at + 28);
		files.set(bytes.toString('utf8', name, name + bytes.readUInt16LE(at + 26)), inflateRawSync(bytes.subarray(data, data + packed)));
		at = data + packed;
	}
	return files;
}

/** Whether the box in the app holds [files], in their order. */
function boxHolds(files) {
	if (!existsSync(BOX_FILE)) return false;
	try {
		const there = [...unzip(readFileSync(BOX_FILE))];
		const wanted = [...files];
		return there.length === wanted.length && there.every(([name, bytes], i) => name === wanted[i][0] && bytes.equals(wanted[i][1]));
	} catch {
		return false;
	}
}

/** The names that [a] and [b], two { path: SHA-256 }, don't have alike. */
const differing = (a, b) => [...new Set([...Object.keys(a), ...Object.keys(b)])].filter((path) => a[path] !== b[path]).sort();
const hashes = (files) => Object.fromEntries([...files].map(([path, bytes]) => [path, sha256(bytes)]));
const some = (paths) => paths.slice(0, 10).join('\n') + (paths.length > 10 ? `\nand ${paths.length - 10} more` : '');

function check() {
	const source = JSON.parse(readFileSync(SOURCE, 'utf8'));
	const here = new Map(['scripts', 'shaders'].flatMap((dir) =>
		readdirSync(join(SHARED, dir)).sort().map((file) => [`${dir}/${file}`, readFileSync(join(SHARED, dir, file))])));
	const again = 'Change it in kolahal-scripts, then run node tools/copy-shared.mjs with a checkout of it';
	const changed = differing(hashes(here), source.files);
	if (changed.length) fail(`Changed in app/src/shared:\n${some(changed)}\n${again}`);
	if (!boxHolds(boxOf(here))) fail(`${basename(BOX_FILE)} doesn't hold the shaders of app/src/shared\n${again}`);
	if (process.env.KOLAHAL_SHARED_OFFLINE) return;

	const url = `https://github.com/${REPO}.git`;
	const tmp = mkdtempSync(join(tmpdir(), 'copy-shared-'));
	try {
		let branch;
		try {
			const there = gitIn(root, 'ls-remote', '--heads', url, source.branch);
			branch = there.trim() ? source.branch : 'main';
			gitIn(root, 'clone', '-q', '--depth', '1', '--branch', branch, url, join(tmp, 'repo'));
		} catch (e) {
			console.log(`${REPO} on GitHub couldn't be read: ${String(e.stderr || e.message).trim()}\nThe copies weren't compared with it`);
			return;
		}
		const other = differing(source.files, hashes(sharedIn(join(tmp, 'repo'))));
		if (other.length) {
			process.exitCode = 1;
			console.error(`Not as on ${REPO}'s ${branch}:\n${some(other)}\nRun node tools/copy-shared.mjs with a checkout of that branch`);
			return;
		}
		console.log(`app/src/shared and ${basename(BOX_FILE)} are ${REPO}'s ${branch}`);
	} finally {
		rmSync(tmp, { recursive: true, force: true });
	}
}

function copy(checkout) {
	const git = (...args) => gitIn(checkout, ...args).trim();
	const uncommitted = git('status', '--porcelain');
	if (uncommitted) fail(`${checkout} has changes that aren't committed:\n${uncommitted}\nCommit them first: the copy says which commit it is of`);
	const branch = git('branch', '--show-current');
	if (!branch) fail(`${checkout} is on no branch\nCheck out the branch of the app's next version: --check compares the copy with it`);
	const files = sharedIn(checkout);
	const box = boxOf(files);
	for (const dir of ['scripts', 'shaders']) {
		rmSync(join(SHARED, dir), { recursive: true, force: true });
		mkdirSync(join(SHARED, dir), { recursive: true });
	}
	for (const [path, bytes] of files) writeFileSync(join(SHARED, path), bytes);
	const commit = git('rev-parse', 'HEAD');
	writeFileSync(SOURCE, JSON.stringify({ repo: REPO, branch, commit, files: hashes(files) }, null, '\t') + '\n');
	if (!boxHolds(box)) writeFileSync(BOX_FILE, zip(box));
	const count = (dir) => [...files.keys()].filter((path) => path.startsWith(`${dir}/`)).length;
	console.log(`Copied ${count('scripts')} plugins and ${count('shaders')} shaders of ${branch} (${commit.slice(0, 12)})`);
	console.log(`${basename(BOX_FILE)}: ${box.size} shaders, ${readFileSync(BOX_FILE).length} bytes`);
}

const args = process.argv.slice(2);
if (args.length !== 1 || (args[0].startsWith('--') && args[0] !== '--check')) {
	fail('Usage: node tools/copy-shared.mjs <a kolahal-scripts checkout>\n       node tools/copy-shared.mjs --check');
}
if (args[0] === '--check') check();
else copy(resolve(args[0]));
