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
  nodes: {
    type: Array,
    default: () => []
  },
  facilities: {
    type: Array,
    default: () => []
  },
  geoPoints: {
    type: Object,
    default: () => ({})
  },
  selectedNodeId: {
    type: String,
    default: ''
  },
  routeNodeIds: {
    type: Array,
    default: () => []
  },
  routeGeoPath: {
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
let hasFocusedRoute = false

const statusTitle = computed(() => {
  if (initError.value) return '高德地图加载失败'
  if (!props.config?.jsApiKey) return '等待高德地图配置'
  return '正在加载高德地图'
})

const statusText = computed(() => {
  if (initError.value) return initError.value
  if (!props.config?.jsApiKey) return '请配置 AMAP_JS_API_KEY 后刷新页面。'
  return '校区设施点会叠加在高德地图底图上。'
})

const facilityNodeIds = computed(() => new Set(props.facilities.map((facility) => facility.nearNodeId)))

const visibleNodes = computed(() =>
  props.nodes.filter((node) => {
    if (!props.geoPoints?.[node.id]) return false
    return node.type !== 'junction' || facilityNodeIds.value.has(node.id) || props.selectedNodeId === node.id
  })
)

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
    zoom: 16,
    center: [116.290663, 40.158009],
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
  visibleNodes.value.forEach((node) => {
    const point = props.geoPoints[node.id]
    const marker = new AMapRef.Marker({
      position: [point.lon, point.lat],
      title: node.name,
      anchor: 'bottom-center',
      content: `<div class="internal-amap-marker ${markerClass(node)}">${markerIcon(node)}</div>`,
      extData: { nodeId: node.id }
    })
    marker.on('click', () => emit('select', node))
    marker.setLabel({
      direction: 'top',
      content: `<div class="amap-label${node.id === props.selectedNodeId ? ' active' : ''}">${node.name}</div>`
    })
    marker.setMap(map)
    markers.push(marker)
    bounds.push([point.lon, point.lat])
  })
  if (props.routeGeoPath.length >= 2) return
  if (bounds.length === 1) {
    map.setZoomAndCenter(17, bounds[0])
  } else if (bounds.length > 1) {
    map.setFitView(markers, false, [44, 44, 44, 44], 18)
  }
}

function renderRoute() {
  if (!map || !AMapRef) return
  if (routeLine) {
    routeLine.setMap(null)
    routeLine = null
  }
  if (props.routeGeoPath.length < 2) {
    hasFocusedRoute = false
    return
  }
  routeLine = new AMapRef.Polyline({
    path: props.routeGeoPath.map((point) => [point.lon, point.lat]),
    strokeColor: '#d55336',
    strokeWeight: 8,
    strokeOpacity: 0.95,
    lineJoin: 'round',
    showDir: true,
    dirColor: '#ffffff'
  })
  routeLine.setMap(map)
  const routeNodeMarkers = markers.filter((marker) => props.routeNodeIds.includes(marker.getExtData()?.nodeId))
  map.setFitView([routeLine, ...routeNodeMarkers], false, [32, 32, 32, 32], 19)
  if (!hasFocusedRoute && props.routeGeoPath.length) {
    const middle = props.routeGeoPath[Math.floor(props.routeGeoPath.length / 2)]
    map.setZoomAndCenter(Math.max(map.getZoom(), 18), [middle.lon, middle.lat])
    hasFocusedRoute = true
  }
}

function render() {
  renderMarkers()
  renderRoute()
}

function markerClass(node) {
  if (node.id === props.selectedNodeId) return 'active'
  return node.type || 'facility'
}

function markerIcon(node) {
  if (node.type === 'gate') return '门'
  if (node.type === 'station') return '站'
  if (node.type === 'library') return '书'
  if (node.type === 'canteen' || node.type === 'cafe') return '食'
  if (node.type === 'hospital') return '医'
  if (node.type === 'sports') return '体'
  if (node.type === 'dormitory') return '宿'
  if (node.type === 'shop') return '店'
  return '点'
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
  () => [props.nodes, props.facilities, props.geoPoints, props.selectedNodeId, props.routeNodeIds, props.routeGeoPath],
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
