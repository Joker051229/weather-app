function request(url, data = {}, method = 'GET') {
  return new Promise((resolve, reject) => {
    wx.request({ url, data, method, timeout: 15000, success: res => {
      if (res.statusCode >= 200 && res.statusCode < 300) resolve(res.data)
      else reject(new Error(`HTTP ${res.statusCode}`))
    }, fail: reject })
  })
}

function searchCities(baseUrl, keyword) {
  return request(baseUrl, { name: keyword, count: 20, language: 'zh', format: 'json' })
    .then(data => (data.results || []).map(item => ({
      provider: 'openmeteo', providerCityId: String(item.id), name: item.name,
      adminArea: item.admin1 || '', countryCode: item.country_code || '',
      latitude: item.latitude, longitude: item.longitude, timezone: item.timezone || 'UTC',
      id: `openmeteo:${item.id}`
    })))
}

function fetchWeather(baseUrl, city) {
  return request(baseUrl, {
    latitude: city.latitude,
    longitude: city.longitude,
    current: 'temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m,surface_pressure,is_day',
    hourly: 'temperature_2m,weather_code,precipitation_probability,wind_speed_10m',
    daily: 'weather_code,temperature_2m_max,temperature_2m_min,sunshine_duration,uv_index_max',
    timezone: city.timezone || 'auto', temperature_unit: 'celsius', wind_speed_unit: 'ms',
    timeformat: 'unixtime', past_hours: 1, forecast_days: 5
  })
}

function requestAdvice(endpoint, city, snapshot, scene = 'GENERAL') {
  if (!endpoint) return Promise.reject(new Error('Advice API is not configured'))
  const current = snapshot.current || {}
  const today = snapshot.daily || {}
  const hourly = snapshot.hourly || {}
  const temps = (hourly.temperature_2m || []).filter(v => typeof v === 'number')
  return request(endpoint, {
    cityId: city.id, snapshotId: String(Date.now()), source: 'open-meteo',
    observedAt: (current.time || Math.floor(Date.now() / 1000)) * 1000, scene,
    weather: {
      temperatureC: current.temperature_2m ?? null,
      feelsLikeC: current.apparent_temperature ?? null,
      condition: weatherText(current.weather_code),
      humidityPercent: current.relative_humidity_2m ?? null,
      windSpeedMps: current.wind_speed_10m ?? null,
      precipitationProbabilityPercent: hourly.precipitation_probability?.[1] ?? null,
      next24hMinC: temps.length ? Math.min.apply(null, temps.slice(0, 25)) : null,
      next24hMaxC: temps.length ? Math.max.apply(null, temps.slice(0, 25)) : null,
      sunshineHours: today.sunshine_duration == null ? null : (Array.isArray(today.sunshine_duration) ? today.sunshine_duration[0] : today.sunshine_duration) / 3600,
      uvIndex: Array.isArray(today.uv_index_max) ? (today.uv_index_max[0] ?? null) : (today.uv_index_max ?? null)
    }
  }, 'POST')
}

function weatherText(code) {
  const map = { 0: '晴', 1: '晴间多云', 2: '多云', 3: '阴', 45: '雾', 48: '雾凇', 51: '小毛毛雨', 53: '毛毛雨', 55: '强毛毛雨', 61: '小雨', 63: '中雨', 65: '大雨', 71: '小雪', 73: '中雪', 75: '大雪', 80: '阵雨', 81: '强阵雨', 82: '暴雨', 95: '雷阵雨', 96: '雷阵雨伴冰雹', 99: '强雷暴伴冰雹' }
  return map[code] || '未知天气'
}

module.exports = { request, searchCities, fetchWeather, requestAdvice, weatherText }
