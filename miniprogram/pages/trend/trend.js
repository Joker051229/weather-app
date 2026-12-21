const api = require('../../utils/api')

Page({
  data: { hours: [], title: '24小时温度趋势', summary: '从现在到 24 小时后的温度变化', selectedDate: '' },
  onLoad(options) {
    const snapshot = wx.getStorageSync('weather_snapshot')
    if (!snapshot || !snapshot.hourly) {
      this.setData({ summary: '暂无预报数据，请返回首页刷新天气' })
      return
    }
    const daily = snapshot.daily || {}
    const dateKey = Number(options.date || (daily.time || [])[0])
    const dayIndex = (daily.time || []).findIndex(value => Number(value) === dateKey)
    const selected = new Date(dateKey * 1000)
    const dateText = `${selected.getMonth() + 1}月${selected.getDate()}日`
    const hours = (snapshot.hourly.time || []).map((time, i) => ({ time, timestamp: Number(time), temperature: Math.round(snapshot.hourly.temperature_2m[i]), code: snapshot.hourly.weather_code[i] }))
      .filter(item => new Date(item.timestamp * 1000).toDateString() === selected.toDateString())
      .map(item => ({ ...item, label: new Date(item.timestamp * 1000).getHours() + ':00', icon: this.icon(item.code) }))
    const min = dayIndex >= 0 ? Math.round(daily.temperature_2m_min[dayIndex]) : '--'
    const max = dayIndex >= 0 ? Math.round(daily.temperature_2m_max[dayIndex]) : '--'
    const condition = dayIndex >= 0 ? api.weatherText(daily.weather_code[dayIndex]) : ''
    this.setData({ hours, title: `${dateText} 天气详情`, selectedDate: dateText, summary: `${condition} · ${min}° 至 ${max}°，查看当天逐小时温度变化` }, () => this.draw(hours.map(item => item.temperature)))
  },
  icon(code) {
    if (code >= 95) return '⛈️'
    if (code >= 80) return '🌦️'
    if (code >= 71) return '❄️'
    if (code >= 51) return '🌧️'
    if (code >= 45) return '🌫️'
    return code === 0 ? '☀️' : code <= 2 ? '🌤️' : '☁️'
  },
  draw(values) {
    if (values.length < 2) return
    const ctx = wx.createCanvasContext('trend', this)
    const width = 300
    const height = 170
    const min = Math.min.apply(null, values)
    const max = Math.max.apply(null, values)
    const range = Math.max(1, max - min)
    ctx.setStrokeStyle('#E5ECF7')
    ctx.setLineWidth(1)
    for (let i = 0; i < 4; i++) {
      const y = 12 + (height - 24) * i / 3
      ctx.beginPath(); ctx.moveTo(0, y); ctx.lineTo(width, y); ctx.stroke()
    }
    ctx.beginPath()
    values.forEach((value, i) => {
      const x = width * i / (values.length - 1)
      const y = 12 + (height - 24) * (max - value) / range
      if (i === 0) ctx.moveTo(x, y)
      else ctx.lineTo(x, y)
    })
    ctx.setStrokeStyle('#527DEB')
    ctx.setLineWidth(4)
    ctx.stroke()
    ctx.draw()
  }
})
