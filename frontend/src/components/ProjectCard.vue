<script setup lang="ts">
import { computed } from 'vue'
import { Tag } from 'antdv-next'
import { CalendarOutlined, ProjectOutlined, TeamOutlined } from '@antdv-next/icons'
import dayjs from 'dayjs'
import type { ProjectDto, ProjectStatus } from '@/types'

const props = defineProps<{
  project: ProjectDto
}>()

const emit = defineEmits<{
  open: [id: number]
}>()

const statusMeta: Record<ProjectStatus, { label: string; color: string }> = {
  PLANNING: { label: '规划中', color: '#64748B' },
  ACTIVE: { label: '进行中', color: '#4F46E5' },
  PAUSED: { label: '已暂停', color: '#F59E0B' },
  DONE: { label: '已完成', color: '#16A34A' },
  ARCHIVED: { label: '已归档', color: '#94A3B8' },
}

const status = computed(() => statusMeta[props.project.status] ?? statusMeta.PLANNING)
const accent = computed(() => props.project.color || '#4F46E5')
const ownerInitial = computed(() => (props.project.ownerName || 'A').slice(0, 1).toUpperCase())
const description = computed(() => props.project.description || '暂无项目描述')
const dueText = computed(() => {
  const due = props.project.dueDate
  if (!due) return '未设置截止'
  const diff = dayjs(due).startOf('day').diff(dayjs().startOf('day'), 'day')
  if (diff < 0) return `已逾期 ${Math.abs(diff)} 天`
  if (diff === 0) return '今天到期'
  return `${dayjs(due).format('MM 月 DD 日')} 到期`
})
const dueOverdue = computed(
  () => Boolean(props.project.dueDate) && dayjs(props.project.dueDate as string).isBefore(dayjs(), 'day'),
)
</script>

<template>
  <article class="project-card surface astra-hoverable" @click="emit('open', project.id)">
    <span class="project-card__accent" :style="{ background: accent }"></span>

    <header class="project-card__head">
      <span class="project-card__key" :style="{ color: accent, background: `${accent}14` }">
        {{ project.projectKey }}
      </span>
      <Tag variant="filled" :color="status.color" class="project-card__status">
        {{ status.label }}
      </Tag>
    </header>

    <h3 class="project-card__name">{{ project.name }}</h3>
    <p class="project-card__desc">{{ description }}</p>

    <div class="project-card__progress">
      <div class="project-card__progress-top">
        <span>进度</span>
        <span class="project-card__progress-value">{{ project.progress }}%</span>
      </div>
      <a-progress
        :percent="project.progress"
        size="small"
        :show-info="false"
        :stroke-color="accent"
      />
      <div class="project-card__progress-hint">
        {{ project.doneCount }} / {{ project.taskCount }} 个任务已完成
      </div>
    </div>

    <footer class="project-card__foot">
      <div class="project-card__owner">
        <a-avatar :size="24" :style="{ backgroundColor: `${accent}1f`, color: accent, fontWeight: 600 }">
          {{ ownerInitial }}
        </a-avatar>
        <span class="project-card__owner-name">{{ project.ownerName }}</span>
      </div>
      <div class="project-card__meta">
        <span class="project-card__meta-item" title="任务数">
          <ProjectOutlined /> {{ project.taskCount }}
        </span>
        <span class="project-card__meta-item" title="成员数">
          <TeamOutlined /> {{ project.memberCount }}
        </span>
        <span
          class="project-card__meta-item project-card__meta-item--date"
          :class="{ 'project-card__meta-item--overdue': dueOverdue }"
          title="截止日期"
        >
          <CalendarOutlined /> {{ dueText }}
        </span>
      </div>
    </footer>
  </article>
</template>

<style scoped>
.project-card {
  position: relative;
  padding: 18px 18px 16px;
  cursor: pointer;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.project-card__accent {
  position: absolute;
  inset: 0 auto 0 0;
  width: 3px;
  border-radius: 3px 0 0 3px;
  opacity: 0.9;
}

.project-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.project-card__key {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 8px;
  border-radius: 6px;
  font-size: 11.5px;
  font-weight: 650;
  letter-spacing: 0.04em;
}

.project-card__status {
  margin-inline-end: 0;
  font-size: 11.5px;
  font-weight: 500;
}

.project-card__name {
  margin: 2px 0 0;
  font-size: 15.5px;
  font-weight: 620;
  letter-spacing: -0.01em;
  color: var(--astra-text);
  line-height: 1.45;
  display: -webkit-box;
  -webkit-line-clamp: 1;
  line-clamp: 1;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.project-card__desc {
  margin: 0;
  font-size: 12.5px;
  line-height: 1.6;
  color: var(--astra-text-muted);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  min-height: 40px;
}

.project-card__progress {
  margin-top: 2px;
}

.project-card__progress-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 11.5px;
  color: var(--astra-text-muted);
  margin-bottom: 2px;
}

.project-card__progress-value {
  font-weight: 650;
  color: var(--astra-text-secondary);
}

.project-card__progress-hint {
  font-size: 11.5px;
  color: var(--astra-text-muted);
  margin-top: 2px;
}

.project-card__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding-top: 10px;
  border-top: 1px dashed var(--astra-border);
  margin-top: auto;
}

.project-card__owner {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.project-card__owner-name {
  font-size: 12px;
  color: var(--astra-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 84px;
}

.project-card__meta {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 11.5px;
  color: var(--astra-text-muted);
  flex: 0 0 auto;
}

.project-card__meta-item {
  display: inline-flex;
  align-items: center;
  gap: 3px;
}

.project-card__meta-item--date {
  font-variant-numeric: tabular-nums;
}

.project-card__meta-item--overdue {
  color: var(--astra-danger);
  font-weight: 550;
}

:deep(.ant-progress) {
  margin: 0;
  line-height: 1;
}
</style>
