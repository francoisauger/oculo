// node build.mjs: writes common/src/main/assets/oculo/keys/seal.js (one IIFE, window.OculoSeal),
// inlined by the TV into the pairing page it serves.
// Rebuild after changing seal-entry.mjs or the pinned versions in package.json (npm ci first).
import { build } from 'esbuild';
import { readFileSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';

const here = dirname(fileURLToPath(import.meta.url));
const out = join(here, '../../common/src/main/assets/oculo/keys/seal.js');
const versions = ['curves', 'ciphers', 'hashes']
  .map((p) => `@noble/${p} ${JSON.parse(readFileSync(join(here, `node_modules/@noble/${p}/package.json`), 'utf8')).version}`)
  .join(', ');
const r = await build({
  entryPoints: [join(here, 'seal-entry.mjs')],
  bundle: true,
  minify: true,
  format: 'iife',
  target: 'es2020',
  write: false,
  legalComments: 'none',
});
const banner = `/*! Oculo pairing seal (tools/keys-web). Bundles ${versions} by Paul Miller (MIT, https://paulmillr.com/noble). */\n`;
writeFileSync(out, banner + r.outputFiles[0].text);
console.log(`wrote ${out} (${r.outputFiles[0].text.length} bytes; ${versions})`);
