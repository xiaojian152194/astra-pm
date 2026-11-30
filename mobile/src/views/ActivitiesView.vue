<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import dayjs from 'dayjs'
import * as api from '@/api'
import type { ActivityDto } from '@/api'

const router = useRouter()
const items = ref<ActivityDto[]>([])
const loading = ref(true)

const TYPE_LABEL: Record<string, string> = {
  TASK_CREATED: '新建任务',
  TASK_UPDATED: '更新任务',
  TASK_STATUS_CHANGED: '状态变更',
  COMMENT_ADDED: '评论',
  PROJECT_CREATED: '新建项目',
  MILESTONE_CREATED: '新建里程碑',
  SPRINT_STARTED: '开始迭代',
  MEMBER_JOINED: '成员加入',
}

function labelOf(type: string): string {
  return TYPE_LABEL[type] ?? type
}

async function load(): Promise<void> {
  loading.value = true
  try {
    const res = await api.listActivities({ size: 50 })
    items.value = res.items
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="page">
    <header class="bar">
      <button type="button" class="bar__back" @click="router.back()">‹</button>
      <strong>动态</strong>
      <button type="button" class="bar__action" @click="load">刷新</button>
    </header>

    <am-spin v-if="loading" />

    <div v-else-if="items.length" class="timeline">
      <article v-for="item in items" :key="item.id" class="event">
        <span class="event__dot"></span>
        <div class="event__body surface">
          <div class="event__head">
            <span class="event__type">{{ labelOf(item.type) }}</span>
            <span class="muted">{{ dayjs(item.createdAt).format('MM-DD HH:mm') }}</span>
          </div>
          <p class="event__summary">{{ item.summary }}</p>
        </div>
      </article>
    </div>

    <am-empty v-else description="还没有动态" />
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

.timeline {
  position: relative;
  padding-left: 18px;
}

.timeline::before {
  content: '';
  position: absolute;
  left: 5px;
  top: 6px;
  bottom: 6px;
  width: 1px;
  background: var(--app-border);
}

.event {
  position: relative;
  margin-bottom: 10px;
}

.event__dot {
  position: absolute;
  left: -17px;
  top: 14px;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--am-color-primary);
  box-shadow: 0 0 0 3px #eef2ff;
}

.event__body {
  padding: 10px 12px;
}

.event__head {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 4px;
}

.event__type {
  font-size: 11.5px;
  font-weight: 600;
  color: var(--am-color-primary);
}

.event__summary {
  margin: 0;
  font-size: 13px;
  line-height: 1.6;
  color: var(--app-text-secondary);
}
</style>
