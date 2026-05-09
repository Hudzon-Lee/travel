<template>
  <div class="modal-backdrop" @click.self="$emit('close')">
    <div class="modal-panel">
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
        <span>热度：{{ diary.popularity }}</span>
      </div>

      <div class="diary-card__tags">
        <span v-for="tag in diary.interests || []" :key="tag" class="tag">{{ tag }}</span>
      </div>

      <div class="modal-panel__content">
        <p>{{ diary.content }}</p>
      </div>
    </div>
  </div>
</template>

<script setup>
defineProps({
  diary: {
    type: Object,
    required: true
  },
  showNavigateAction: {
    type: Boolean,
    default: false
  }
})
</script>
