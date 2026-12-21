const api = require('../../utils/api')
const app = getApp()

Page({
  data: { keyword: '', results: [], cities: [], current: {} },
  onShow() {
    const cities = wx.getStorageSync('weather_cities') || [app.globalData.city]
    this.setData({ current: app.globalData.city, cities })
  },
  onInput(e) { this.setData({ keyword: e.detail.value }) },
  search() {
    const keyword = this.data.keyword.trim()
    if (!keyword) return
    api.searchCities(app.globalData.geocodingApi, keyword)
      .then(results => this.setData({ results }))
      .catch(() => wx.showToast({ title: '搜索失败，请检查网络', icon: 'none' }))
  },
  choose(e) { this.selectCity(this.data.results[e.currentTarget.dataset.index]) },
  selectSaved(e) { this.selectCity(this.data.cities[e.currentTarget.dataset.index]) },
  selectCity(city) {
    if (!city) return
    app.globalData.city = city
    wx.setStorageSync('weather_city', city)
    const cities = this.data.cities.some(item => item.id === city.id) ? this.data.cities : [city].concat(this.data.cities)
    wx.setStorageSync('weather_cities', cities)
    wx.navigateBack()
  },
  removeCity(e) {
    const city = this.data.cities[e.currentTarget.dataset.index]
    if (city.id === app.globalData.city.id) return wx.showToast({ title: '当前城市不能删除', icon: 'none' })
    const cities = this.data.cities.filter(item => item.id !== city.id)
    this.setData({ cities })
    wx.setStorageSync('weather_cities', cities)
  }
})
