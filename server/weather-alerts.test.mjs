import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtemp, rename, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { createServer } from 'node:http';
import { createWeatherAlertService, detectForecastRisks, validateAlertSubscription } from './weather-alerts.mjs';
import { createAdviceServer } from './server.mjs';

const city = { id: 'openmeteo:1', name: '长沙 · 湖南 · CN', latitude: 28.2, longitude: 112.9, timezone: 'Asia/Shanghai' };
const dangerousHours = {
  time: ['2026-12-16T12:00:00+08:00', '2026-12-16T13:00:00+08:00', '2026-12-16T14:00:00+08:00'],
  weather_code: [95, 3, 3], precipitation_probability: [90, 85, 20], precipitation: [1, 9, 0],
  wind_speed_10m: [18, 4, 4], temperature_2m: [26, 26, 26], timezone: city.timezone,
};

async function withTempDir(t) {
  const path = await mkdtemp(join(tmpdir(), 'weather-alert-test-'));
  t.after(() => rm(path, { recursive: true, force: true }));
  return path;
}

test('validates recipient/city contract and reports forecast risk categories', () => {
  assert.deepEqual(validateAlertSubscription({ email: 'person@qq.com', city }), { email: 'person@qq.com', city });
  assert.throws(() => validateAlertSubscription({ email: 'invalid', city }));
  assert.throws(() => validateAlertSubscription({ email: 'person@qq.com', city: { ...city, latitude: 900 } }));
  assert.deepEqual(detectForecastRisks(dangerousHours).map(risk => risk.kind).sort(),
    ['heavy-rain', 'strong-wind', 'thunderstorm']);
  assert.deepEqual(detectForecastRisks({ time: ['2026-12-16T12:00:00+08:00'], weather_code: [3] }), []);
});

test('subscription persists, notifies once per risk episode, and can be disabled', async t => {
  const directory = await withTempDir(t);
  const subscriptionsFile = join(directory, 'subscriptions.json');
  const messages = [];
  let forecast = dangerousHours;
  const service = createWeatherAlertService({ subscriptionsFile, intervalMs: 60_000,
    sendMail: async mail => messages.push(mail), fetchForecast: async () => forecast });
  await service.subscribe({ email: 'person@qq.com', city });
  await service.pollNow();
  await service.pollNow();
  assert.equal(messages.length, 1);
  assert.match(messages[0].text, /不代表气象部门正式预警/);
  assert.equal(messages[0].to, 'person@qq.com');
  const reopened = createWeatherAlertService({ subscriptionsFile, sendMail: async mail => messages.push(mail), fetchForecast: async () => forecast });
  await reopened.pollNow();
  assert.equal(messages.length, 1);
  forecast = { ...dangerousHours, weather_code: [3, 3, 3], precipitation_probability: [0, 0, 0], wind_speed_10m: [1, 1, 1] };
  await reopened.pollNow();
  forecast = dangerousHours;
  await reopened.pollNow();
  assert.equal(messages.length, 2);
  await reopened.unsubscribe({ email: 'person@qq.com', cityId: city.id });
  await reopened.pollNow();
  assert.equal(messages.length, 2);
});

test('HTTP subscription requires SMTP setup and never sends mail before an explicit risk', async t => {
  const directory = await withTempDir(t);
  const server = createAdviceServer({ apiKey: '', alertsFile: join(directory, 'subscriptions.json'),
    alertSendMail: async () => {}, alertFetchForecast: async () => dangerousHours, alertIntervalMs: 60_000 });
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  t.after(() => new Promise(resolve => { server.close(resolve); server.closeAllConnections(); }));
  const base = `http://127.0.0.1:${server.address().port}`;
  const response = await fetch(`${base}/api/v1/alerts/subscriptions`, { method: 'POST',
    headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ email: 'person@qq.com', city }) });
  assert.equal(response.status, 200);
  assert.equal((await response.json()).enabled, true);

  const unconfigured = createAdviceServer({ apiKey: '', alertsFile: join(directory, 'other.json'), alertIntervalMs: 60_000 });
  await new Promise(resolve => unconfigured.listen(0, '127.0.0.1', resolve));
  t.after(() => new Promise(resolve => { unconfigured.close(resolve); unconfigured.closeAllConnections(); }));
  const rejected = await fetch(`http://127.0.0.1:${unconfigured.address().port}/api/v1/alerts/subscriptions`, {
    method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ email: 'person@qq.com', city }),
  });
  assert.equal(rejected.status, 503);
  assert.equal((await rejected.json()).error, 'SMTP_NOT_CONFIGURED');
});

test('unsubscribe during an in-flight forecast prevents a later email', async t => {
  const directory = await withTempDir(t);
  const messages = [];
  let resolveForecast;
  let started;
  const forecastStarted = new Promise(resolve => { started = resolve; });
  const service = createWeatherAlertService({
    subscriptionsFile: join(directory, 'subscriptions.json'),
    sendMail: async mail => messages.push(mail),
    fetchForecast: () => { started(); return new Promise(resolve => { resolveForecast = resolve; }); },
  });
  await service.subscribe({ email: 'person@qq.com', city });
  const polling = service.pollNow();
  await forecastStarted;
  await service.unsubscribe({ email: 'person@qq.com', cityId: city.id });
  resolveForecast(dangerousHours);
  await polling;
  assert.equal(messages.length, 0);
});

test('resubscribe during an in-flight forecast keeps risk deduplication', async t => {
  const directory = await withTempDir(t);
  const messages = [];
  let resolveForecast;
  let started;
  const forecastStarted = new Promise(resolve => { started = resolve; });
  const service = createWeatherAlertService({
    subscriptionsFile: join(directory, 'subscriptions.json'),
    sendMail: async mail => messages.push(mail),
    fetchForecast: () => {
      if (!resolveForecast) {
        started();
        return new Promise(resolve => { resolveForecast = resolve; });
      }
      return Promise.resolve(dangerousHours);
    },
  });
  await service.subscribe({ email: 'person@qq.com', city });
  const polling = service.pollNow();
  await forecastStarted;
  await service.subscribe({ email: 'person@qq.com', city });
  resolveForecast(dangerousHours);
  await polling;
  await service.pollNow();
  assert.equal(messages.length, 1);
});

test('background polling logs persistence failures instead of leaving rejected promises', async t => {
  const directory = await withTempDir(t);
  const subscriptionsFile = join(directory, 'state', 'subscriptions.json');
  const logs = [];
  const service = createWeatherAlertService({
    subscriptionsFile,
    sendMail: async () => {},
    fetchForecast: async () => dangerousHours,
    intervalMs: 60_000,
    log: message => logs.push(message),
  });
  await service.subscribe({ email: 'person@qq.com', city });
  await rename(join(directory, 'state'), join(directory, 'saved-state'));
  await writeFile(join(directory, 'state'), 'blocker');
  service.start();
  await new Promise(resolve => setTimeout(resolve, 50));
  service.stop();
  assert.ok(logs.includes('weather risk polling failed'));
});
