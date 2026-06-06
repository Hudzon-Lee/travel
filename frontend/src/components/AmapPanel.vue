<template>
  <div class="map-stage">
    <div ref="mapRef" class="amap-container"></div>
    <div v-if="!ready" class="map-empty">
      <strong>{{ statusTitle }}</strong>
      <span>{{ statusText }}</span>
    </div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'

const props = defineProps({
  config: {
    type: Object,
    default: null
  },
  places: {
    type: Array,
    default: () => []
  },
  selectedPlaceId: {
    type: String,
    default: ''
  },
  routePath: {
    type: Array,
    default: () => []
  }
})

const emit = defineEmits(['select'])

const mapRef = ref(null)
const ready = ref(false)
const initError = ref('')
let map = null
let AMapRef = null
let markers = []
let routeLine = null

const statusTitle = computed(() => {
  if (initError.value) return '高德地图加载失败'
  if (!props.config?.jsApiKey) return '等待高德地图配置'
  return '正在加载高德地图'
})

const statusText = computed(() => {
  if (initError.value) return initError.value
  if (!props.config?.jsApiKey) return '请配置 AMAP_JS_API_KEY 后刷新页面。'
  return '地图容器准备好后会自动渲染。'
})

function loadScript(src) {
  return new Promise((resolve, reject) => {
    const existing = document.querySelector(`script[src="${src}"]`)
    if (existing) {
      existing.addEventListener('load', resolve, { once: true })
      if (window.AMap) resolve()
      return
    }
    const script = document.createElement('script')
    script.src = src
    script.async = true
    script.onload = resolve
    script.onerror = reject
    document.head.appendChild(script)
  })
}

async function initMap() {
  if (!props.config?.jsApiKey || map || !mapRef.value) return
  initError.value = ''
  if (props.config.securityJsCode) {
    window._AMapSecurityConfig = { securityJsCode: props.config.securityJsCode }
  }
  try {
    await loadScript(`https://webapi.amap.com/maps?v=2.0&key=${props.config.jsApiKey}&plugin=AMap.Scale,AMap.ToolBar`)
  } catch {
    initError.value = '无法加载高德 JS API，请检查网络、Key 类型或安全密钥配置。'
    return
  }
  if (!window.AMap) {
    initError.value = '高德 JS API 未返回 AMap 对象，请检查 JS API Key 和安全密钥。'
    return
  }
  AMapRef = window.AMap
  map = new AMapRef.Map(mapRef.value, {
    zoom: 12,
    center: [116.397428, 39.90923],
    viewMode: '2D',
    mapStyle: 'amap://styles/normal'
  })
  map.addControl(new AMapRef.Scale())
  map.addControl(new AMapRef.ToolBar({ position: { right: '16px', top: '16px' } }))
  ready.value = true
  render()
}

function clearMarkers() {
  markers.forEach((marker) => marker.setMap(null))
  markers = []
}

function renderMarkers() {
  if (!map || !AMapRef) return
  clearMarkers()
  const bounds = []
  props.places.forEach((place) => {
    const marker = new AMapRef.Marker({
      position: [place.lon, place.lat],
      title: place.name,
      anchor: 'bottom-center'
    })
    marker.on('click', () => emit('select', place))
    marker.setLabel({
      direction: 'top',
      content: `<div class="amap-label${place.id === props.selectedPlaceId ? ' active' : ''}">${place.name}</div>`
    })
    marker.setMap(map)
    markers.push(marker)
    bounds.push([place.lon, place.lat])
  })
  if (bounds.length === 1) {
    map.setZoomAndCenter(15, bounds[0])
  } else if (bounds.length > 1) {
    map.setFitView(markers, false, [48, 48, 48, 48], 15)
  }
}

function renderRoute() {
  if (!map || !AMapRef) return
  if (routeLine) {
    routeLine.setMap(null)
    routeLine = null
  }
  if (props.routePath.length < 2) return
  const linePath = props.routePath.map((point) => [point.lon, point.lat])
  routeLine = new AMapRef.Polyline({
    path: linePath,
    strokeColor: '#d55336',
    strokeWeight: 7,
    strokeOpacity: 0.9,
    lineJoin: 'round'
  })
  routeLine.setMap(map)
  map.setFitView([routeLine, ...markers], false, [56, 56, 56, 56], 16)
}

function render() {
  renderMarkers()
  renderRoute()
}

watch(
  () => props.config,
  () => initMap().catch(console.error),
  { immediate: true, deep: true }
)

onMounted(() => {
  initMap().catch(console.error)
})

watch(
  () => [props.places, props.selectedPlaceId, props.routePath],
  render,
  { deep: true }
)

onBeforeUnmount(() => {
  clearMarkers()
  if (routeLine) routeLine.setMap(null)
  if (map) {
    map.destroy()
    map = null
  }
})
</script>
