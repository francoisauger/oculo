// Oculo (0.15.0): hands a FAKE key to the AI key screen of an EMULATOR, exactly as the phone page does (same sealing
// bundle, same request), without scanning the QR code. For the demo and tests with scripts/ai/gemini-stub.mjs.
//
//   node scripts/ai/pair-emulator.mjs --serial emulator-5600 [--key-file <file>]
//
// The key screen must show its QR code (Settings › System › AI key › Add a key). The pairing is read from dumpsys
// (adb shell only; never in logcat). Refuses any serial that is not « emulator-NNNN ». Default key: a fake test value.
// A key is never taken from the command line.
import { execFileSync } from 'node:child_process';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
import vm from 'node:vm';

const here = dirname(fileURLToPath(import.meta.url));
const args = Object.fromEntries(process.argv.slice(2).reduce((a, v, i, all) => (v.startsWith('--') ? [...a, [v.slice(2), all[i + 1]]] : a), []));
const serial = args.serial || '';
if (!/^emulator-\d+$/.test(serial)) {
  console.error('emulators only: --serial emulator-NNNN');
  process.exit(2);
}
const key = args['key-file'] ? readFileSync(args['key-file'], 'utf8').trim() : 'FAKE-oculo-emulator-key-0000000000demo';
const adb = (...a) => execFileSync('adb', ['-s', serial, ...a], { encoding: 'utf8' });

const info = adb('shell', 'dumpsys', 'activity', 'com.francoisauger.oculo/com.liskovsoft.smartyoutubetv2.tv.oculo.ai.OculoAiKeyActivity', 'oculo-pairing');
const line = info.split('\n').find((l) => l.includes('url=')) || '';
const kv = Object.fromEntries(line.trim().split(/\s+/).map((p) => p.split('=')).filter((p) => p.length === 2));
if (!kv.url) {
  console.error('no pairing running: open Settings › System › AI key › Add a key first');
  process.exit(1);
}
const tvPort = new URL(kv.url).port;
const hostPort = 18737;
try { adb('emu', 'redir', 'del', `tcp:${hostPort}`); } catch (e) { /* none yet */ }
adb('emu', 'redir', 'add', `tcp:${hostPort}:${tvPort}`);

const bundle = readFileSync(join(here, '../../common/src/main/assets/oculo/keys/seal.js'), 'utf8');
const sandbox = { window: {}, btoa, atob, crypto: globalThis.crypto, Uint8Array, TextEncoder };
vm.runInNewContext(bundle, sandbox);
const box = sandbox.window.OculoSeal.seal(kv.pub, kv.session, JSON.stringify({ v: 1, code: kv.code, name: kv.name, key }));

const res = await fetch(`http://127.0.0.1:${hostPort}/k`, { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify(box) });
const out = await res.json();
console.log(out.ok ? `saved on the emulator: ${out.hint}` : `refused: ${JSON.stringify(out)}`);
