App({
  globalData: {
    city: {
      provider: 'openmeteo',
      providerCityId: '1808722',
      id: 'openmeteo:1808722',
      name: '长沙',
      adminArea: '湖南',
      countryCode: 'CN',
      latitude: 28.2282,
      longitude: 112.9388,
      timezone: 'Asia/Shanghai'
    },
    weatherApi: 'https://api.open-meteo.com/v1/forecast',
    geocodingApi: 'https://geocoding-api.open-meteo.com/v1/search',
    // 发布前配置已部署的 HTTPS 大模型代理地址
    adviceApi: ''
  },
  onLaunch() {
    const saved = wx.getStorageSync('weather_city')
    if (saved && saved.id) this.globalData.city = saved
    const cities = wx.getStorageSync('weather_cities') || []
    if (!cities.some(city => city.id === this.globalData.city.id)) {
      wx.setStorageSync('weather_cities', [this.globalData.city].concat(cities))
    }
  }
})
