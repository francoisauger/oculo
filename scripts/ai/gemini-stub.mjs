// Oculo (0.15.0): a local stand-in for the Gemini API, for the emulator demo and tests of the AI features without any
// real call (no key, nothing billed). The app reaches it from the emulator at http://10.0.2.2:<port>/v1beta once a
// DEBUGGABLE build is told so (OCULO.md « AI key, voice and smart search », « Emulator demo »):
//
//   node scripts/ai/gemini-stub.mjs [--port 8799] [--delay 0] [--fail none|timeout|401|429|500|garbage]
//   printf 'baseUrl=http://10.0.2.2:8799/v1beta\n' > /tmp/p && adb -s emulator-5600 push /tmp/p /data/local/tmp/oculo-ai-debug.properties
//
// Answers: GET /v1beta/models (the key check) = 200; generateContent with audio (speech-to-text) = the transcript of
// STUB_TRANSCRIPT; generateContent with text (smart search) = a canned answer (the Indiana Jones request gives the
// Harrison Ford one), else the request's words as the query. The canned film is test data, not a fact checked here.
// The key header is checked for presence only and never printed.
import http from 'node:http';

const args = Object.fromEntries(process.argv.slice(2).reduce((a, v, i, all) => (v.startsWith('--') ? [...a, [v.slice(2), all[i + 1]]] : a), []));
const port = Number(args.port || 8799);
const delay = Number(args.delay || 0);
const failMode = args.fail || 'none';
const transcript = process.env.STUB_TRANSCRIPT || 'trouve-moi la bande-annonce du dernier film de l\'acteur principal d\'Indiana Jones';

function smartAnswer(userText) {
  const m = /Request: « ([\s\S]*?) »/.exec(userText);
  const request = m ? m[1] : userText;
  const fr = /App language: fr/.test(userText);
  if (/indiana jones/i.test(request)) {
    return fr
      ? { query: 'Captain America Brave New World bande-annonce officielle', understood: 'Harrison Ford — Captain America: Brave New World, bande-annonce', title: 'Captain America: Brave New World', channel: '' }
      : { query: 'Captain America Brave New World official trailer', understood: 'Harrison Ford — Captain America: Brave New World, official trailer', title: 'Captain America: Brave New World', channel: '' };
  }
  return { query: request, understood: request, title: '', channel: '' };
}

function reply(res, status, obj) {
  const body = typeof obj === 'string' ? obj : JSON.stringify(obj);
  res.writeHead(status, { 'content-type': 'application/json' });
  res.end(body);
}

http.createServer((req, res) => {
  const chunks = [];
  req.on('data', (c) => chunks.push(c));
  req.on('end', () => {
    const hasKey = !!req.headers['x-goog-api-key'];
    const t0 = Date.now();
    const finish = () => {
      if (!hasKey) return reply(res, 401, { error: { message: 'no key' } });
      if (req.method === 'GET' && req.url.startsWith('/v1beta/models')) {
        console.log(`${new Date().toISOString()} key check -> 200`);
        return reply(res, 200, { models: [{ name: 'models/stub' }] });
      }
      const mm = /^\/v1beta\/models\/([^:]+):generateContent$/.exec(req.url);
      if (req.method !== 'POST' || !mm) return reply(res, 404, { error: { message: 'not found' } });
      if (failMode === 'timeout') return; // never answers
      if (['401', '429', '500'].includes(failMode)) return reply(res, Number(failMode), { error: { message: `stub ${failMode}` } });
      let body = {};
      try { body = JSON.parse(Buffer.concat(chunks).toString('utf8')); } catch (e) { return reply(res, 400, { error: { message: 'bad json' } }); }
      const parts = body.contents?.[0]?.parts || [];
      const audio = parts.find((p) => p.inlineData);
      let text;
      let kind;
      if (audio) {
        kind = `speech-to-text (${Math.round(audio.inlineData.data.length * 3 / 4 / 1024)} kB of audio)`;
        text = JSON.stringify({ text: transcript });
      } else {
        kind = `smart search (google search: ${!!body.tools?.find((t) => t.googleSearch)})`;
        text = JSON.stringify(smartAnswer(parts.map((p) => p.text || '').join('\n')));
      }
      if (failMode === 'garbage') text = 'Sorry, I cannot help with that.';
      console.log(`${new Date().toISOString()} ${mm[1]} ${kind} -> 200 in ${Date.now() - t0} ms`);
      reply(res, 200, {
        candidates: [{ content: { parts: [{ text }] }, finishReason: 'STOP', groundingMetadata: audio ? undefined : { webSearchQueries: ['stub search'] } }],
        usageMetadata: { promptTokenCount: audio ? 1650 : 820, candidatesTokenCount: 48, thoughtsTokenCount: audio ? 0 : 96 },
      });
    };
    setTimeout(finish, delay);
  });
}).listen(port, '127.0.0.1', () => console.log(`gemini stub on http://127.0.0.1:${port}/v1beta (emulator: http://10.0.2.2:${port}/v1beta), fail=${failMode}, delay=${delay} ms`));
