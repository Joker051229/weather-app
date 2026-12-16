import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'node:http';
import { createAdviceServer, parseModelReply } from './server.mjs';

const input = { cityId: 'openmeteo:1', snapshotId: 'snapshot-1', source: 'open-meteo', observedAt: 1797307200000,
  scene: 'COMMUTE', weather: { temperatureC: 34, feelsLikeC: 38, humidityPercent: 85, condition: '阵雨',
    windSpeedMps: 5, sunshineHours: 2, uvIndex: 3, next24hMinC: 26, next24hMaxC: 35 } };
const reply = { clothing: { text: '穿透气短袖并及时补水。' }, travel: { text: '通勤带伞，路面湿滑请慢行。' },
  outdoor: { text: '缩短户外运动时间。' }, temperatureChange: { text: '早晚留意增减衣物。' } };
async function listen(server, t) {
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  t.after(() => new Promise(resolve => { server.close(resolve); server.closeAllConnections(); }));
  return `http://127.0.0.1:${server.address().port}`;
}
async function post(url, body = input) {
  return fetch(`${url}/api/v1/advice`, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) });
}

test('HTTP forwards only weather facts, validates output, caches and separates scene/weather', async t => {
  let calls = 0;
  let now = 1_797_307_200_000;
  const upstream = createServer(async (req, res) => {
    calls++;
    assert.equal(req.url, '/chat/completions');
    assert.equal(req.headers.authorization, 'Bearer test-key');
    const chunks = [];
    for await (const chunk of req) chunks.push(chunk);
    const body = JSON.parse(Buffer.concat(chunks));
    assert.equal(body.response_format.type, 'json_object');
    assert.equal(body.stream, false);
    assert.equal(body.thinking.type, 'disabled');
    const user = JSON.parse(body.messages[1].content);
    assert.equal(user.cityId, undefined);
    assert.ok([34, 3].includes(user.weather.temperatureC));
    assert.equal(user.weather.sunshineHours, 2);
    assert.equal(user.weather.uvIndex, 3);
    res.setHeader('Content-Type', 'application/json');
    res.end(JSON.stringify({ choices: [{ finish_reason: 'stop', message: { content: JSON.stringify(reply) } }] }));
  });
  const upstreamUrl = await listen(upstream, t);
  const url = await listen(createAdviceServer({ apiKey: 'test-key', baseUrl: upstreamUrl, clock: () => now }), t);
  const responses = await Promise.all([post(url), post(url)]);
  const bundle = await responses[0].json();
  assert.equal(responses[0].status, 200);
  assert.equal(bundle.source, 'AI');
  assert.equal(bundle.snapshotId, input.snapshotId);
  assert.deepEqual(bundle.travel, reply.travel);
  assert.equal(calls, 1);
  await post(url);
  assert.equal(calls, 1);
  await post(url, { ...input, scene: 'OUTDOOR' });
  assert.equal(calls, 2);
  await post(url, { ...input, weather: { ...input.weather, temperatureC: 3 } });
  assert.equal(calls, 3);
  now += 30 * 60 * 1000;
  await post(url);
  assert.equal(calls, 4);
});

test('input, body size, unconfigured model and invalid model reply fail explicitly', async t => {
  const url = await listen(createAdviceServer({ apiKey: '' }), t);
  assert.equal((await post(url)).status, 503);
  assert.equal((await post(url, { ...input, weather: { temperatureC: 1000 } })).status, 400);
  assert.equal((await post(url, { ...input, weather: {} })).status, 400);
  assert.equal((await post(url, { ...input, scene: 'unknown' })).status, 400);
  assert.equal((await post(url, { ...input, weather: { next24hMinC: 30, next24hMaxC: 20 } })).status, 400);
  assert.equal((await post(url, { ...input, extra: 'x'.repeat(17000) })).status, 413);
  assert.equal((await (await fetch(`${url}/health`)).json()).modelConfigured, false);
  assert.throws(() => parseModelReply(''));
  assert.throws(() => parseModelReply(JSON.stringify({ ...reply, outdoor: { text: '长'.repeat(121) } })));
  assert.throws(() => parseModelReply(JSON.stringify({ clothing: reply.clothing })));
});

test('model error, truncated output and timeout are never returned as AI', async t => {
  let mode = 'error';
  const upstream = createServer((req, res) => {
    req.resume();
    if (mode === 'timeout') return;
    if (mode === 'error') { res.writeHead(401); res.end('private-provider-error'); return; }
    res.setHeader('Content-Type', 'application/json');
    res.end(JSON.stringify({ choices: [{ finish_reason: mode === 'truncated' ? 'length' : 'stop', message: { content: '' } }] }));
  });
  const baseUrl = await listen(upstream, t);
  const url = await listen(createAdviceServer({ apiKey: 'test-key', baseUrl, timeoutMs: 50 }), t);
  for (mode of ['error', 'truncated', 'empty', 'timeout']) {
    const res = await post(url);
    assert.equal(res.status, 502);
    const body = await res.json();
    assert.equal(body.source, undefined);
    assert.equal(JSON.stringify(body).includes('private-provider-error'), false);
  }
});
