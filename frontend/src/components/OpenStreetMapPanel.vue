<template>
  <div class="panel">
    <div class="panel-header">
      <h3>地图展示</h3>
    </div>
    <div ref="mapRef" class="leaflet-map"></div>
    <div class="map-meta">
      <span>中心：{{ provider.centerName }}</span>
    </div>
  </div>
</template>

<script setup>
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import L from 'leaflet'
import 'leaflet/dist/leaflet.css'

const props = defineProps({
  provider: {
    type: Object,
    required: true
  },
  searchResults: {
    type: Array,
    default: () => []
  },
  routeGeoPath: {
    type: Array,
    default: () => []
  },
  currentLocation: {
    type: Object,
    default: null
  },
  selectedResultId: {
    type: Number,
    default: null
  }
})

const mapRef = ref(null)
let mapInstance = null
let resultLayer = null
let routeLayer = null
let currentLocationLayer = null

function renderResults() {
  if (!mapInstance || !resultLayer) return
  resultLayer.clearLayers()

  if (!props.searchResults.length) {
    mapInstance.setView([props.provider.centerLat, props.provider.centerLon], props.provider.defaultZoom)
    return
  }

  const latlngs = []
  props.searchResults.forEach((item) => {
    const selected = props.selectedResultId === item.placeId
    const marker = L.circleMarker([item.lat, item.lon], {
      radius: selected ? 9 : 7,
      color: selected ? '#c8672d' : '#335f52',
      weight: 2,
      fillColor: selected ? '#d78352' : '#6ea18d',
      fillOpacity: 0.9
    }).bindPopup(`<strong>${item.displayName}</strong><br/>${item.typeLabel || item.displayType || '地点'}`)

    resultLayer.addLayer(marker)
    latlngs.push([item.lat, item.lon])

    if (selected) {
      marker.openPopup()
    }
  })

  if (latlngs.length === 1) {
    mapInstance.setView(latlngs[0], 16)
  } else {
    mapInstance.fitBounds(latlngs, { padding: [24, 24] })
  }
}

function renderRoute() {
  if (!mapInstance || !routeLayer) return
  routeLayer.clearLayers()
  if (!props.routeGeoPath.length) return

  const latlngs = props.routeGeoPath.map((point) => [point.lat, point.lon])
  const polyline = L.polyline(latlngs, {
    color: '#c8672d',
    weight: 5,
    opacity: 0.85
  }).addTo(routeLayer)

  props.routeGeoPath.forEach((point, index) => {
    L.circleMarker([point.lat, point.lon], {
      radius: index === 0 || index === props.routeGeoPath.length - 1 ? 7 : 4,
      color: '#89401f',
      weight: 2,
      fillColor: '#fff3e6',
      fillOpacity: 1
    })
      .bindTooltip(point.label, { permanent: false })
      .addTo(routeLayer)
  })

  mapInstance.fitBounds(polyline.getBounds(), { padding: [24, 24] })
}

function renderCurrentLocation() {
  if (!mapInstance || !currentLocationLayer) return
  currentLocationLayer.clearLayers()
  if (!props.currentLocation?.lat || !props.currentLocation?.lon) return

  const { lat, lon, mappedNodeName, accuracy } = props.currentLocation
  L.circleMarker([lat, lon], {
    radius: 8,
    color: '#1f5ea8',
    weight: 2,
    fillColor: '#4d9fff',
    fillOpacity: 0.95
  })
    .bindPopup(`<strong>当前位置</strong><br/>已映射到：${mappedNodeName || '当前位置附近'}`)
    .addTo(currentLocationLayer)

  if (accuracy) {
    L.circle([lat, lon], {
      radius: accuracy,
      color: '#4d9fff',
      weight: 1,
      fillColor: '#4d9fff',
      fillOpacity: 0.12
    }).addTo(currentLocationLayer)
  }
}

onMounted(() => {
  mapInstance = L.map(mapRef.value, {
    zoomControl: true
  }).setView([props.provider.centerLat, props.provider.centerLon], props.provider.defaultZoom)

  L.tileLayer(props.provider.tileUrl, {
    maxZoom: 19,
    attribution: props.provider.attribution
  }).addTo(mapInstance)

  resultLayer = L.layerGroup().addTo(mapInstance)
  routeLayer = L.layerGroup().addTo(mapInstance)
  currentLocationLayer = L.layerGroup().addTo(mapInstance)
  renderResults()
  renderRoute()
  renderCurrentLocation()
})

watch(
  () => [props.searchResults, props.selectedResultId],
  () => {
    renderResults()
  },
  { deep: true }
)

watch(
  () => props.routeGeoPath,
  () => {
    renderRoute()
  },
  { deep: true }
)

watch(
  () => props.currentLocation,
  () => {
    renderCurrentLocation()
  },
  { deep: true }
)

onBeforeUnmount(() => {
  if (mapInstance) {
    mapInstance.remove()
    mapInstance = null
  }
})
</script>
