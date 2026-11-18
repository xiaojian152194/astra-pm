<script setup lang="ts">
import { computed, h, onMounted, reactive, ref, watch } from 'vue'
import { message, Modal, Tag, type FormInstance, type TableColumnsType } from 'antdv-next'
import { UserAddOutlined } from '@antdv-next/icons'
import dayjs, { type Dayjs } from 'dayjs'
import http from '@/api/http'
import * as authApi from '@/api/auth'
import * as projectApi from '@/api/project'
import type {
  ProjectDto,
  ProjectMemberDto,
  ProjectStatus,
  UserDto,
} from '@/types'
import type { ProjectMemberRole } from '@/types/plan'

const props = defineProps<{
  projectId: number
  project: ProjectDto
  /** 可选：父级在项目 / 成员变更后自增，用于触发成员列表重新拉取 */
  version?: number
}>()

const emit = defineEmits<{
  updated: []
}>()

const statusMeta: Record<ProjectStatus, { label: string; color: string }> = {
  PLANNING: { label: '规划中', color: '#64748B' },
  ACTIVE: { label: '进行中', color: '#4F46E5' },
  PAUSED: { label: '已暂停', color: '#F59E0B' },
  DONE: { label: '已完成', color: '#16A34A' },
  ARCHIVED: { label: '已归档', color: '#94A3B8' },
}

const statusOptions = (Object.keys(statusMeta) as ProjectStatus[]).map((value) => ({
  value,
  label: statusMeta[value].label,
}))

const roleMeta: Record<ProjectMemberRole, { label: string; color: string }> = {
  LEAD: { label: '负责人', color: '#4F46E5' },
  MEMBER: { label: '成员', color: '#64748B' },
  VIEWER: { label: '只读', color: '#94A3B8' },
}

const roleOptions = (Object.keys(roleMeta) as ProjectMemberRole[]).map((value) => ({
  value,
  label: roleMeta[value].label,
}))

const swatches = ['#4F46E5', '#0EA5E9', '#16A34A', '#F59E0B', '#EF4444', '#8B5CF6', '#EC4899', '#0F172A']

const saving = ref(false)
const formRef = ref<FormInstance>()

const form = reactive({
  name: '',
  description: '',
  status: 'PLANNING' as ProjectStatus,
  color: '#4F46E5',
  startDate: null as Dayjs | null,
  dueDate: null as Dayjs | null,
})

const rules = {
  name: [
    { required: true, message: '请输入项目名称', trigger: 'blur' },
    { max: 120, message: '项目名称过长', trigger: 'blur' },
  ],
}

const members = ref<ProjectMemberDto[]>([])
const membersLoading = ref(false)

const addOpen = ref(false)
const adding = ref(false)
const addingFormRef = ref<FormInstance>()

const addForm = reactive({
  userId: null as number | null,
  role: 'MEMBER' as ProjectMemberRole,
})

const addRules = {
  userId: [{ required: true, message: '请选择要添加的成员', trigger: 'change' }],
}

const candidates = ref<UserDto[]>([])
const searching = ref(false)
const searchKeyword = ref('')
let searchTimer: ReturnType<typeof setTimeout> | null = null

const memberIds = computed(() => new Set(members.value.map((item) => item.userId)))

const candidateOptions = computed(() =>
  candidates.value
    .filter((user) => !memberIds.value.has(user.id))
    .map((user) => ({
      label: `${user.displayName}（${user.email}）`,
      value: user.id,
    })),
)

const memberColumns = computed<TableColumnsType<ProjectMemberDto>>(() => [
  {
    title: '成员',
    dataIndex: 'displayName',
    key: 'displayName',
    render: (_, record) =>
      h('div', { class: 'member' }, [
        h(
          'span',
          {
            class: 'member__avatar',
            style: {
              background: `${record.avatarColor || '#4F46E5'}1f`,
              color: record.avatarColor || '#4F46E5',
            },
          },
          (record.displayName || '?').slice(0, 1).toUpperCase(),
        ),
        h('span', { class: 'member__body' }, [
          h('span', { class: 'member__name' }, record.displayName),
          h('span', { class: 'member__email', title: record.email }, record.email),
        ]),
      ]),
  },
  {
    title: '角色',
    dataIndex: 'role',
    key: 'role',
    width: 108,
    render: (_, record) => {
      const meta = roleMeta[record.role as ProjectMemberRole] ?? {
        label: record.role,
        color: '#64748B',
      }
      return h(Tag, { variant: 'filled', color: meta.color, class: 'role-tag' }, () => meta.label)
    },
  },
  {
    title: '任务数',
    dataIndex: 'taskCount',
    key: 'taskCount',
    width: 88,
    align: 'right',
    render: (_, record) => h('span', { class: 'member__count' }, String(record.taskCount ?? 0)),
  },
  {
    title: '',
    key: 'action',
    width: 64,
    align: 'right',
    render: (_, record) =>
      h(
        'button',
        {
          type: 'button',
          class: 'member__remove',
          title: '从项目中移除',
          onClick: () => confirmRemove(record),
        },
        '移除',
      ),
  },
])

const currentStatus = computed(() => statusMeta[props.project.status] ?? statusMeta.PLANNING)

/*
 * 契约里项目成员的「添加 / 移除」两个端点没有封装进 api/project.ts（该文件只读），
 * 为了不改动只读文件，这里就地调用 http。
 */
function addProjectMember(
  projectId: number,
  userId: number,
  role: ProjectMemberRole,
): Promise<ProjectMemberDto> {
  return http.post<ProjectMemberDto>(`/projects/${projectId}/members`, { userId, role })
}

function removeProjectMember(projectId: number, userId: number): Promise<void> {
  return http.delete<void>(`/projects/${projectId}/members/${userId}`)
}

function syncForm(): void {
  const project = props.project
  form.name = project.name ?? ''
  form.description = project.description ?? ''
  form.status = project.status ?? 'PLANNING'
  form.color = project.color || '#4F46E5'
  form.startDate = project.startDate ? dayjs(project.startDate) : null
  form.dueDate = project.dueDate ? dayjs(project.dueDate) : null
}

function resetForm(): void {
  syncForm()
  formRef.value?.clearValidate()
}

async function loadMembers(): Promise<void> {
  membersLoading.value = true
  try {
    members.value = await projectApi.listProjectMembers(props.projectId)
  } catch {
    members.value = []
  } finally {
    membersLoading.value = false
  }
}

async function save(): Promise<void> {
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  saving.value = true
  try {
    await projectApi.updateProject(props.projectId, {
      name: form.name.trim(),
      description: form.description.trim() || undefined,
      status: form.status,
      color: form.color,
      startDate: form.startDate ? form.startDate.format('YYYY-MM-DD') : undefined,
      dueDate: form.dueDate ? form.dueDate.format('YYYY-MM-DD') : undefined,
    })
    message.success('项目信息已保存')
    emit('updated')
  } catch {
    // 请求拦截器已提示
  } finally {
    saving.value = false
  }
}

function startDisabled(current: Dayjs): boolean {
  return form.dueDate ? current.isAfter(form.dueDate, 'day') : false
}

function dueDisabled(current: Dayjs): boolean {
  return form.startDate ? current.isBefore(form.startDate, 'day') : false
}

async function searchUsers(): Promise<void> {
  searching.value = true
  try {
    const keyword = searchKeyword.value.trim()
    candidates.value = await authApi.searchUsers(keyword || undefined)
  } catch {
    candidates.value = []
  } finally {
    searching.value = false
  }
}

function onUserSearch(value: string): void {
  searchKeyword.value = value
  if (searchTimer) clearTimeout(searchTimer)
  searchTimer = setTimeout(() => {
    void searchUsers()
  }, 300)
}

function openAdd(): void {
  addForm.userId = null
  addForm.role = 'MEMBER'
  addOpen.value = true
  searchKeyword.value = ''
  candidates.value = []
  void searchUsers()
}

async function submitAdd(): Promise<void> {
  try {
    await addingFormRef.value?.validate()
  } catch {
    return
  }
  if (addForm.userId == null) return
  adding.value = true
  try {
    await addProjectMember(props.projectId, addForm.userId, addForm.role)
    message.success('成员已添加到项目')
    addOpen.value = false
    emit('updated')
    await loadMembers()
  } catch {
    // 请求拦截器已提示
  } finally {
    adding.value = false
  }
}

function confirmRemove(record: ProjectMemberDto): void {
  Modal.confirm({
    title: '移除项目成员',
    content: `确定把「${record.displayName}」从项目中移除吗？该成员已登记的任务和工时不会被删除。`,
    okText: '移除',
    okType: 'danger',
    cancelText: '取消',
    onOk: async () => {
      await removeProjectMember(props.projectId, record.userId)
      message.success('成员已移除')
      emit('updated')
      await loadMembers()
    },
  })
}

function memberRowKey(record: ProjectMemberDto): number {
  return record.userId
}

watch(() => props.project.id, syncForm, { immediate: true })

watch(
  [() => props.projectId, () => props.version],
  () => {
    void loadMembers()
  },
)

onMounted(() => {
  void loadMembers()
})
</script>

<template>
  <div class="settings">
    <!-- 基本信息 -->
    <section class="settings__block">
      <header class="settings__head">
        <div>
          <h2 class="section-title">基本信息</h2>
          <p class="panel__sub">
            项目标识 {{ project.projectKey }} · 负责人 {{ project.ownerName }}，标识创建后不可修改
          </p>
        </div>
        <a-tag variant="filled" :color="currentStatus.color" class="settings__status">
          {{ currentStatus.label }}
        </a-tag>
      </header>

      <a-form ref="formRef" :model="form" :rules="rules" layout="vertical" class="settings__form">
        <div class="form-row">
          <a-form-item label="项目名称" name="name">
            <a-input v-model:value="form.name" placeholder="项目名称" :maxlength="120" />
          </a-form-item>
          <a-form-item label="项目状态" name="status">
            <a-select v-model:value="form.status" :options="statusOptions" class="form-full" />
          </a-form-item>
        </div>

        <div class="form-row">
          <a-form-item label="开始日期" name="startDate">
            <a-date-picker
              v-model:value="form.startDate"
              class="form-full"
              placeholder="选择开始日期"
              :disabled-date="startDisabled"
            />
          </a-form-item>
          <a-form-item label="截止日期" name="dueDate">
            <a-date-picker
              v-model:value="form.dueDate"
              class="form-full"
              placeholder="选择截止日期"
              :disabled-date="dueDisabled"
            />
          </a-form-item>
        </div>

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

        <a-form-item label="项目描述" name="description">
          <a-textarea
            v-model:value="form.description"
            placeholder="这个项目要解决什么问题、交付什么"
            :rows="3"
            :maxlength="2000"
            show-count
          />
        </a-form-item>
      </a-form>

      <footer class="settings__foot">
        <a-button @click="resetForm">重置</a-button>
        <a-button type="primary" :loading="saving" @click="save">保存修改</a-button>
      </footer>
    </section>

    <!-- 成员管理 -->
    <section class="settings__block">
      <header class="settings__head">
        <div>
          <h2 class="section-title">项目成员</h2>
          <p class="panel__sub">
            共 {{ members.length }} 位成员，任务数按当前项目统计；移除成员不会删除其历史任务与工时
          </p>
        </div>
        <a-button type="primary" size="small" @click="openAdd">
          <UserAddOutlined /> 添加成员
        </a-button>
      </header>

      <a-table
        :columns="memberColumns"
        :data-source="members"
        :loading="membersLoading"
        :pagination="false"
        size="small"
        :row-key="memberRowKey"
      >
        <template #emptyText>
          <a-empty description="项目还没有成员，先添加几位同事" class="settings__empty" />
        </template>
      </a-table>
    </section>

    <!-- 添加成员 -->
    <a-modal
      v-model:open="addOpen"
      title="添加项目成员"
      ok-text="添加"
      cancel-text="取消"
      width="480px"
      destroy-on-hidden
      :confirm-loading="adding"
      @ok="submitAdd"
    >
      <a-form ref="addingFormRef" :model="addForm" :rules="addRules" layout="vertical" class="add-form">
        <a-form-item label="选择同事" name="userId">
          <a-select
            v-model:value="addForm.userId"
            :options="candidateOptions"
            :loading="searching"
            show-search
            allow-clear
            option-filter-prop="label"
            placeholder="输入姓名或邮箱搜索"
            @search="onUserSearch"
          />
        </a-form-item>
        <a-form-item label="项目角色" name="role">
          <a-select v-model:value="addForm.role" :options="roleOptions" class="form-full" />
        </a-form-item>
        <p class="add-form__hint">
          负责人（LEAD）可管理项目设置与成员，只读（VIEWER）只能查看，成员（MEMBER）可正常推进任务。
        </p>
      </a-form>
    </a-modal>
  </div>
</template>

<style scoped>
.settings {
  display: flex;
  flex-direction: column;
  gap: 20px;
  min-width: 0;
}

.settings__block + .settings__block {
  border-top: 1px solid var(--astra-border);
  padding-top: 18px;
}

.settings__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
  flex-wrap: wrap;
}

.panel__sub {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--astra-text-muted);
}

.settings__status {
  margin-inline-end: 0;
  font-size: 11.5px;
  font-weight: 500;
}

.settings__form {
  margin-top: 4px;
}

.form-row {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.form-full {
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

.settings__foot {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 4px;
}

.settings__empty {
  padding: 26px 0;
}

.add-form {
  margin-top: 8px;
}

.add-form__hint {
  margin: 0;
  font-size: 11.5px;
  line-height: 1.6;
  color: var(--astra-text-muted);
}

/* ---------- 成员单元格 ---------- */
:deep(.member) {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

:deep(.member__avatar) {
  width: 26px;
  height: 26px;
  border-radius: 50%;
  flex: 0 0 26px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 11.5px;
  font-weight: 650;
}

:deep(.member__body) {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

:deep(.member__name) {
  font-size: 13px;
  color: var(--astra-text);
  line-height: 1.4;
}

:deep(.member__email) {
  font-size: 11.5px;
  color: var(--astra-text-muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

:deep(.role-tag) {
  margin-inline-end: 0;
  font-size: 11px;
  font-weight: 500;
}

:deep(.member__count) {
  font-size: 12.5px;
  color: var(--astra-text-secondary);
  font-variant-numeric: tabular-nums;
}

:deep(.member__remove) {
  padding: 0;
  border: none;
  background: none;
  font-size: 12px;
  color: var(--astra-text-muted);
  cursor: pointer;
  transition: color 0.15s ease;
}

:deep(.member__remove:hover) {
  color: var(--astra-danger);
}

:deep(.ant-form-item) {
  margin-bottom: 18px;
}

:deep(.ant-form-item-label > label) {
  font-size: 13px;
  font-weight: 550;
  color: var(--astra-text-secondary);
}

@media (max-width: 640px) {
  .form-row {
    grid-template-columns: minmax(0, 1fr);
    gap: 0;
  }
}
</style>
