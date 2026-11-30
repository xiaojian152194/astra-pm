<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import dayjs from 'dayjs'
import { message } from '@antdv-next/mobile'
import * as api from '@/api'
import type { NotificationDto } from '@/types'

const router = useRouter()
const items = ref<NotificationDto[]>([])
const loading = ref(true)

async function load(): Promise<void> {
  loading.value = true
  try {
    const res = await api.listNotifications({ size: 50 })
    items.value = res.items
  } finally {
    loading.value = false
  }
}

async function readAll(): Promise<void> {
  try {
    await api.markAllRead()
    message.success('已全部标记为已读')
    await load()
  } catch {
    /* 拦截器已提示 */
  }
}

onMounted(load)
</script>

<template>
  <div class="page">
    <header class="bar">
      <button type="button" class="bar__back" @click="router.back()">‹</button>
      <strong>通知</strong>
      <button type="button" class="bar__action" @click="readAll">全部已读</button>
    </header>

    <am-spin v-if="loading" />

    <div v-else-if="items.length" class="stack">
      <article v-for="item in items" :key="item.id" class="notice surface" :class="{ 'notice--unread': !item.read }">
        <div class="notice__head">
          <strong>{{ item.title }}</strong>
          <span class="muted">{{ dayjs(item.createdAt).format('MM-DD HH:mm') }}</span>
        </div>
        <p v-if="item.body" class="notice__body">{{ item.body }}</p>
      </article>
    </div>

    <am-empty v-else description="还没有通知" />
  </div>
</template>

<style scoped>
.bar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}

.bar__back {
  width: 34px;
  height: 34px;
  border-radius: 10px;
  border: 1px solid var(--app-border);
  background: #fff;
  font-size: 20px;
  line-height: 1;
}

.bar__action {
  margin-left: auto;
  border: none;
  background: none;
  color: var(--am-color-primary);
  font-size: 12.5px;
}

.notice {
  padding: 12px 13px;
}

.notice--unread {
  border-left: 3px solid var(--am-color-primary);
}

.notice__head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
}

.notice__head strong {
  font-size: 13.5px;
}

.notice__body {
  margin: 6px 0 0;
  font-size: 12.5px;
  line-height: 1.65;
  color: var(--app-text-secondary);
}
</style>
