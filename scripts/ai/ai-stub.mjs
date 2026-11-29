// Oculo (0.15.0 for Gemini, every provider since 0.16.0): a local stand-in for the AI services, for the emulator demo
// and tests of the AI features without any real call (no key, nothing billed). A DEBUGGABLE build sends every call
// there once told so (OCULO.md « AI key, voice and smart search », « Emulator demo »):
//
//   node scripts/ai/ai-stub.mjs [--port 8799] [--delay 0] [--fail none|timeout|401|402|429|500|garbage]
//   printf 'stub=http://10.0.2.2:8799\n' > /tmp/p && adb -s emulator-5600 push /tmp/p /data/local/tmp/oculo-ai-debug.properties
//
// The app then calls http://10.0.2.2:8799/<provider id> + the path of the real base URL:
//   /gemini/v1beta/models (key check), /gemini/v1beta/models/<m>:generateContent (smart search or speech)
//   /openai/v1/models (key check), /openai/v1/responses (smart search), /openai/v1/audio/transcriptions (multipart)
//   /anthropic/v1/models (key check), /anthropic/v1/messages (smart search; Anthropic has no speech-to-text)
//   /openrouter/api/v1/key (key check), /openrouter/api/v1/chat/completions, /openrouter/api/v1/audio/transcriptions
// Each answer has the shape of the provider's documented one. Speech = the transcript of STUB_TRANSCRIPT; smart search =
// a canned answer (the Indiana Jones request gives the Harrison Ford one), else the request's words as the query. The
// canned film is test data, not a fact checked here. Key headers are checked for presence only and never printed; a key
// containing « REFUSED » is refused by the key checks (to show the refused state).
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

// The key each provider sends, and where (never printed)
function keyOf(provider, h) {
  if (provider === 'gemini') return h['x-goog-api-key'];
  if (provider === 'anthropic') return h['x-api-key'];
  return (h.authorization || '').replace(/^Bearer\s+/, '');
}

const smartText = (text) => (failMode === 'garbage' ? 'Sorry, I cannot help with that.' : text);

const handlers = {
  gemini(req, path, body) {
    if (req.method === 'GET' && path.startsWith('/v1beta/models')) return [200, { models: [{ name: 'models/stub' }] }, 'key check'];
    const mm = /^\/v1beta\/models\/([^:]+):generateContent$/.exec(path);
    if (!mm) return [404, { error: { message: 'not found' } }];
    const parts = body.contents?.[0]?.parts || [];
    const audio = parts.find((p) => p.inlineData);
    const text = audio ? JSON.stringify({ text: transcript }) : smartText(JSON.stringify(smartAnswer(parts.map((p) => p.text || '').join('\n'))));
    return [200, {
      candidates: [{ content: { parts: [{ text }] }, finishReason: 'STOP', groundingMetadata: audio ? undefined : { webSearchQueries: ['stub search'] } }],
      usageMetadata: { promptTokenCount: audio ? 1650 : 820, candidatesTokenCount: 48, thoughtsTokenCount: audio ? 0 : 96 },
    }, `${mm[1]} ${audio ? 'speech-to-text' : `smart search (google search: ${!!body.tools?.find((t) => t.googleSearch)})`}`];
  },
  openai(req, path, body, raw) {
    if (req.method === 'GET' && path === '/v1/models') return [200, { object: 'list', data: [{ id: 'stub', object: 'model' }] }, 'key check'];
    if (path === '/v1/responses') {
      const text = smartText(JSON.stringify(smartAnswer(String(body.input || ''))));
      return [200, {
        id: 'resp_stub', status: 'completed', model: body.model,
        output: [
          { type: 'reasoning', content: [], summary: [] },
          { type: 'web_search_call', status: 'completed', action: { type: 'search', query: 'stub search' } },
          { type: 'message', status: 'completed', role: 'assistant', content: [{ type: 'output_text', text, annotations: [] }] },
        ],
        usage: { input_tokens: 910, input_tokens_details: { cached_tokens: 0 }, output_tokens: 150, output_tokens_details: { reasoning_tokens: 90 }, total_tokens: 1060 },
      }, `${body.model} smart search (web_search: ${!!body.tools?.find((t) => t.type === 'web_search')})`];
    }
    if (path === '/v1/audio/transcriptions') {
      const model = /name="model"\r\n\r\n([^\r]+)/.exec(raw.toString('latin1'))?.[1];
      return [200, { text: transcript, languages: [{ code: 'fr' }], usage: { type: 'tokens', input_tokens: 120, output_tokens: 22, total_tokens: 142 } },
        `${model} speech-to-text (${Math.round(raw.length / 1024)} kB multipart)`];
    }
    return [404, { error: { message: 'not found' } }];
  },
  anthropic(req, path, body) {
    if (req.method === 'GET' && path.startsWith('/v1/models')) return [200, { data: [{ id: 'stub', type: 'model' }], has_more: false }, 'key check'];
    if (path === '/v1/messages') {
      const user = body.messages?.[0]?.content || '';
      const text = smartText(JSON.stringify(smartAnswer(typeof user === 'string' ? user : JSON.stringify(user))));
      return [200, {
        id: 'msg_stub', type: 'message', role: 'assistant', model: body.model, stop_reason: 'end_turn',
        content: [
          { type: 'text', text: 'I\'ll search for that.' },
          { type: 'server_tool_use', id: 'srvtoolu_stub', name: 'web_search', input: { query: 'stub search' } },
          { type: 'web_search_tool_result', tool_use_id: 'srvtoolu_stub', content: [{ type: 'web_search_result', url: 'https://example.com', title: 'stub', encrypted_content: 'stub' }] },
          { type: 'text', text },
        ],
        usage: { input_tokens: 6039, output_tokens: 120, cache_read_input_tokens: 0, server_tool_use: { web_search_requests: 1 } },
      }, `${body.model} smart search (tool ${body.tools?.[0]?.type})`];
    }
    return [404, { type: 'error', error: { type: 'not_found_error', message: 'not found' } }];
  },
  openrouter(req, path, body) {
    if (req.method === 'GET' && path === '/api/v1/key') return [200, { data: { label: 'stub', limit: null, usage: 0 } }, 'key check'];
    if (path === '/api/v1/chat/completions') {
      const user = (body.messages || []).filter((m) => m.role === 'user').map((m) => m.content).join('\n');
      const text = smartText(JSON.stringify(smartAnswer(user)));
      return [200, {
        id: 'gen-stub', model: body.model,
        choices: [{ index: 0, finish_reason: 'stop', message: { role: 'assistant', content: text, annotations: [{ type: 'url_citation', url_citation: { url: 'https://example.com', title: 'stub' } }] } }],
        usage: { prompt_tokens: 1300, completion_tokens: 80, total_tokens: 1380 },
      }, `${body.model} smart search (plugin ${body.plugins?.[0]?.id})`];
    }
    if (path === '/api/v1/audio/transcriptions') {
      return [200, { text: transcript, usage: { cost: 0.00013, input_tokens: 0, output_tokens: 0, seconds: 1.7 } },
        `${body.model} speech-to-text (${Math.round((body.input_audio?.data || '').length * 3 / 4 / 1024)} kB of ${body.input_audio?.format})`];
    }
    return [404, { error: { code: 404, message: 'not found' } }];
  },
};

http.createServer((req, res) => {
  const chunks = [];
  req.on('data', (c) => chunks.push(c));
  req.on('end', () => {
    const t0 = Date.now();
    const finish = () => {
      let [, provider, rest] = /^\/(gemini|openai|anthropic|openrouter)(\/.*)$/.exec(req.url) || [];
      if (!provider && req.url.startsWith('/v1beta/')) { provider = 'gemini'; rest = req.url; } // 0.15.0's baseUrl=…/v1beta
      if (!provider) return reply(res, 404, { error: { message: 'unknown provider' } });
      const key = keyOf(provider, req.headers);
      if (!key) return reply(res, 401, { error: { message: 'no key' } });
      const isCheck = req.method === 'GET';
      if (isCheck && key.includes('REFUSED')) {
        console.log(`${new Date().toISOString()} ${provider} key check -> 401 (demo: refused key)`);
        return reply(res, 401, { error: { message: 'stub: key refused' } });
      }
      if (!isCheck) {
        if (failMode === 'timeout') return; // never answers
        if (['401', '402', '429', '500'].includes(failMode)) return reply(res, Number(failMode), { error: { message: `stub ${failMode}` } });
      }
      const raw = Buffer.concat(chunks);
      let body = {};
      if (raw.length && String(req.headers['content-type'] || '').startsWith('application/json')) {
        try { body = JSON.parse(raw.toString('utf8')); } catch (e) { return reply(res, 400, { error: { message: 'bad json' } }); }
      }
      const [status, out, what] = handlers[provider](req, rest.split('#')[0], body, raw);
      console.log(`${new Date().toISOString()} ${provider} ${what || rest} -> ${status} in ${Date.now() - t0} ms`);
      reply(res, status, out);
    };
    setTimeout(finish, delay);
  });
}).listen(port, '127.0.0.1', () => console.log(`AI stub (gemini, openai, anthropic, openrouter) on http://127.0.0.1:${port} (emulator: stub=http://10.0.2.2:${port}), fail=${failMode}, delay=${delay} ms`));
