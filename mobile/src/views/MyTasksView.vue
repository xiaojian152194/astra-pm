<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import dayjs from 'dayjs'
import * as api from '@/api'
import type { TaskDto } from '@/types'

const router = useRouter()
const tasks = ref<TaskDto[]>([])
const loading = ref(true)
const filter = ref<'open' | 'all'>('open')

const groups = computed(() => {
  const today = dayjs().startOf('day')
  const weekEnd = today.add(7, 'day')
  const buckets: Record<string, TaskDto[]> = { 逾期: [], 今天: [], 本周: [], 以后: [], 无日期: [] }

  for (const task of tasks.value) {
    if (filter.value === 'open' && task.status === 'DONE') continue
    if (!task.dueDate) {
      buckets['无日期'].push(task)
      continue
    }
    const due = dayjs(task.dueDate).startOf('day')
    if (due.isBefore(today)) buckets['逾期'].push(task)
    else if (due.isSame(today)) buckets['今天'].push(task)
    else if (due.isBefore(weekEnd)) buckets['本周'].push(task)
    else buckets['以后'].push(task)
  }
  return Object.entries(buckets).filter(([, list]) => list.length)
})

async function load(): Promise<void> {
  loading.value = true
  try {
    const res = await api.listMyTasks({ size: 100 })
    tasks.value = res.items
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
      <strong>我的任务</strong>
      <button type="button" class="bar__action" @click="load">刷新</button>
    </header>

    <div class="segmented">
      <button type="button" :class="{ active: filter === 'open' }" @click="filter = 'open'">未完成</button>
      <button type="button" :class="{ active: filter === 'all' }" @click="filter = 'all'">全部</button>
    </div>

    <am-spin v-if="loading" />

    <template v-else-if="groups.length">
      <section v-for="[name, list] in groups" :key="name" class="group">
        <div class="group__head">
          <span>{{ name }}</span>
          <span class="muted">{{ list.length }}</span>
        </div>
        <div class="stack">
          <article
            v-for="task in list"
            :key="task.id"
            class="task surface"
            @click="router.push(`/tasks/${task.id}`)"
          >
            <div class="task__top">
              <span class="task__key">{{ task.taskKey }}</span>
              <span class="task__due" :class="{ 'task__due--overdue': name === '逾期' }">
                {{ task.dueDate ? dayjs(task.dueDate).format('MM-DD') : '无截止' }}
              </span>
            </div>
            <h3 class="task__title">{{ task.title }}</h3>
            <p class="task__meta">{{ task.projectName }} · {{ task.status }}</p>
          </article>
        </div>
      </section>
    </template>

    <am-empty v-else description="没有匹配的任务" />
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

.segmented {
  display: inline-flex;
  padding: 3px;
  border-radius: 10px;
  background: #eef0f7;
  margin-bottom: 14px;
}

.segmented button {
  border: none;
  background: none;
  padding: 6px 18px;
  border-radius: 8px;
  font-size: 12.5px;
  color: var(--app-text-secondary);
}

.segmented button.active {
  background: #fff;
  color: var(--am-color-primary);
  font-weight: 600;
}

.group {
  margin-bottom: 16px;
}

.group__head {
  display: flex;
  justify-content: space-between;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--app-text-secondary);
  margin-bottom: 8px;
}

.task {
  padding: 11px 12px;
}

.task__top {
  display: flex;
  justify-content: space-between;
}

.task__key {
  font-size: 11px;
  color: var(--app-text-muted);
  font-family: ui-monospace, monospace;
}

.task__due {
  font-size: 11px;
  color: var(--app-text-muted);
}

.task__due--overdue {
  color: #e11d48;
  font-weight: 600;
}

.task__title {
  margin: 6px 0 4px;
  font-size: 14px;
  font-weight: 600;
  line-height: 1.45;
}

.task__meta {
  margin: 0;
  font-size: 11.5px;
  color: var(--app-text-muted);
}
</style>
