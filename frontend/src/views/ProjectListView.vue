<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message, type FormInstance } from 'antdv-next'
import {
  AppstoreOutlined,
  PlusOutlined,
  ReloadOutlined,
  SearchOutlined,
} from '@antdv-next/icons'
import dayjs, { type Dayjs } from 'dayjs'
import ProjectCard from '@/components/ProjectCard.vue'
import * as projectApi from '@/api/project'
import { useAuthStore } from '@/stores/auth'
import { useWorkspaceStore } from '@/stores/workspace'
import type { CreateProjectPayload, ProjectDto, ProjectStatus } from '@/types'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const workspaceStore = useWorkspaceStore()

const projects = ref<ProjectDto[]>([])
const total = ref(0)
const page = ref(1)
const size = 12
const keyword = ref('')
const status = ref<string>('')
const loading = ref(false)

const modalOpen = ref(false)
const saving = ref(false)
const formRef = ref<FormInstance>()

const form = reactive({
  name: '',
  projectKey: '',
  description: '',
  color: '#4F46E5',
  range: null as [Dayjs, Dayjs] | null,
  memberIds: [] as number[],
})

const rules = {
  name: [
    { required: true, message: '请输入项目名称', trigger: 'blur' },
    { max: 120, message: '项目名称过长', trigger: 'blur' },
  ],
  projectKey: [{ max: 10, message: '项目标识最多 10 个字符', trigger: 'blur' }],
}

const statusOptions = [
  { label: '全部状态', value: '' },
  { label: '规划中', value: 'PLANNING' },
  { label: '进行中', value: 'ACTIVE' },
  { label: '已暂停', value: 'PAUSED' },
  { label: '已完成', value: 'DONE' },
]

const swatches = ['#4F46E5', '#0EA5E9', '#16A34A', '#F59E0B', '#EF4444', '#8B5CF6', '#EC4899', '#0F172A']

const memberOptions = computed(() =>
  workspaceStore.members.map((item) => ({
    label: item.displayName,
    value: item.userId,
  })),
)

const currentWorkspaceName = computed(() => workspaceStore.currentName)
const isEmpty = computed(() => !loading.value && projects.value.length === 0)
const hasFilter = computed(() => Boolean(keyword.value.trim() || status.value))

async function load(): Promise<void> {
  if (!workspaceStore.currentId) {
    projects.value = []
    total.value = 0
    loading.value = false
    return
  }
  loading.value = true
  try {
    const result = await projectApi.listProjects({
      keyword: keyword.value.trim() || undefined,
      status: (status.value || undefined) as ProjectStatus | undefined,
      page: page.value - 1,
      size,
    })
    projects.value = result.items
    total.value = result.total
  } catch {
    projects.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function applyFilters(): void {
  page.value = 1
  void load()
}

function clearFilters(): void {
  keyword.value = ''
  status.value = ''
  applyFilters()
}

function onPageChange(next: number): void {
  page.value = next
  void load()
}

function openProject(id: number): void {
  void router.push(`/projects/${id}`)
}

function openCreate(): void {
  modalOpen.value = true
  void workspaceStore.fetchMembers().catch(() => undefined)
}

function resetForm(): void {
  form.name = ''
  form.projectKey = ''
  form.description = ''
  form.color = '#4F46E5'
  form.range = null
  form.memberIds = []
  formRef.value?.clearValidate()
}

async function submitCreate(): Promise<void> {
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  saving.value = true
  try {
    const payload: CreateProjectPayload = {
      name: form.name.trim(),
      description: form.description.trim() || undefined,
      color: form.color,
      projectKey: form.projectKey.trim().toUpperCase() || undefined,
      startDate: form.range?.[0]?.format('YYYY-MM-DD'),
      dueDate: form.range?.[1]?.format('YYYY-MM-DD'),
      memberIds: form.memberIds.length ? form.memberIds : undefined,
    }
    const created = await projectApi.createProject(payload)
    message.success(`项目「${created.name}」创建成功`)
    modalOpen.value = false
    resetForm()
    page.value = 1
    await load()
  } catch {
    // 拦截器已提示
  } finally {
    saving.value = false
  }
}

onMounted(() => {
  const initial = route.query.keyword
  if (typeof initial === 'string') keyword.value = initial
  void load()
})

watch(
  () => workspaceStore.currentId,
  () => {
    page.value = 1
    void load()
  },
)
</script>

<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h1 class="page-title">项目</h1>
        <p class="page-subtitle">
          {{ currentWorkspaceName }} · 共 {{ total }} 个项目，点击卡片进入项目详情
        </p>
      </div>
      <a-button type="primary" size="large" @click="openCreate">
        <PlusOutlined /> 新建项目
      </a-button>
    </div>

    <div class="toolbar surface">
      <a-input
        v-model:value="keyword"
        class="toolbar__search"
        placeholder="搜索项目名称或标识"
        allow-clear
        @press-enter="applyFilters"
      >
        <template #prefix><SearchOutlined class="toolbar__icon" /></template>
      </a-input>

      <a-select
        v-model:value="status"
        :options="statusOptions"
        class="toolbar__status"
        @change="applyFilters"
      />

      <a-button class="toolbar__refresh" @click="load">
        <ReloadOutlined />
      </a-button>

      <div class="toolbar__spacer"></div>
      <span class="toolbar__hint">
        <AppstoreOutlined /> 每页 {{ size }} 个
      </span>
    </div>

    <a-spin :spinning="loading" description="正在加载项目…">
      <div v-if="projects.length" class="project-grid">
        <ProjectCard
          v-for="item in projects"
          :key="item.id"
          :project="item"
          @open="openProject"
        />
      </div>

      <div v-else-if="!workspaceStore.currentId" class="surface empty-block">
        <a-empty
          :description="
            auth.user?.systemAdmin
              ? '当前没有工作区，先去「工作区管理」创建一个'
              : '你还没有被加入工作区，请联系系统管理员'
          "
        >
          <a-button
            v-if="auth.user?.systemAdmin"
            type="primary"
            @click="router.push('/admin/workspaces')"
          >
            去创建工作区
          </a-button>
        </a-empty>
      </div>

      <div v-else-if="isEmpty" class="surface empty-block">
        <a-empty
          :description="hasFilter ? '没有匹配的项目，试试换个关键词或状态' : '这个工作区还没有项目，创建第一个吧'"
        >
          <a-button v-if="hasFilter" @click="clearFilters">清空筛选条件</a-button>
          <a-button v-else type="primary" @click="openCreate">
            <PlusOutlined /> 新建项目
          </a-button>
        </a-empty>
      </div>
    </a-spin>

    <div v-if="total > size" class="pager">
      <a-pagination
        :current="page"
        :page-size="size"
        :total="total"
        :show-size-changer="false"
        :show-total="(count: number) => `共 ${count} 个项目`"
        @change="onPageChange"
      />
    </div>

    <a-modal
      v-model:open="modalOpen"
      title="新建项目"
      ok-text="创建项目"
      cancel-text="取消"
      width="580px"
      destroy-on-hidden
      :confirm-loading="saving"
      @ok="submitCreate"
      @cancel="resetForm"
    >
      <a-form ref="formRef" :model="form" :rules="rules" layout="vertical" class="create-form">
        <a-form-item label="项目名称" name="name">
          <a-input v-model:value="form.name" placeholder="例如：Astra PM 1.0 发布" :maxlength="120" />
        </a-form-item>

        <div class="form-row">
          <a-form-item label="项目标识" name="projectKey" extra="留空则按名称自动生成，如 AST">
            <a-input v-model:value="form.projectKey" placeholder="AST" :maxlength="10" />
          </a-form-item>

          <a-form-item label="起止日期" name="range">
            <a-range-picker
              v-model:value="form.range"
              class="form-range"
              :placeholder="['开始日期', '截止日期']"
              :presets="[
                { label: '本周', value: [dayjs().startOf('week'), dayjs().endOf('week')] },
                { label: '本月', value: [dayjs().startOf('month'), dayjs().endOf('month')] },
                { label: '未来 30 天', value: [dayjs(), dayjs().add(30, 'day')] },
              ]"
            />
          </a-form-item>
        </div>

        <a-form-item label="项目描述" name="description">
          <a-textarea
            v-model:value="form.description"
            placeholder="一句话说明这个项目要解决什么问题"
            :rows="3"
            :maxlength="2000"
            show-count
          />
        </a-form-item>

        <a-form-item label="项目颜色" name="color">
          <div class="swatches">
            <button
              v-for="color in swatches"
              :key="color"
              type="button"
              class="swatch"
              :class="{ 'swatch--active': form.color === color }"
              :style="{ background: color }"
              :aria-label="color"
              @click="form.color = color"
            />
          </div>
        </a-form-item>

        <a-form-item label="项目成员" name="memberIds" extra="仅可选择当前工作区的成员">
          <a-select
            v-model:value="form.memberIds"
            mode="multiple"
            :options="memberOptions"
            placeholder="选择参与项目的同事"
            :loading="workspaceStore.membersLoading"
            option-filter-prop="label"
          />
        </a-form-item>
      </a-form>
    </a-modal>
  </div>
</template>

<style scoped>
.toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px;
  margin-bottom: var(--astra-gap-lg);
  border-radius: var(--astra-radius);
}

.toolbar__search {
  width: 300px;
  max-width: 44vw;
}

.toolbar__icon {
  color: #a3aec4;
}

.toolbar__status {
  width: 140px;
}

.toolbar__refresh {
  color: var(--astra-text-secondary);
}

.toolbar__spacer {
  flex: 1;
}

.toolbar__hint {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--astra-text-muted);
  padding-right: 4px;
}

.project-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(292px, 1fr));
  gap: var(--astra-gap);
}

.empty-block {
  padding: 56px 0;
  border-style: dashed;
}

.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: var(--astra-gap-lg);
}

.create-form {
  margin-top: 8px;
}

.form-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1.25fr);
  gap: 12px;
}

.form-range {
  width: 100%;
}

.swatches {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  padding-top: 2px;
}

.swatch {
  width: 26px;
  height: 26px;
  border-radius: 8px;
  border: 2px solid transparent;
  cursor: pointer;
  outline: 2px solid transparent;
  outline-offset: 2px;
  transition: transform 0.15s ease, outline-color 0.15s ease;
}

.swatch:hover {
  transform: scale(1.08);
}

.swatch--active {
  outline-color: var(--astra-primary);
  border-color: #fff;
}

:deep(.ant-form-item) {
  margin-bottom: 18px;
}

:deep(.ant-form-item-label > label) {
  font-size: 13px;
  font-weight: 550;
  color: var(--astra-text-secondary);
}

@media (max-width: 720px) {
  .toolbar {
    flex-wrap: wrap;
  }

  .toolbar__search {
    width: 100%;
    max-width: none;
  }

  .form-row {
    grid-template-columns: minmax(0, 1fr);
    gap: 0;
  }
}
</style>
