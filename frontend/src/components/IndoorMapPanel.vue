<template>
  <div class="indoor-shell">
    <div class="indoor-toolbar">
      <div>
        <strong>{{ building?.name || '教学楼室内导航' }}</strong>
        <span>{{ activeFloor }}F 平面图</span>
      </div>
      <div class="floor-tabs">
        <button
          v-for="floor in floors"
          :key="floor.floor"
          type="button"
          :class="{ active: floor.floor === activeFloor }"
          @click="activeFloor = floor.floor"
        >
          {{ floor.name }}
        </button>
      </div>
    </div>

    <svg class="indoor-map" viewBox="0 0 190 128" role="img">
      <defs>
        <marker id="indoor-arrow" markerHeight="7" markerWidth="7" orient="auto" refX="6" refY="3.5">
          <path d="M0,0 L7,3.5 L0,7 Z" fill="#d55336" />
        </marker>
      </defs>
      <rect x="8" y="8" width="174" height="112" rx="8" class="indoor-building" />
      <path d="M22 58 H168" class="indoor-corridor" />
      <path d="M86 18 V108" class="indoor-corridor" />
      <path d="M126 18 V108" class="indoor-corridor secondary" />
      <path v-if="floorRoutePoints.length > 1" :d="routeD" class="indoor-route" marker-end="url(#indoor-arrow)" />

      <g v-for="node in floorNodes" :key="node.id" class="indoor-node" :class="[node.type, { route: routeNodeIds.has(node.id) }]">
        <rect
          v-if="node.type === 'room'"
          :x="node.x - 12"
          :y="node.y - 7"
          width="24"
          height="14"
          rx="3"
        />
        <circle v-else :cx="node.x" :cy="node.y" :r="node.type === 'elevator' ? 5.5 : 4.5" />
        <text :x="node.x" :y="node.y + labelOffset(node)" text-anchor="middle">{{ shortName(node) }}</text>
      </g>
    </svg>

    <div class="indoor-legend">
      <span><i class="room"></i>房间</span>
      <span><i class="elevator"></i>电梯</span>
      <span><i class="service"></i>设施</span>
      <span><i class="route"></i>路线</span>
    </div>
  </div>
</template>

<script setup>
import { computed, ref, watch } from 'vue'

const props = defineProps({
  building: {
    type: Object,
    default: null
  },
  floors: {
    type: Array,
    default: () => []
  },
  nodes: {
    type: Array,
    default: () => []
  },
  route: {
    type: Object,
    default: null
  }
})

const activeFloor = ref(1)

const routeNodeIds = computed(() => new Set((props.route?.path || []).map((node) => node.id)))
const routeFloors = computed(() => [...new Set((props.route?.path || []).map((node) => node.floor))])

const floorNodes = computed(() => props.nodes.filter((node) => node.floor === activeFloor.value))
const floorRoutePoints = computed(() => (props.route?.path || []).filter((node) => node.floor === activeFloor.value))
const routeD = computed(() =>
  floorRoutePoints.value
    .map((node, index) => `${index === 0 ? 'M' : 'L'} ${node.x} ${node.y}`)
    .join(' ')
)

watch(
  () => props.route,
  () => {
    if (routeFloors.value.length) {
      activeFloor.value = routeFloors.value[0]
    }
  },
  { deep: true }
)

watch(
  () => props.floors,
  () => {
    if (!props.floors.some((floor) => floor.floor === activeFloor.value)) {
      activeFloor.value = props.floors[0]?.floor || 1
    }
  },
  { immediate: true, deep: true }
)

function shortName(node) {
  if (node.type === 'elevator') return '电梯'
  if (node.type === 'stairs') return '楼梯'
  if (node.type === 'toilet') return '卫'
  if (node.type === 'water') return '水'
  if (node.type === 'entrance') return '大门'
  if (node.type === 'room') return node.name.replace(/^(\d{3})?/, '').slice(0, 4)
  return node.name.slice(0, 4)
}

function labelOffset(node) {
  return node.type === 'room' ? 3 : -8
}
</script>
