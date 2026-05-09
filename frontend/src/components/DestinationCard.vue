<template>
  <article class="destination-card" :class="{ disabled: !destination.available }" @click="handleClick">
    <div class="destination-card__badge">{{ destination.badge }}</div>
    <h3>{{ destination.title }}</h3>
    <p>{{ destination.description }}</p>
    <div class="destination-card__meta">
      <span>{{ destination.region }}</span>
      <span>{{ destination.mode }}</span>
    </div>
    <div class="tag-row">
      <span v-for="tag in destination.tags" :key="tag" class="tag">{{ tag }}</span>
    </div>
    <div class="destination-card__footer">
      <strong>{{ destination.available ? '进入景点页' : '待扩展' }}</strong>
    </div>
  </article>
</template>

<script setup>
const props = defineProps({
  destination: {
    type: Object,
    required: true
  }
})

const emit = defineEmits(['open'])

function handleClick() {
  if (!props.destination.available) return
  emit('open', props.destination)
}
</script>
