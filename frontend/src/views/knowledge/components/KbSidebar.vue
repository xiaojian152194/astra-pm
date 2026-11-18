<script setup lang="ts">
/**
 * 知识库左栏：知识库列表 + 新建 + 项目绑定管理 + 连接状态。
 * 所有副作用（请求、轮询）都在 KnowledgeView，这里只上抛事件。
 */
import { computed, reactive, ref } from 'vue'
import { message } from 'antdv-next'
import { DisconnectOutlined, LinkOutlined, PlusOutlined, ReloadOutlined } from '@antdv-next/icons'
import type { ProjectDto } from '@/types'
import type { KbBinding, KbInfo } from '@/types/kb'

const props = defineProps<{
  bases: KbInfo[]
  activeId: string | null
  loading?: boolean
  connected: boolean
  creating?: boolean
  bindings: KbBinding[]
  projects: ProjectDto[]
}>()

const emit = defineEmits<{
  (e: 'select', id: string): void
  (e: 'create', name: string, description: string): void
  (e: 'bind', kbId: string, kbName: string): void
  (e: 'unbind', bindingId: number): void
  (e: 'refresh'): void
}>()

const createOpen = ref(false)
const form = reactive({ name: '', description: '' })

const activeBase = computed(() => props.bases.find((item) => item.id === props.activeId) ?? null)

function projectName(projectId?: number | null): string {
  if (!projectId) return '工作区通用'
  return props.projects.find((item) => item.id === projectId)?.name ?? `项目 #${projectId}`
}

function openCreate(): void {
  form.name = ''
  form.description = ''
  createOpen.value = true
}

function submitCreate(): void {
  const name = form.name.trim()
  if (!name) {
    message.warning('给知识库起个名字')
    return
  }
  emit('create', name, form.description.trim())
  createOpen.value = false
}
</script>

<template>
  <aside class="kb-side">
    <div class="kb-side__head">
      <div class="kb-side__heading">
        <span class="kb-side__title">知识库</span>
        <span class="kb-side__count">{{ bases.length }}</span>
      </div>
      <div class="kb-side__head-actions">
        <a-tooltip title="刷新列表">
          <a-button size="small" :disabled="!connected" @click="emit('refresh')">
            <ReloadOutlined />
          </a-button>
        </a-tooltip>
        <a-button type="primary" size="small" :disabled="!connected" @click="openCreate">
          <PlusOutlined /> 新建
        </a-button>
      </div>
    </div>

    <div class="kb-side__list astra-scroll">
      <a-spin :spinning="loading" size="small">
        <button
          v-for="item in bases"
          :key="item.id"
          type="button"
          class="kb-item"
          :class="{ 'kb-item--active': item.id === activeId }"
          @click="emit('select', item.id)"
        >
          <span class="kb-item__top">
            <span class="kb-item__name">{{ item.name }}</span>
            <a-tag variant="filled" color="#4F46E5" class="kb-item__tag">
              {{ item.documentCount }} 篇
            </a-tag>
          </span>
          <span class="kb-item__desc">{{ item.description || '暂无描述' }}</span>
          <span class="kb-item__foot">
            <span class="kb-item__meta">{{ item.updatedAt || '未知时间' }}</span>
            <span
              class="kb-item__bind"
              role="button"
              tabindex="-1"
              @click.stop="emit('bind', item.id, item.name)"
            >
              <LinkOutlined /> 绑定到项目
            </span>
          </span>
        </button>

        <div v-if="!loading && !bases.length" class="kb-side__empty">
          <a-empty description="还没有知识库">
            <a-button v-if="connected" type="primary" size="small" @click="openCreate">
              <PlusOutlined /> 新建知识库
            </a-button>
          </a-empty>
        </div>
      </a-spin>
    </div>

    <div class="kb-side__bindings">
      <div class="kb-side__subhead">
        <span>项目绑定</span>
        <span class="kb-side__subcount">{{ bindings.length }}</span>
      </div>

      <div v-if="bindings.length" class="bind-list astra-scroll">
        <div v-for="binding in bindings" :key="binding.id" class="bind">
          <span class="bind__main">
            <span class="bind__kb">{{ binding.kbName }}</span>
            <span class="bind__arrow">→</span>
            <span class="bind__project">{{ projectName(binding.projectId) }}</span>
          </span>
          <a-tooltip title="解除绑定">
            <a-button type="text" size="small" danger @click="emit('unbind', binding.id)">
              <DisconnectOutlined />
            </a-button>
          </a-tooltip>
        </div>
      </div>
      <p v-else class="kb-side__hint">
        还没有绑定关系。点知识库卡片上的「绑定到项目」，AI 对话就能按项目范围检索。
      </p>
    </div>

    <div class="kb-side__status" :class="connected ? 'kb-side__status--ok' : 'kb-side__status--off'">
      <span class="status-dot"></span>
      {{ connected ? 'WeKnora 已连接' : 'WeKnora 未连接' }}
      <span v-if="activeBase" class="status-active">{{ activeBase.name }}</span>
    </div>

    <a-modal
      v-model:open="createOpen"
      title="新建知识库"
      ok-text="创建"
      cancel-text="取消"
      :confirm-loading="creating"
      destroy-on-hidden
      @ok="submitCreate"
    >
      <div class="create-form">
        <label class="create-form__label">名称</label>
        <a-input
          v-model:value="form.name"
          placeholder="例如：产品需求池"
          :maxlength="60"
          show-count
          @press-enter="submitCreate"
        />
        <label class="create-form__label">描述</label>
        <a-textarea
          v-model:value="form.description"
          placeholder="这个知识库放什么内容（可选）"
          :auto-size="{ minRows: 2, maxRows: 4 }"
          :maxlength="300"
          show-count
        />
      </div>
    </a-modal>
  </aside>
</template>

<style scoped>
.kb-side {
  width: 280px;
  flex: 0 0 280px;
  display: flex;
  flex-direction: column;
  min-height: 0;
  border-right: 1px solid var(--astra-border);
  background: #fbfbfe;
}

.kb-side__head {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 14px 14px 10px;
}

.kb-side__heading {
  display: flex;
  align-items: center;
  gap: 7px;
}

.kb-side__title {
  font-size: 14px;
  font-weight: 650;
  color: var(--astra-text);
}

.kb-side__count {
  min-width: 20px;
  height: 18px;
  padding: 0 6px;
  border-radius: 999px;
  background: #eef0f8;
  color: var(--astra-text-secondary);
  font-size: 11px;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.kb-side__head-actions {
  display: flex;
  align-items: center;
  gap: 6px;
}

.kb-side__list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 0 8px 10px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.kb-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
  width: 100%;
  padding: 10px 11px;
  border: 1px solid transparent;
  border-radius: 10px;
  background: transparent;
  text-align: left;
  cursor: pointer;
  transition: background 0.15s ease, border-color 0.15s ease, box-shadow 0.15s ease;
}

.kb-item:hover {
  background: #f2f3fa;
}

.kb-item--active {
  background: #fff;
  border-color: #dfe3f4;
  box-shadow: 0 8px 18px -16px rgba(15, 23, 42, 0.8);
}

.kb-item__top {
  display: flex;
  align-items: center;
  gap: 8px;
}

.kb-item__name {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  font-weight: 550;
  color: var(--astra-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.kb-item__tag {
  flex: 0 0 auto;
  margin-inline-end: 0;
  font-size: 10.5px;
  border-radius: 999px;
  color: var(--astra-primary);
}

.kb-item__desc {
  font-size: 11.5px;
  line-height: 1.5;
  color: var(--astra-text-muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.kb-item__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
}

.kb-item__meta {
  font-size: 10.5px;
  color: #b4bccd;
}

.kb-item__bind {
  font-size: 11px;
  color: var(--astra-primary);
  opacity: 0;
  transition: opacity 0.15s ease;
  white-space: nowrap;
}

.kb-item:hover .kb-item__bind,
.kb-item--active .kb-item__bind {
  opacity: 1;
}

.kb-side__empty {
  padding: 26px 0;
}

.kb-side__bindings {
  flex: 0 0 auto;
  max-height: 40%;
  display: flex;
  flex-direction: column;
  border-top: 1px solid var(--astra-border);
  padding: 10px 14px 12px;
  gap: 8px;
  min-height: 0;
}

.kb-side__subhead {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.04em;
  text-transform: uppercase;
  color: var(--astra-text-muted);
}

.kb-side__subcount {
  font-size: 11px;
  color: #b4bccd;
}

.bind-list {
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-height: 0;
}

.bind {
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 5px 7px;
  border-radius: 8px;
  background: #fff;
  border: 1px solid var(--astra-border);
}

.bind__main {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: 11.5px;
}

.bind__kb {
  color: var(--astra-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.bind__arrow {
  color: #c3cad9;
}

.bind__project {
  color: var(--astra-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.kb-side__hint {
  margin: 0;
  font-size: 11.5px;
  line-height: 1.6;
  color: #b4bccd;
}

.kb-side__status {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  gap: 7px;
  padding: 9px 14px;
  border-top: 1px solid var(--astra-border);
  background: #f7f8fd;
  font-size: 11.5px;
  color: var(--astra-text-secondary);
}

.status-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #cbd5e1;
  flex: 0 0 7px;
}

.kb-side__status--ok .status-dot {
  background: var(--astra-success);
  box-shadow: 0 0 0 3px rgba(22, 163, 74, 0.14);
}

.kb-side__status--off .status-dot {
  background: var(--astra-warning);
  box-shadow: 0 0 0 3px rgba(245, 158, 11, 0.16);
}

.status-active {
  margin-left: auto;
  color: #b4bccd;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 110px;
}

.create-form {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

@media (max-width: 1180px) {
  .kb-side {
    width: 100%;
    flex: 0 0 auto;
    max-height: 340px;
    border-right: none;
    border-bottom: 1px solid var(--astra-border);
  }
}

.create-form__label {
  font-size: 12.5px;
  font-weight: 550;
  color: var(--astra-text-secondary);
  margin-top: 4px;
}
</style>
