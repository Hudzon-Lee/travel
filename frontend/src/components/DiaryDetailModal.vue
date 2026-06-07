<template>
  <div class="modal-backdrop" @click.self="$emit('close')">
    <div class="modal-panel diary-reader">
      <img class="diary-reader__cover" :src="coverImage" :alt="diary.title" @error="coverBroken = true" />

      <div class="modal-panel__header">
        <div class="modal-panel__title">
          <span class="diary-card__destination">{{ diary.destination }}</span>
          <h3>{{ diary.title }}</h3>
        </div>
        <div class="action-row compact">
          <button v-if="showNavigateAction" class="ghost-btn" @click="$emit('navigate', diary)">查看推荐导航</button>
          <button class="ghost-btn" @click="$emit('close')">关闭</button>
        </div>
      </div>

      <div class="modal-panel__meta">
        <span>作者：{{ diary.author }}</span>
        <span>评分：{{ Number(diary.rating).toFixed(1) }}</span>
        <span>评分人数：{{ diary.ratingCount || 1 }}</span>
        <span>热度：{{ diary.popularity }}</span>
      </div>

      <div class="rating-row" aria-label="日记评分">
        <button
          v-for="score in 5"
          :key="`diary-score-${score}`"
          class="star-btn"
          :class="{ active: score <= Math.round(diary.rating || 0) }"
          @click="$emit('rate', score)"
        >
          ★
        </button>
      </div>

      <div v-if="compression" class="notice">
        压缩存储：原始 {{ compression.originalBytes }} B，压缩 {{ compression.compressedBytes }} B，压缩率
        {{ Number(compression.compressionRatio * 100).toFixed(1) }}%
      </div>

      <div class="diary-card__tags">
        <span v-for="tag in diary.interests || []" :key="tag" class="tag">{{ tag }}</span>
      </div>

      <div class="modal-panel__content diary-reader__content">
        <article v-for="(section, index) in contentSections" :key="`section-${index}`" class="diary-reader__section">
          <p>{{ section.text }}</p>
          <video v-if="isVideo(section.image)" :src="section.image" controls></video>
          <img v-else-if="section.image && !brokenImages.has(section.image)" :src="section.image" :alt="diary.title" @error="brokenImages.add(section.image)" />
        </article>
        <div v-if="extraImages.length" class="diary-gallery">
          <template v-for="image in extraImages" :key="image">
            <video v-if="isVideo(image)" :src="image" controls></video>
            <img v-else :src="image" :alt="diary.title" @error="brokenImages.add(image)" />
          </template>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'

const props = defineProps({
  diary: {
    type: Object,
    required: true
  },
  showNavigateAction: {
    type: Boolean,
    default: false
  },
  compression: {
    type: Object,
    default: null
  }
})

const coverBroken = ref(false)
const brokenImages = reactive(new Set())
const coverImage = computed(() => {
  const source = props.diary.media?.[0]
  return !source || coverBroken.value ? textCoverUrl(props.diary) : source
})
const bodyImages = computed(() => props.diary.media?.slice(1) || [])
const contentSections = computed(() => {
  const chunks = (props.diary.content || '')
    .split(/\n{2,}/)
    .map((item) => item.trim())
    .filter(Boolean)

  if (!chunks.length) {
    return []
  }

  return chunks.map((text, index) => ({
    text,
    image: bodyImages.value[index] || ''
  }))
})
const extraImages = computed(() => bodyImages.value.slice(contentSections.value.length).filter((image) => !brokenImages.has(image)))

watch(
  () => props.diary.id,
  () => {
    coverBroken.value = false
    brokenImages.clear()
  }
)

function textCoverUrl(diary) {
  const title = escapeSvgText(diary.destination || diary.title || '旅行日记').slice(0, 20)
  const subtitle = escapeSvgText(diary.title || 'Travel Note').slice(0, 34)
  const svg = `
    <svg xmlns="http://www.w3.org/2000/svg" width="1200" height="720" viewBox="0 0 1200 720">
      <rect width="1200" height="720" fill="#eaf3ef"/>
      <rect x="80" y="70" width="1040" height="580" rx="22" fill="#ffffff" stroke="#cfe0d7" stroke-width="5"/>
      <text x="600" y="314" text-anchor="middle" font-family="Microsoft YaHei, Arial" font-size="76" font-weight="800" fill="#1f4f43">${title}</text>
      <text x="600" y="410" text-anchor="middle" font-family="Microsoft YaHei, Arial" font-size="36" fill="#557268">${subtitle}</text>
      <text x="600" y="520" text-anchor="middle" font-family="Arial" font-size="24" fill="#7f9189">TRAVEL DIARY</text>
    </svg>
  `
  return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`
}

function isVideo(url = '') {
  return /\.(mp4|webm|ogg)(\?|#|$)/i.test(url)
}

function escapeSvgText(text) {
  return String(text || '').replace(/[&<>"']/g, (char) => {
    const entities = { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&apos;' }
    return entities[char]
  })
}
</script>
