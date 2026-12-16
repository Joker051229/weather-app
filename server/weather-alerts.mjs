import { mkdir, readFile, rename, writeFile } from 'node:fs/promises';
import { dirname } from 'node:path';

const MAX_SUBSCRIPTIONS = 100;
const MAX_BODY = 16_384;
const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

export function validateAlertSubscription(raw) {
  const email = typeof raw?.email === 'string' ? raw.email.trim() : '';
  const city = raw?.city;
  if (!EMAIL.test(email) || email.length > 254 || !city || typeof city !== 'object') {
    throw Object.assign(new Error('INVALID_INPUT'), { status: 400, code: 'INVALID_INPUT' });
  }
  const name = typeof city.name === 'string' ? city.name.trim() : '';
  const cityId = typeof city.id === 'string' ? city.id.trim() : '';
  const latitude = city.latitude;
  const longitude = city.longitude;
  const timezone = typeof city.timezone === 'string' ? city.timezone.trim() : '';
  if (!name || name.length > 80 || !cityId || cityId.length > 120 ||
      typeof latitude !== 'number' || !Number.isFinite(latitude) || latitude < -90 || latitude > 90 ||
      typeof longitude !== 'number' || !Number.isFinite(longitude) || longitude < -180 || longitude > 180 ||
      !timezone || timezone.length > 64) {
    throw Object.assign(new Error('INVALID_INPUT'), { status: 400, code: 'INVALID_INPUT' });
  }
  try { new Intl.DateTimeFormat('en', { timeZone: timezone }); }
  catch { throw Object.assign(new Error('INVALID_INPUT'), { status: 400, code: 'INVALID_INPUT' }); }
  return { email, city: { id: cityId, name, latitude, longitude, timezone } };
}

export function detectForecastRisks(hourly) {
  if (!hourly || !Array.isArray(hourly.time)) return [];
  const risks = new Map();
  const values = key => Array.isArray(hourly[key]) ? hourly[key] : [];
  const codes = values('weather_code');
  const probability = values('precipitation_probability');
  const precipitation = values('precipitation');
  const winds = values('wind_speed_10m');
  const temperatures = values('temperature_2m');
  const times = hourly.time;
  const add = (kind, label, index, detail) => {
    const entry = risks.get(kind) ?? { kind, label, periods: [] };
    if (entry.periods.length < 3) entry.periods.push({ time: times[index], detail });
    risks.set(kind, entry);
  };

  times.forEach((time, index) => {
    const code = codes[index];
    const rainChance = probability[index];
    const rainMm = precipitation[index];
    const wind = winds[index];
    const temp = temperatures[index];
    if ([95, 96, 99].includes(code)) add('thunderstorm', '雷暴风险', index, '预报有雷暴');
    if (typeof rainChance === 'number' && rainChance >= 80 && typeof rainMm === 'number' && rainMm >= 7.5) {
      add('heavy-rain', '强降水风险', index, `降水概率 ${rainChance}%，小时降水 ${rainMm} mm`);
    }
    if (typeof wind === 'number' && wind >= 17.2) add('strong-wind', '大风风险', index, `风速 ${wind} m/s`);
    if (typeof temp === 'number' && temp >= 38) add('extreme-heat', '高温风险', index, `气温 ${temp}°C`);
    if (typeof temp === 'number' && temp <= -10) add('extreme-cold', '低温风险', index, `气温 ${temp}°C`);
  });
  return [...risks.values()];
}

export function createWeatherAlertService({
  subscriptionsFile,
  sendMail,
  smtpConfigured = true,
  fetchForecast = fetchOpenMeteoForecast,
  intervalMs = 10 * 60 * 1000,
  clock = Date.now,
  log = () => {},
} = {}) {
  let subscriptions = [];
  let timer;
  let initialization;
  let pendingPoll;
  let pendingPersist = Promise.resolve();

  function persist() {
    pendingPersist = pendingPersist.catch(() => {}).then(async () => {
      await mkdir(dirname(subscriptionsFile), { recursive: true });
      const temporary = `${subscriptionsFile}.tmp`;
      await writeFile(temporary, JSON.stringify(subscriptions), { mode: 0o600 });
      await rename(temporary, subscriptionsFile);
    });
    return pendingPersist;
  }

  async function initialize() {
    if (!initialization) {
      initialization = (async () => {
        try {
          const parsed = JSON.parse(await readFile(subscriptionsFile, 'utf8'));
          if (Array.isArray(parsed)) subscriptions = parsed.slice(0, MAX_SUBSCRIPTIONS);
        } catch (error) {
          if (error.code !== 'ENOENT') log('alert subscription state could not be read');
        }
      })();
    }
    return initialization;
  }

  async function subscribe(raw) {
    await initialize();
    if (!smtpConfigured) throw Object.assign(new Error('SMTP_NOT_CONFIGURED'), { status: 503, code: 'SMTP_NOT_CONFIGURED' });
    const item = validateAlertSubscription(raw);
    const key = `${item.email.toLowerCase()}|${item.city.id}`;
    const index = subscriptions.findIndex(value => `${value.email.toLowerCase()}|${value.city.id}` === key);
    if (index < 0 && subscriptions.length >= MAX_SUBSCRIPTIONS) {
      throw Object.assign(new Error('LIMIT_REACHED'), { status: 429, code: 'LIMIT_REACHED' });
    }
    const previous = subscriptions[index];
    if (previous) {
      Object.assign(previous, item, { updatedAt: clock() });
    } else {
      subscriptions.push({ ...item, lastRiskKey: null, updatedAt: clock() });
    }
    await persist();
    return { enabled: true, email: item.email, cityId: item.city.id };
  }

  async function unsubscribe(raw) {
    await initialize();
    const email = typeof raw?.email === 'string' ? raw.email.trim() : '';
    const cityId = typeof raw?.cityId === 'string' ? raw.cityId.trim() : '';
    if (!EMAIL.test(email) || !cityId || cityId.length > 120) {
      throw Object.assign(new Error('INVALID_INPUT'), { status: 400, code: 'INVALID_INPUT' });
    }
    subscriptions = subscriptions.filter(value =>
      !(value.email.toLowerCase() === email.toLowerCase() && value.city.id === cityId));
    await persist();
    return { enabled: false, email, cityId };
  }

  async function pollNow() {
    if (pendingPoll) return pendingPoll;
    pendingPoll = (async () => {
      await initialize();
      if (!smtpConfigured || typeof sendMail !== 'function') return;
      for (const subscription of subscriptions) {
        try {
          const hourly = await fetchForecast(subscription.city);
          // A cancellation or re-created subscription invalidates this in-flight check.
          if (!subscriptions.includes(subscription)) continue;
          const risks = detectForecastRisks(hourly);
          const riskKey = risks.map(item => item.kind).sort().join(',') || null;
          if (!riskKey || riskKey === subscription.lastRiskKey) {
            subscription.lastRiskKey = riskKey;
            continue;
          }
          await sendMail({
            to: subscription.email,
            subject: `【天气预报风险提示】${subscription.city.name}`,
            text: formatAlertMessage(subscription.city, risks, hourly.timezone || subscription.city.timezone),
          });
          subscription.lastRiskKey = riskKey;
          subscription.lastNotifiedAt = clock();
          log(`weather risk notice sent for ${subscription.city.id}`);
        } catch {
          log(`weather risk check failed for ${subscription.city.id}`);
        }
      }
      await persist();
    })().finally(() => { pendingPoll = undefined; });
    return pendingPoll;
  }

  function start() {
    if (timer) return;
    const check = () => { void pollNow().catch(() => log('weather risk polling failed')); };
    check();
    timer = setInterval(check, intervalMs);
    timer.unref?.();
  }

  function stop() {
    if (timer) clearInterval(timer);
    timer = undefined;
  }

  return { initialize, subscribe, unsubscribe, pollNow, start, stop };
}

async function fetchOpenMeteoForecast(city) {
  const url = new URL('https://api.open-meteo.com/v1/forecast');
  url.search = new URLSearchParams({
    latitude: String(city.latitude), longitude: String(city.longitude), timezone: city.timezone,
    forecast_hours: '24',
    hourly: 'temperature_2m,weather_code,precipitation_probability,precipitation,wind_speed_10m',
    temperature_unit: 'celsius', wind_speed_unit: 'ms', timeformat: 'unixtime',
  });
  const response = await fetch(url, { signal: AbortSignal.timeout(12_000), redirect: 'error' });
  if (!response.ok) throw new Error('FORECAST_UNAVAILABLE');
  const body = await response.json();
  if (!body.hourly || !Array.isArray(body.hourly.time)) throw new Error('INVALID_FORECAST');
  return { ...body.hourly, timezone: body.timezone };
}

function formatAlertMessage(city, risks, timezone) {
  const lines = [
    `城市：${city.name}`,
    '以下内容根据未来24小时天气预报规则生成，不代表气象部门正式预警。',
    '',
  ];
  for (const risk of risks) {
    lines.push(`${risk.label}：`);
    for (const period of risk.periods) {
      const instant = typeof period.time === 'number' ? period.time * 1000 : Date.parse(period.time);
      const when = new Intl.DateTimeFormat('zh-CN', { timeZone: timezone, month: 'numeric', day: 'numeric', hour: '2-digit' })
        .format(new Date(instant));
      lines.push(`- ${when}，${period.detail}`);
    }
  }
  lines.push('', '请结合所在地实际情况采取防护措施，并留意当地气象部门发布的信息。');
  return lines.join('\n');
}

export async function readJsonBody(req) {
  const chunks = [];
  let size = 0;
  for await (const chunk of req) {
    size += chunk.length;
    if (size > MAX_BODY) throw Object.assign(new Error('BODY_TOO_LARGE'), { status: 413, code: 'BODY_TOO_LARGE' });
    chunks.push(chunk);
  }
  try { return JSON.parse(Buffer.concat(chunks).toString('utf8')); }
  catch { throw Object.assign(new Error('INVALID_JSON'), { status: 400, code: 'INVALID_JSON' }); }
}
