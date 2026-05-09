<template>
  <div class="panel map-panel">
    <div class="panel-header">
      <h2>沙河校区路网示意</h2>
      <p>示意图基于 OSM 路网抽取而来，重点建筑与真实地图点位自动对应。</p>
    </div>
    <div class="map-legend">
      <span><i class="legend-dot base"></i>基础路网</span>
      <span><i class="legend-dot active"></i>当前规划路线</span>
      <span><i class="legend-dot node"></i>校园节点</span>
    </div>
    <svg v-if="sampledNodes.length" class="map-svg" :viewBox="viewBox">
      <polyline
        v-if="routePolyline.length > 1"
        :points="routePolyline.map((point) => `${point.x},${point.y}`).join(' ')"
        class="map-route-polyline"
      />
      <line
        v-for="edge in sampledEdges"
        :key="`${edge.from}-${edge.to}`"
        :x1="scaledPoint(edge.from).x"
        :y1="scaledPoint(edge.from).y"
        :x2="scaledPoint(edge.to).x"
        :y2="scaledPoint(edge.to).y"
        class="map-edge"
      />
      <line
        v-for="segment in routeSegments"
        :key="`${segment.from}-${segment.to}`"
        :x1="scaledPoint(segment.from).x"
        :y1="scaledPoint(segment.from).y"
        :x2="scaledPoint(segment.to).x"
        :y2="scaledPoint(segment.to).y"
        class="map-edge active"
      />
      <g v-for="node in sampledNodes" :key="node.id">
        <circle :cx="scaledPoint(node.id).x" :cy="scaledPoint(node.id).y" r="4" class="map-node" />
        <text
          v-if="node.type !== 'junction' || highlightedNodeIds.has(node.id)"
          :x="scaledPoint(node.id).x + 6"
          :y="scaledPoint(node.id).y - 6"
          class="map-label"
        >
          {{ node.name }}
        </text>
      </g>
    </svg>
    <div v-else class="empty-state">当前没有可展示的路网数据。</div>
  </div>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  nodes: {
    type: Array,
    default: () => []
  },
  edges: {
    type: Array,
    default: () => []
  },
  geoPoints: {
    type: Object,
    default: () => ({})
  },
  routeSegments: {
    type: Array,
    default: () => []
  },
  routePath: {
    type: Array,
    default: () => []
  },
  routeGeoPath: {
    type: Array,
    default: () => []
  }
})

const routeNodeIds = computed(() => new Set(props.routePath.map((node) => node.id)))
const keyNodeIds = computed(() => {
  const important = props.nodes.filter((node) => node.type !== 'junction').slice(0, 12).map((node) => node.id)
  return new Set([...important, ...routeNodeIds.value])
})
const sampledNodes = computed(() =>
  props.nodes.filter((node, index) => keyNodeIds.value.has(node.id) || (node.type === 'junction' && routeNodeIds.value.has(node.id)) || index % 16 === 0)
)
const sampledEdges = computed(() => {
  if (props.routeSegments.length) {
    return props.routeSegments
  }
  return props.edges.filter((edge) => keyNodeIds.value.has(edge.from) && keyNodeIds.value.has(edge.to)).slice(0, 24)
})
const routePolyline = computed(() => props.routeGeoPath.map((point) => scaledGeoPoint(point)))
const nodeMap = computed(() =>
  props.nodes.reduce((acc, node) => {
    acc[node.id] = node
    return acc
  }, {})
)

const highlightedNodeIds = computed(() => new Set(props.routeSegments.flatMap((segment) => [segment.from, segment.to])))

const bounds = computed(() => {
  const geoEntries = Object.values(props.geoPoints || {})
  if (geoEntries.length) {
    const lats = geoEntries.map((item) => item.lat)
    const lons = geoEntries.map((item) => item.lon)
    return {
      minLat: Math.min(...lats),
      maxLat: Math.max(...lats),
      minLon: Math.min(...lons),
      maxLon: Math.max(...lons)
    }
  }
  return {
    minLat: 0,
    maxLat: 100,
    minLon: 0,
    maxLon: 100
  }
})

const viewBox = computed(() => '0 0 960 620')

function scaledPoint(nodeId) {
  const node = nodeMap.value[nodeId]
  if (!node) {
    return { x: 0, y: 0 }
  }
  const geoPoint = props.geoPoints?.[nodeId]
  if (geoPoint) {
    return scaledGeoPoint(geoPoint)
  }
  return {
    x: 60 + node.coordinate.x * 4,
    y: 50 + node.coordinate.y * 4
  }
}

function scaledGeoPoint(point) {
  const paddingX = 60
  const paddingY = 50
  const width = 840
  const height = 520
  const rangeLon = Math.max(bounds.value.maxLon - bounds.value.minLon, 1e-6)
  const rangeLat = Math.max(bounds.value.maxLat - bounds.value.minLat, 1e-6)
  const x = paddingX + ((point.lon - bounds.value.minLon) / rangeLon) * width
  const y = paddingY + ((bounds.value.maxLat - point.lat) / rangeLat) * height
  return { x, y }
}
</script>
