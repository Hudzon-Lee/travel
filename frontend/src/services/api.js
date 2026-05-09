const API_BASE = import.meta.env.VITE_API_BASE || '/api'

async function request(path, options = {}) {
  const response = await fetch(`${API_BASE}${path}`, {
    headers: {
      'Content-Type': 'application/json',
      ...(options.headers || {})
    },
    ...options
  })

  if (!response.ok) {
    throw new Error(`API request failed: ${response.status} ${response.statusText}`)
  }

  const contentType = response.headers.get('content-type') || ''
  if (response.status === 204 || !contentType.includes('application/json')) {
    return null
  }

  return response.json()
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
  recommendDiaries: (interest = '') => request(`/diaries/recommend?interest=${encodeURIComponent(interest)}`),
  listDiaries: (destination = '') => request(`/diaries${destination ? `?destination=${encodeURIComponent(destination)}` : ''}`),
  authorDiaries: (name = '') => request(`/diaries/author${name ? `?name=${encodeURIComponent(name)}` : ''}`),
  searchDiaries: (query = '') => request(`/diaries/search?query=${encodeURIComponent(query)}`),
  getDiary: (id) => request(`/diaries/${encodeURIComponent(id)}`),
  createDiary: (payload) =>
    request('/diaries', {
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
    })
}
