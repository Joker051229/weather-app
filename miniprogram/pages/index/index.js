const api = require('../../utils/api')
const app = getApp()
const adviceScenes = [
  { key: 'GENERAL', label: '日常建议' },
  { key: 'COMMUTE', label: '通勤建议' },
  { key: 'OUTDOOR', label: '户外建议' }
]
Page({
  data: { city: {}, current: {}, condition: '--', weatherIcon: '☀️', hours: [], days: [], adviceGroups: [], adviceSource: '', adviceLoading: false, isNight: false, freshLabel: '' },
  onShow() { this.load() },
  load() {
    const city = app.globalData.city
    const cached = wx.getStorageSync(`weather_snapshot_${city.id}`)
    this.setData({ city, freshLabel: '正在获取天气…' })
    api.fetchWeather(app.globalData.weatherApi, city).then(data => {
      this.snapshot = data
      wx.setStorageSync(`weather_snapshot_${city.id}`, data)
      const current = data.current || {}
      const condition = api.weatherText(current.weather_code)
      const hourIndexes = (data.hourly?.time || []).map((time, i) => ({ time, i })).filter(item => item.time >= (current.time || 0)).slice(0, 25)
      const hours = hourIndexes.map((item, i) => ({ time: item.time, label: i === 0 ? '现在' : `+${i}h`, temperature: Math.round(data.hourly.temperature_2m[item.i]), icon: this.icon(data.hourly.weather_code[item.i]) }))
      const days = (data.daily?.time || []).map((date, i) => ({ dateKey: date, date: this.dateLabel(date), label: i === 0 ? '今天' : `第${i + 1}天`, condition: api.weatherText(data.daily.weather_code[i]), min: Math.round(data.daily.temperature_2m_min[i]), max: Math.round(data.daily.temperature_2m_max[i]) }))
      this.setData({ current, condition, hours, days, weatherIcon: this.icon(current.weather_code), isNight: current.is_day === 0, freshLabel: `更新于 ${new Date((current.time || Date.now() / 1000) * 1000).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}` })
      this.loadAdvice()
    }).catch(() => {
      if (cached) {
        this.snapshot = cached
        const current = cached.current || {}
        const hourIndexes = (cached.hourly?.time || []).map((time, i) => ({ time, i })).filter(item => item.time >= (current.time || 0)).slice(0, 25)
        const hours = hourIndexes.map((item, i) => ({ time: item.time, label: i === 0 ? '现在' : `+${i}h`, temperature: Math.round(cached.hourly.temperature_2m[item.i]), icon: this.icon(cached.hourly.weather_code[item.i]) }))
        const days = (cached.daily?.time || []).map((date, i) => ({ dateKey: date, date: this.dateLabel(date), label: i === 0 ? '今天' : `第${i + 1}天`, condition: api.weatherText(cached.daily.weather_code[i]), min: Math.round(cached.daily.temperature_2m_min[i]), max: Math.round(cached.daily.temperature_2m_max[i]) }))
        this.setData({ current, condition: api.weatherText(current.weather_code), hours, days, weatherIcon: this.icon(current.weather_code), isNight: current.is_day === 0, freshLabel: '当前显示本地缓存' })
        this.loadAdvice()
      } else this.setData({ freshLabel: '天气获取失败，请检查网络' })
    })
  },
  loadAdvice() {
    this.setData({ adviceLoading: true })
    const cityId = this.data.city.id
    const requestId = (this.adviceRequestId || 0) + 1
    this.adviceRequestId = requestId
    Promise.all(adviceScenes.map(scene => api.requestAdvice(app.globalData.adviceApi, this.data.city, this.snapshot, scene.key)
      .then(result => ({
        key: scene.key,
        label: scene.label,
        source: result.source === 'AI' ? 'AI 建议' : '本地规则',
        lines: [{ label: '穿衣', text: result.clothing.text }, { label: '出行', text: result.travel.text }, { label: '户外', text: result.outdoor.text }, { label: '温差', text: result.temperatureChange.text }]
      }))
      .catch(() => ({ key: scene.key, label: scene.label, source: '本地规则', lines: this.ruleAdvice(scene.key) }))))
      .then(groups => {
        if (this.data.city.id !== cityId || this.adviceRequestId !== requestId) return
        const aiCount = groups.filter(group => group.source === 'AI 建议').length
        this.setData({
          adviceLoading: false,
          adviceSource: aiCount === groups.length ? 'AI 建议' : aiCount > 0 ? 'AI + 本地规则' : '本地规则',
          adviceGroups: groups
        })
      })
  },
  ruleAdvice(scene) {
    const current = this.data.current
    const temp = Number(current.apparent_temperature ?? current.temperature_2m)
    const wind = Number(current.wind_speed_10m) || 0
    const humidity = Number(current.relative_humidity_2m) || 0
    const hourly = this.snapshot && this.snapshot.hourly || {}
    const precip = Math.max.apply(null, (hourly.precipitation_probability || []).slice(0, 8).concat([0]))
    const daily = this.snapshot && this.snapshot.daily || {}
    const sunshine = Number((daily.sunshine_duration || [])[0]) / 3600 || 0
    const uv = Number((daily.uv_index_max || [])[0]) || 0
    const temps = (hourly.temperature_2m || []).slice(0, 25).filter(value => typeof value === 'number')
    const delta = temps.length > 1 ? Math.max.apply(null, temps) - Math.min.apply(null, temps) : 0
    const rainy = /雨|雷/.test(this.data.condition)
    const wet = rainy || precip >= 40
    const cold = temp < 8
    const hot = temp >= 30
    const windRisk = wind >= 8
    const weatherHint = wet ? `未来几小时降水概率最高约 ${Math.round(precip)}%，` : ''
    const sunHint = uv >= 6 ? '紫外线较强，注意防晒。' : sunshine < 2 ? '日照偏少，体感可能更凉。' : '日照条件较好。'
    const clothing = cold ? '体感偏冷，建议穿保暖外套。' : hot ? '体感较热，选择轻薄透气衣物并及时补水。' : temp < 18 ? '体感偏凉，建议加一件薄外套。' : '体感较舒适，轻便衣物即可。'
    const temperatureChange = delta >= 8 ? `未来24小时温差约 ${Math.round(delta)}°C，建议分层穿衣，早晚及时增减。` : `未来24小时温度变化约 ${Math.round(delta)}°C，按当前体感准备衣物即可。`
    let travel
    let outdoor
    if (scene === 'COMMUTE') {
      travel = wet ? `${weatherHint}通勤带伞并预留路上时间，经过积水路段放慢速度。` : windRisk ? `当前风速约 ${wind.toFixed(1)}m/s，骑行注意横风，步行可避开临时围挡。` : '通勤天气整体平稳，出门前确认交通情况即可。'
      outdoor = hot ? '通勤安排：途中尽量避开长时间暴晒，随身带水。' : cold ? '通勤安排：早晚注意保暖，等车时避开迎风处。' : '通勤安排：可步行或骑行一段路，按日常节奏安排。'
    } else if (scene === 'OUTDOOR') {
      travel = wet ? `${weatherHint}户外行程建议缩短或改到室内，携带防滑鞋具。` : windRisk ? '风力偏大，避免高处、临水和树木附近活动。' : hot ? '建议安排在早晚时段，避免正午高温并带足饮水。' : '户外条件尚可，出发前再确认降雨变化。'
      outdoor = wet ? '户外活动：当前不适合长时间运动，可改为室内活动。' : uv >= 6 ? '户外活动：优先选择遮阴路线并做好防晒。' : sunshine < 2 ? '户外活动：适合轻量运动，注意保暖并留意光线变化。' : '户外活动：可安排散步或轻运动，结合体感控制时长。'
    } else {
      travel = wet ? `${weatherHint}日常出门建议带伞，路面湿滑时放慢脚步。` : windRisk ? '风较大，外出注意固定帽子和随身物品。' : '日常出行整体平稳，按常规安排即可。'
      outdoor = hot ? '日常安排：减少午后剧烈活动，补水并选择阴凉处休息。' : cold ? '日常安排：户外注意保暖，运动后及时换干衣。' : uv >= 6 ? '日常安排：散步时做好防晒，避开暴晒时段。' : '日常安排：可散步或做轻量活动，留意天气变化。'
    }
    return [
      { label: '穿衣', text: clothing },
      { label: '出行', text: travel },
      { label: '户外', text: `${outdoor} ${sunHint}${humidity >= 85 ? ' 湿度较高，运动强度不宜过大。' : ''}` },
      { label: '温差', text: temperatureChange }
    ]
  },
  dateLabel(value) {
    const date = new Date(Number(value) * 1000)
    return `${date.getMonth() + 1}月${date.getDate()}日`
  },
  icon(code) { if (code >= 95) return '⛈️'; if (code >= 80) return '🌦️'; if (code >= 71) return '❄️'; if (code >= 45) return '🌫️'; if (code >= 51) return '🌧️'; if (code === 0) return '☀️'; if (code <= 2) return '🌤️'; return '☁️' },
  refresh() { this.load() },
  openCity() { wx.navigateTo({ url: '/pages/city/city' }) },
  openTrend(e) {
    if (!this.snapshot) return wx.showToast({ title: '天气数据尚未加载', icon: 'none' })
    const date = e && e.currentTarget.dataset.date
    wx.setStorageSync('weather_snapshot', this.snapshot)
    wx.navigateTo({ url: `/pages/trend/trend${date ? `?date=${date}` : ''}` })
  }
})
