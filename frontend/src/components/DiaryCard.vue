<template>
  <article class="diary-card" :class="{ mine: isMine }" @click="$emit('open', diary)">
    <img class="diary-card__cover" :src="coverImage" :alt="diary.title" @error="coverBroken = true" />
    <div class="diary-card__body">
      <div class="diary-card__head">
        <span class="diary-card__destination">{{ diary.destination }}</span>
        <span class="diary-card__rating">★ {{ Number(diary.rating).toFixed(1) }}</span>
      </div>
      <h3>{{ diary.title }}</h3>
      <p class="diary-card__excerpt">{{ diary.content }}</p>
      <div class="diary-card__tags">
        <span v-for="tag in diary.interests || []" :key="tag" class="tag">{{ tag }}</span>
      </div>
      <div class="diary-card__meta">
        <strong>{{ diary.author }}</strong>
        <span>热度 {{ diary.popularity }}</span>
      </div>
      <div v-if="showNavigateAction" class="action-row compact">
        <button class="ghost-btn" @click.stop="$emit('navigate', diary)">查看推荐导航</button>
      </div>
      <div v-if="showActions" class="action-row compact">
        <button class="ghost-btn" @click.stop="$emit('edit', diary)">编辑</button>
        <button class="ghost-btn danger" @click.stop="$emit('delete', diary)">删除</button>
      </div>
    </div>
  </article>
</template>

<script setup>
import { computed, ref, watch } from 'vue'

const props = defineProps({
  diary: {
    type: Object,
    required: true
  },
  isMine: {
    type: Boolean,
    default: false
  },
  showActions: {
    type: Boolean,
    default: false
  },
  showNavigateAction: {
    type: Boolean,
    default: false
  }
})

const coverBroken = ref(false)
const coverImage = computed(() => {
  const source = props.diary.media?.[0]
  return !source || coverBroken.value ? textCoverUrl(props.diary) : source
})

watch(
  () => props.diary.id,
  () => {
    coverBroken.value = false
  }
)

function textCoverUrl(diary) {
  const title = escapeSvgText(diary.destination || diary.title || '旅行日记').slice(0, 18)
  const subtitle = escapeSvgText(diary.title || 'Travel Note').slice(0, 28)
  const svg = `
    <svg xmlns="http://www.w3.org/2000/svg" width="900" height="520" viewBox="0 0 900 520">
      <rect width="900" height="520" fill="#eaf3ef"/>
      <rect x="54" y="48" width="792" height="424" rx="18" fill="#ffffff" stroke="#cfe0d7" stroke-width="4"/>
      <text x="450" y="230" text-anchor="middle" font-family="Microsoft YaHei, Arial" font-size="54" font-weight="800" fill="#1f4f43">${title}</text>
      <text x="450" y="304" text-anchor="middle" font-family="Microsoft YaHei, Arial" font-size="28" fill="#557268">${subtitle}</text>
      <text x="450" y="384" text-anchor="middle" font-family="Arial" font-size="20" fill="#7f9189">TRAVEL DIARY</text>
    </svg>
  `
  return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`
}

function escapeSvgText(text) {
  return String(text || '').replace(/[&<>"']/g, (char) => {
    const entities = { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&apos;' }
    return entities[char]
  })
}
</script>
