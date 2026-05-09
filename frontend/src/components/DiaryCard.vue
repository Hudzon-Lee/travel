<template>
  <article class="diary-card" :class="{ mine: isMine }" @click="$emit('open', diary)">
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
defineProps({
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
</script>
