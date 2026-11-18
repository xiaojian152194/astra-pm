<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { message } from 'antdv-next'
import {
  BellOutlined,
  CheckOutlined,
  ReloadOutlined,
} from '@antdv-next/icons'
import dayjs from 'dayjs'
import * as notificationApi from '@/api/notification'
import { useWorkspaceStore } from '@/stores/workspace'
import type { NotificationDto } from '@/types'

const router = useRouter()
const workspaceStore = useWorkspaceStore()

const items = ref<NotificationDto[]>([])
const unread = ref(0)
const loading = ref(false)
const loaded = ref(false)
const markingAll = ref(false)
const page = ref(1)
const size = 20
const total = ref(0)
const groupFilter = ref<string>('ALL')

interface TypeMeta {
  label: string
  color: string
}

const typeMeta: Record<string, TypeMeta> = {
  TASK_ASSIGNED: { label: '任务指派', color: '#4F46E5' },
  TASK_UPDATED: { label: '任务更新', color: '#0EA5E9' },
  TASK_DUE_SOON: { label: '即将到期', color: '#F59E0B' },
  TASK_OVERDUE: { label: '任务逾期', color: '#DC2626' },
  DUE_SOON: { label: '即将到期', color: '#F59E0B' },
  OVERDUE: { label: '已逾期', color: '#DC2626' },
  COMMENT: { label: '评论', color: '#8B5CF6' },
  COMMENT_ADDED: { label: '评论', color: '#8B5CF6' },
  MENTION: { label: '提及', color: '#DB2777' },
  SYSTEM: { label: '系统', color: '#64748B' },
}

const fallbackMeta: TypeMeta = { label: '系统', color: '#94A3B8' }

interface FilterDef {
  key: string
  label: string
  types: string[]
  /** true 表示「未识别类型统一归到系统」 */
  rest?: boolean
}

const filters: FilterDef[] = [
  { key: 'ALL', label: '全部', types: [] },
  { key: 'TASK_ASSIGNED', label: '任务指派', types: ['TASK_ASSIGNED'] },
  { key: 'COMMENT', label: '评论与提及', types: ['COMMENT', 'COMMENT_ADDED', 'MENTION'] },
  { key: 'DUE_SOON', label: '即将到期', types: ['DUE_SOON', 'TASK_DUE_SOON'] },
  { key: 'OVERDUE', label: '逾期', types: ['OVERDUE', 'TASK_OVERDUE'] },
  { key: 'SYSTEM', label: '系统', types: ['SYSTEM'], rest: true },
]

const knownTypes = computed(() => {
  const set = new Set<string>()
  for (const filter of filters) {
    if (filter.rest) continue
    for (const type of filter.types) set.add(type)
  }
  return set
})

function filterMatches(filter: FilterDef, type: string): boolean {
  if (filter.key === 'ALL') return true
  if (filter.types.includes(type)) return true
  return Boolean(filter.rest) && !knownTypes.value.has(type)
}

const visibleItems = computed<NotificationDto[]>(() => {
  const filter = filters.find((item) => item.key === groupFilter.value) ?? filters[0]
  if (!filter) return items.value
  return items.value.filter((item) => filterMatches(filter, item.type))
})

function countOf(key: string): number {
  if (key === 'ALL') return items.value.length
  const filter = filters.find((item) => item.key === key)
  if (!filter) return 0
  return items.value.filter((item) => filterMatches(filter, item.type)).length
}

const unreadInPage = computed(() => items.value.filter((item) => !item.read).length)
const isEmpty = computed(() => !loading.value && loaded.value && items.value.length === 0)
const isFilteredEmpty = computed(
  () => !loading.value && items.value.length > 0 && visibleItems.value.length === 0,
)

function metaOf(type: string): TypeMeta {
  return typeMeta[type] ?? fallbackMeta
}

function timeLabel(value: string): string {
  const time = dayjs(value)
  const minutes = dayjs().diff(time, 'minute')
  if (minutes < 1) return '刚刚'
  if (minutes < 60) return `${minutes} 分钟前`
  const hours = dayjs().diff(time, 'hour')
  if (hours < 24) return `${hours} 小时前`
  const days = dayjs().diff(time, 'day')
  if (days < 7) return `${days} 天前`
  return time.format('YYYY-MM-DD HH:mm')
}

/** 后端 link 形如 /projects/12/tasks/34，路由只有项目详情，这里收敛到项目页 */
function resolveLink(link?: string | null): string | null {
  if (!link) return null
  const projectMatch = /^\/projects\/(\d+)/.exec(link)
  if (projectMatch?.[1]) return `/projects/${projectMatch[1]}`
  if (link.startsWith('/')) return link
  return null
}

function linkLabel(link?: string | null): string {
  const target = resolveLink(link)
  if (!target) return '无跳转链接'
  if (target.startsWith('/projects')) return '跳转到所属项目 →'
  return target
}

async function loadCount(): Promise<void> {
  try {
    const res = await notificationApi.unreadCount()
    unread.value = res.count ?? 0
  } catch {
    unread.value = 0
  }
}

async function load(): Promise<void> {
  if (!workspaceStore.currentId) {
    items.value = []
    total.value = 0
    loaded.value = true
    return
  }
  loading.value = true
  try {
    const result = await notificationApi.listNotifications(page.value - 1, size)
    items.value = result.items
    total.value = result.total
    if (result.page + 1 !== page.value) page.value = result.page + 1
  } catch {
    items.value = []
    total.value = 0
  } finally {
    loading.value = false
    loaded.value = true
  }
}

async function markRead(item: NotificationDto): Promise<void> {
  if (item.read) return
  const index = items.value.findIndex((row) => row.id === item.id)
  if (index >= 0) items.value[index] = { ...items.value[index], read: true }
  unread.value = Math.max(unread.value - 1, 0)
  try {
    await notificationApi.readOne(item.id)
  } catch {
    if (index >= 0) items.value[index] = { ...items.value[index], read: false }
    unread.value += 1
  }
}

async function markAllRead(): Promise<void> {
  if (markingAll.value || unread.value === 0) return
  markingAll.value = true
  try {
    const res = await notificationApi.readAll()
    items.value = items.value.map((row) => ({ ...row, read: true }))
    unread.value = 0
    message.success(res.updated ? `已将 ${res.updated} 条通知标记为已读` : '已全部标记为已读')
  } catch {
    // 拦截器已提示
  } finally {
    markingAll.value = false
  }
}

async function openItem(item: NotificationDto): Promise<void> {
  await markRead(item)
  const target = resolveLink(item.link)
  if (target) void router.push(target)
}

function onPageChange(next: number): void {
  page.value = next
  void load()
}

async function refresh(): Promise<void> {
  await Promise.all([load(), loadCount()])
}

onMounted(() => {
  void refresh()
})

watch(
  () => workspaceStore.currentId,
  () => {
    page.value = 1
    items.value = []
    loaded.value = false
    void refresh()
  },
)
</script>

<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h1 class="page-title">通知中心</h1>
        <p class="page-subtitle">
          {{ workspaceStore.currentName }} · 共 {{ total }} 条通知
          <template v-if="unread > 0">，<strong class="unread-count">{{ unread }}</strong> 条未读</template>
        </p>
      </div>
      <a-space>
        <a-button :loading="loading" @click="refresh">
          <ReloadOutlined /> 刷新
        </a-button>
        <a-button :disabled="unread === 0" :loading="markingAll" @click="markAllRead">
          <CheckOutlined /> 全部已读
        </a-button>
      </a-space>
    </div>

    <a-alert
      v-if="!workspaceStore.currentId"
      type="info"
      show-icon
      class="notice-alert"
      title="还没有选择工作区"
      description="切换到一个工作区后，这里会汇总指派、评论提及、到期提醒等站内通知。"
    />

    <div class="filters surface">
      <button
        v-for="filter in filters"
        :key="filter.key"
        type="button"
        class="filter"
        :class="{ 'filter--active': groupFilter === filter.key }"
        @click="groupFilter = filter.key"
      >
        {{ filter.label }}
        <span class="filter__count">{{ countOf(filter.key) }}</span>
      </button>
      <div class="filters__spacer"></div>
      <span class="filters__hint">
        <BellOutlined /> 本页 {{ unreadInPage }} 条未读 · 类型筛选作用于当前页
      </span>
    </div>

    <a-spin :spinning="loading" description="正在加载通知…">
      <div v-if="visibleItems.length" class="notice-list surface">
        <article
          v-for="item in visibleItems"
          :key="item.id"
          class="notice"
          :class="{ 'notice--unread': !item.read }"
          @click="openItem(item)"
        >
          <span class="notice__dot" :class="{ 'notice__dot--hidden': item.read }"></span>

          <div class="notice__body">
            <div class="notice__head">
              <a-tag variant="filled" :color="metaOf(item.type).color" class="notice__tag">
                {{ metaOf(item.type).label }}
              </a-tag>
              <span class="notice__title">{{ item.title }}</span>
              <span class="notice__time">{{ timeLabel(item.createdAt) }}</span>
            </div>

            <p v-if="item.body" class="notice__text">{{ item.body }}</p>

            <div class="notice__foot">
              <span class="notice__link">{{ linkLabel(item.link) }}</span>
              <a-button
                v-if="!item.read"
                type="link"
                size="small"
                class="notice__action"
                @click.stop="markRead(item)"
              >
                标记已读
              </a-button>
            </div>
          </div>
        </article>
      </div>

      <div v-else-if="isEmpty" class="surface empty-block">
        <a-empty
          :description="
            !workspaceStore.currentId ? '请先在左上角选择一个工作区' : '还没有任何通知'
          "
        >
          <a-button v-if="workspaceStore.currentId" type="primary" @click="router.push('/dashboard')">
            回到工作台
          </a-button>
        </a-empty>
        <p v-if="workspaceStore.currentId" class="empty-tip">
          被指派任务、有人 @ 你或任务临期时，这里会出现提醒。
        </p>
      </div>

      <div v-else-if="isFilteredEmpty" class="surface empty-block">
        <a-empty description="当前类型下没有通知">
          <a-button @click="groupFilter = 'ALL'">查看全部通知</a-button>
        </a-empty>
      </div>
    </a-spin>

    <div v-if="total > size" class="pager">
      <a-pagination
        :current="page"
        :page-size="size"
        :total="total"
        :show-size-changer="false"
        :show-total="(count: number) => `共 ${count} 条通知`"
        @change="onPageChange"
      />
    </div>
  </div>
</template>

<style scoped>
.notice-alert {
  margin-bottom: var(--astra-gap);
  border-radius: var(--astra-radius);
}

.unread-count {
  color: var(--astra-primary);
  font-weight: 700;
}

/* 类型筛选 */
.filters {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 12px;
  margin-bottom: var(--astra-gap-lg);
  border-radius: var(--astra-radius);
  flex-wrap: wrap;
}

.filter {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 30px;
  padding: 0 12px;
  border: 1px solid var(--astra-border);
  border-radius: 999px;
  background: #fff;
  color: var(--astra-text-secondary);
  font-size: 12.5px;
  font-weight: 500;
  cursor: pointer;
  transition: all 0.16s ease;
}

.filter:hover {
  border-color: #cfd4e6;
  color: var(--astra-text);
}

.filter--active {
  background: var(--astra-primary-soft);
  border-color: #c7cdfb;
  color: var(--astra-primary);
  font-weight: 600;
}

.filter__count {
  font-size: 11px;
  color: var(--astra-text-muted);
  font-variant-numeric: tabular-nums;
}

.filter--active .filter__count {
  color: var(--astra-primary);
}

.filters__spacer {
  flex: 1;
}

.filters__hint {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  color: var(--astra-text-muted);
  padding-right: 2px;
}

/* 通知列表 */
.notice-list {
  display: flex;
  flex-direction: column;
  padding: 4px;
}

.notice {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 14px 12px;
  border-radius: 10px;
  cursor: pointer;
  transition: background 0.16s ease;
}

.notice + .notice {
  border-top: 1px solid #f1f3f9;
}

.notice:hover {
  background: #f8f9fe;
}

.notice__dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  flex: 0 0 7px;
  margin-top: 8px;
  background: var(--astra-primary);
  box-shadow: 0 0 0 3px rgba(79, 70, 229, 0.12);
}

.notice__dot--hidden {
  background: transparent;
  box-shadow: none;
}

.notice__body {
  flex: 1;
  min-width: 0;
}

.notice__head {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.notice__tag {
  flex: 0 0 auto;
  margin-inline-end: 0;
  font-size: 11px;
  font-weight: 600;
  padding-inline: 7px;
}

.notice__title {
  flex: 1;
  min-width: 0;
  font-size: 13.5px;
  color: var(--astra-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.notice--unread .notice__title {
  font-weight: 650;
  color: var(--astra-text);
}

.notice__time {
  flex: 0 0 auto;
  font-size: 11.5px;
  color: var(--astra-text-muted);
}

.notice__text {
  margin: 6px 0 0;
  font-size: 12.5px;
  line-height: 1.65;
  color: var(--astra-text-muted);
  word-break: break-word;
}

.notice--unread .notice__text {
  color: var(--astra-text-secondary);
  font-weight: 500;
}

.notice__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 6px;
}

.notice__link {
  font-size: 11.5px;
  color: var(--astra-text-muted);
}

.notice__action {
  padding: 0;
  height: auto;
  font-size: 12px;
}

.empty-block {
  padding: 52px 0;
  border-style: dashed;
  text-align: center;
}

.empty-tip {
  margin: 6px auto 0;
  max-width: 440px;
  font-size: 12.5px;
  color: var(--astra-text-muted);
}

.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: var(--astra-gap-lg);
}

@media (max-width: 760px) {
  .notice__title {
    white-space: normal;
  }

  .filters__spacer,
  .filters__hint {
    display: none;
  }
}
</style>
