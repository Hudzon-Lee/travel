const API_BASE = import.meta.env.VITE_API_BASE || '/api'

async function request(path, options = {}) {
  const response = await fetch(`${API_BASE}${path}`, {
    headers: {
      'Content-Type': 'application/json',
      ...(options.headers || {})
    },
    ...options
  })

  const contentType = response.headers.get('content-type') || ''
  const isJson = contentType.includes('application/json')
  const payload = isJson ? await response.json() : null

  if (!response.ok) {
    const detail = payload?.message || payload?.error || response.statusText
    const error = new Error(detail || `API request failed: ${response.status} ${response.statusText}`)
    error.status = response.status
    error.payload = payload
    throw error
  }

  if (response.status === 204 || !isJson) {
    return null
  }

  return payload
}

export const api = {
  homeOverview: () => request('/home/overview'),
  mapSummary: () => request('/map/summary'),
  mapProvider: () => request('/map/provider'),
  mapData: () => request('/map'),
  mapSearch: (query = '') => request(`/map/search?query=${encodeURIComponent(query)}`),
  recommendSpots: (interest = '') => request(`/spots/recommend?interest=${encodeURIComponent(interest)}`),
  searchSpots: (query = '') => request(`/spots/search?query=${encodeURIComponent(query)}`),
  planRoute: (payload) =>
    request('/route/plan', {
      method: 'POST',
      body: JSON.stringify(payload)
    }),
  routeSamples: () => request('/route/samples'),
  nearbyFacilities: (startNodeId, location = null) => {
    const locationQuery =
      location?.lat != null && location?.lon != null
        ? `&lat=${encodeURIComponent(location.lat)}&lon=${encodeURIComponent(location.lon)}`
        : ''
    return request(`/route/nearby?startNodeId=${encodeURIComponent(startNodeId)}${locationQuery}`)
  },
  currentLocationContext: (lat, lon, category = '', keyword = '', limit = 10) =>
    request(
      `/route/current-location?lat=${encodeURIComponent(lat)}&lon=${encodeURIComponent(lon)}&category=${encodeURIComponent(
        category
      )}&keyword=${encodeURIComponent(keyword)}&limit=${encodeURIComponent(limit)}`
    ),
  recommendFoods: (cuisine = '', orderBy = 'rating', startNodeId = '') =>
    request(
      `/foods/recommend?cuisine=${encodeURIComponent(cuisine)}&orderBy=${encodeURIComponent(orderBy)}${
        startNodeId ? `&startNodeId=${encodeURIComponent(startNodeId)}` : ''
      }`
    ),
  recommendDiaries: (interest = '', orderBy = 'popularity', topK = 10) =>
    request(
      `/diaries/recommend?interest=${encodeURIComponent(interest)}&orderBy=${encodeURIComponent(orderBy)}&topK=${encodeURIComponent(topK)}`
    ),
  listDiaries: (destination = '', orderBy = 'popularity') =>
    request(
      `/diaries?orderBy=${encodeURIComponent(orderBy)}${destination ? `&destination=${encodeURIComponent(destination)}` : ''}`
    ),
  authorDiaries: (name = '') => request(`/diaries/author${name ? `?name=${encodeURIComponent(name)}` : ''}`),
  searchDiaries: (query = '') => request(`/diaries/search?query=${encodeURIComponent(query)}`),
  exactDiary: (title = '') => request(`/diaries/exact?title=${encodeURIComponent(title)}`),
  getDiary: (id) => request(`/diaries/${encodeURIComponent(id)}`),
  viewDiary: (id) =>
    request(`/diaries/${encodeURIComponent(id)}/view`, {
      method: 'POST'
    }),
  rateDiary: (id, score) =>
    request(`/diaries/${encodeURIComponent(id)}/rating`, {
      method: 'POST',
      body: JSON.stringify({ score })
    }),
  diaryCompression: (id) => request(`/diaries/${encodeURIComponent(id)}/compression`),
  createDiary: (payload) =>
    request('/diaries', {
      method: 'POST',
      body: JSON.stringify(payload)
    }),
  generateAiDiary: (payload) =>
    request('/diaries/ai-generate', {
      method: 'POST',
      body: JSON.stringify(payload)
    }),
  updateDiary: (id, payload) =>
    request(`/diaries/${id}`, {
      method: 'PUT',
      body: JSON.stringify(payload)
    }),
  deleteDiary: (id) =>
    request(`/diaries/${id}`, {
      method: 'DELETE'
    }),
  users: () => request('/users'),
  login: (payload) =>
    request('/users/login', {
      method: 'POST',
      body: JSON.stringify(payload)
    }),
  register: (payload) =>
    request('/users/register', {
      method: 'POST',
      body: JSON.stringify(payload)
    }),
  updateUser: (id, payload) =>
    request(`/users/${id}`, {
      method: 'PUT',
      body: JSON.stringify(payload)
    }),
  amapConfig: () => request('/amap/config'),
  amapPlaces: (keywords = '热门景点', city = '北京', types = '', limit = 12) =>
    request(
      `/amap/places?keywords=${encodeURIComponent(keywords)}&city=${encodeURIComponent(city)}&types=${encodeURIComponent(
        types
      )}&limit=${encodeURIComponent(limit)}`
    ),
  amapScenic: (keywords = '热门景点', city = '北京', limit = 12) =>
    request(`/amap/scenic?keywords=${encodeURIComponent(keywords)}&city=${encodeURIComponent(city)}&limit=${encodeURIComponent(limit)}`),
  amapFoods: (keywords = '美食', city = '北京', location = '', limit = 12) =>
    request(
      `/amap/foods?keywords=${encodeURIComponent(keywords)}&city=${encodeURIComponent(city)}&limit=${encodeURIComponent(limit)}${
        location ? `&location=${encodeURIComponent(location)}` : ''
      }`
    ),
  amapWalkingRoute: (origin, destination) =>
    request(`/amap/route/walking?origin=${encodeURIComponent(origin)}&destination=${encodeURIComponent(destination)}`),
  rateAmapFood: (payload) =>
    request('/amap/foods/rating', {
      method: 'POST',
      body: JSON.stringify(payload)
    }),
  resolveInternalSite: (payload) =>
    request('/internal/sites/resolve', {
      method: 'POST',
      body: JSON.stringify(payload)
    }),
  internalMap: (siteId) => request(`/internal/sites/${encodeURIComponent(siteId)}/map`),
  internalRoute: (siteId, payload) =>
    request(`/internal/sites/${encodeURIComponent(siteId)}/route`, {
      method: 'POST',
      body: JSON.stringify(payload)
    }),
  internalNearby: (siteId, startNodeId, category = '', keyword = '', limit = 10) =>
    request(
      `/internal/sites/${encodeURIComponent(siteId)}/nearby?startNodeId=${encodeURIComponent(startNodeId)}&category=${encodeURIComponent(
        category
      )}&keyword=${encodeURIComponent(keyword)}&limit=${encodeURIComponent(limit)}`
    ),
  indoorBuildings: () => request('/internal/indoor/buildings'),
  indoorMap: (buildingId) => request(`/internal/indoor/buildings/${encodeURIComponent(buildingId)}/map`),
  indoorRoute: (buildingId, payload) =>
    request(`/internal/indoor/buildings/${encodeURIComponent(buildingId)}/route`, {
      method: 'POST',
      body: JSON.stringify(payload)
    })
}
