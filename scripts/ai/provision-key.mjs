// Oculo: hands a real API key to the AI key screen of a TV from this Mac, without scanning the QR code, exactly as
// the phone page does (same sealing bundle, same request).
//
//   node scripts/ai/provision-key.mjs --serial <adb serial> [--slot main|voice] [--provider gemini|openai|anthropic|openrouter]
//                                     [--key-file <file>] [--field api_key]
//
// On the TV: Settings › AI › AI key (slot main) or Voice key (slot voice) › Add a key, choose the service: the QR code
// is then on screen. The pairing (its slot and service) is read from dumpsys (adb shell only); with --slot or
// --provider the script refuses a pairing that is for another slot or service, so a key never lands in the wrong place.
// The key comes from a file (default ~/.config/chuck/<provider>.json, field api_key; or a plain text file), never from
// the command line, and is never printed.
import { execFileSync } from 'node:child_process';
import { readFileSync } from 'node:fs';
import { homedir } from 'node:os';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
import vm from 'node:vm';

const here = dirname(fileURLToPath(import.meta.url));
const arg = (n, d) => { const i = process.argv.indexOf(n); return i > 0 && process.argv[i + 1] ? process.argv[i + 1] : d; };
const PROVIDERS = ['gemini', 'openai', 'anthropic', 'openrouter'];
const PREFIX = { anthropic: 'sk-ant-', openrouter: 'sk-or-', gemini: 'AIza', openai: 'sk-' };
const serial = arg('--serial');
const wantSlot = arg('--slot');
const wantProvider = arg('--provider');
if (!serial || (wantSlot && !['main', 'voice'].includes(wantSlot)) || (wantProvider && !PROVIDERS.includes(wantProvider))) {
  console.error('usage: --serial <adb serial> [--slot main|voice] [--provider gemini|openai|anthropic|openrouter] [--key-file <file>] [--field api_key]');
  process.exit(2);
}
const adb = (...a) => execFileSync(process.env.ADB || 'adb', ['-s', serial, ...a], { encoding: 'utf8' });

const info = adb('shell', 'dumpsys', 'activity', 'com.francoisauger.oculo/com.liskovsoft.smartyoutubetv2.tv.oculo.ai.OculoAiKeyActivity', 'oculo-pairing');
const line = info.split('\n').find((l) => l.includes('url=')) || '';
const kv = Object.fromEntries(line.trim().split(/\s+/).map((p) => [p.slice(0, p.indexOf('=')), p.slice(p.indexOf('=') + 1)]).filter((p) => p[0]));
if (!kv.url) { console.error('no pairing running: on the TV, open Settings › AI › AI key › Add a key and choose the service first'); process.exit(1); }
const slot = kv.name;
const provider = kv.provider || 'gemini'; // a 0.15.0 TV: Gemini, its only service
if (wantSlot && wantSlot !== slot) { console.error(`the TV is waiting for the ${slot} key, not ${wantSlot}`); process.exit(1); }
if (wantProvider && wantProvider !== provider) { console.error(`the TV is waiting for a ${provider} key, not ${wantProvider}: go back on the TV and choose ${wantProvider}`); process.exit(1); }

const raw = readFileSync(arg('--key-file', `${homedir()}/.config/chuck/${provider}.json`), 'utf8').trim();
let key = raw;
try { key = String(JSON.parse(raw)[arg('--field', 'api_key')] || '').trim(); } catch (e) { /* plain text file */ }
if (!key) { console.error('no key in that file'); process.exit(2); }
const looks = Object.entries(PREFIX).find(([, p]) => key.startsWith(p))?.[0];
if (looks && looks !== provider) { console.error(`that key looks like a ${looks} key, but the TV is waiting for a ${provider} key`); process.exit(1); }

const bundle = readFileSync(join(here, '../../common/src/main/assets/oculo/keys/seal.js'), 'utf8');
const sandbox = { window: {}, btoa, atob, crypto: globalThis.crypto, Uint8Array, TextEncoder };
vm.runInNewContext(bundle, sandbox);
const box = sandbox.window.OculoSeal.seal(kv.pub, kv.session, JSON.stringify({ v: 1, code: kv.code, name: kv.name, key }));
const res = await fetch(new URL('/k', kv.url), { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify(box) });
const out = await res.json();
console.log(out.ok ? `saved on the TV (${slot} key, ${provider}): ${out.hint}` : `refused: ${JSON.stringify(out)}`);
