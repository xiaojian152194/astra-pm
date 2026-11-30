<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import * as api from '@/api'
import type { ProjectDto } from '@/types'

const router = useRouter()
const projects = ref<ProjectDto[]>([])
const keyword = ref('')
const loading = ref(true)

async function load(): Promise<void> {
  loading.value = true
  try {
    const res = await api.listProjects({ keyword: keyword.value.trim() || undefined, size: 50 })
    projects.value = res.items
  } catch {
    projects.value = []
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="page">
    <header class="head">
      <h1 class="head__title">项目</h1>
      <span class="muted">共 {{ projects.length }} 个</span>
    </header>

    <am-input
      v-model:value="keyword"
      placeholder="搜索项目名称"
      clearable
      class="search"
      @change="load"
    />

    <div v-if="projects.length" class="stack">
      <article
        v-for="project in projects"
        :key="project.id"
        class="project surface"
        @click="router.push(`/projects/${project.id}`)"
      >
        <div class="project__head">
          <span class="project__dot" :style="{ background: project.color || '#4F46E5' }"></span>
          <span class="project__key">{{ project.projectKey }}</span>
          <span class="project__status">{{ project.status === 'ACTIVE' ? '进行中' : project.status }}</span>
        </div>
        <h2 class="project__name">{{ project.name }}</h2>
        <p class="project__desc">{{ project.description || '暂无描述' }}</p>

        <div class="project__bar">
          <div class="project__bar-fill" :style="{ width: `${project.progress}%` }"></div>
        </div>
        <p class="project__meta">{{ project.doneCount }} / {{ project.taskCount }} 个任务已完成 · {{ project.progress }}%</p>
      </article>
    </div>

    <am-empty v-else-if="!loading" description="还没有项目" />
    <div v-else class="loading"><am-spin /></div>
  </div>
</template>

<style scoped>
.head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: 12px;
}

.head__title {
  margin: 0;
  font-size: 20px;
  font-weight: 700;
}

.search {
  margin-bottom: 12px;
}

.project {
  padding: 14px;
}

.project__head {
  display: flex;
  align-items: center;
  gap: 6px;
}

.project__dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
}

.project__key {
  font-size: 11px;
  color: var(--app-text-muted);
  font-family: ui-monospace, monospace;
}

.project__status {
  margin-left: auto;
  font-size: 11px;
  color: var(--app-text-muted);
}

.project__name {
  margin: 8px 0 4px;
  font-size: 15px;
  font-weight: 650;
}

.project__desc {
  margin: 0 0 10px;
  font-size: 12px;
  color: var(--app-text-secondary);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.project__bar {
  height: 6px;
  border-radius: 999px;
  background: #eef0f7;
  overflow: hidden;
}

.project__bar-fill {
  height: 100%;
  border-radius: 999px;
  background: linear-gradient(90deg, #6366f1, #4f46e5);
}

.project__meta {
  margin: 6px 0 0;
  font-size: 11.5px;
  color: var(--app-text-muted);
}

.loading {
  padding: 40px 0;
  display: flex;
  justify-content: center;
}
</style>
