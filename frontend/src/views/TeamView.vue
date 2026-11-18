<script setup lang="ts">
import { computed, h, onMounted, reactive, ref } from 'vue'
import {
  Avatar,
  Modal,
  Select,
  Tag,
  message,
  type FormInstance,
  type TableColumnsType,
} from 'antdv-next'
import {
  CrownOutlined,
  ReloadOutlined,
  SafetyOutlined,
  SettingOutlined,
  TeamOutlined,
  UserAddOutlined,
  UsergroupAddOutlined,
} from '@antdv-next/icons'
import dayjs from 'dayjs'
import * as workspaceApi from '@/api/workspace'
import { useAuthStore } from '@/stores/auth'
import { useWorkspaceStore } from '@/stores/workspace'
import type { MemberDto, WorkspaceRole } from '@/types'

const auth = useAuthStore()
const workspaceStore = useWorkspaceStore()

const inviteOpen = ref(false)
const inviting = ref(false)
const updatingId = ref<number | null>(null)
const removingId = ref<number | null>(null)
const formRef = ref<FormInstance>()

/* 工作区设置（改名 / 描述 / 主题色） */
const wsOpen = ref(false)
const wsSaving = ref(false)
const wsColors = ['#4F46E5', '#0EA5E9', '#10B981', '#F59E0B', '#EF4444', '#8B5CF6', '#EC4899', '#14B8A6']
const wsForm = reactive({
  name: '',
  description: '',
  color: '#4F46E5',
})

function openWorkspaceSettings(): void {
  const current = workspaceStore.current
  if (!canManage.value || !current) {
    message.warning('需要工作区所有者或管理员权限')
    return
  }
  wsForm.name = current.name
  wsForm.description = current.description ?? ''
  wsForm.color = current.color || '#4F46E5'
  wsOpen.value = true
}

async function submitWorkspace(): Promise<void> {
  if (!wsForm.name.trim()) {
    message.warning('工作区名称不能为空')
    return
  }
  wsSaving.value = true
  try {
    await workspaceStore.updateInfo({
      name: wsForm.name.trim(),
      description: wsForm.description.trim(),
      color: wsForm.color,
    })
    message.success('工作区信息已更新')
    wsOpen.value = false
  } catch {
    // 拦截器已提示
  } finally {
    wsSaving.value = false
  }
}

const inviteForm = reactive({
  email: '',
  role: 'MEMBER' as WorkspaceRole,
})

const roleValues: WorkspaceRole[] = ['OWNER', 'ADMIN', 'PM', 'MEMBER', 'VIEWER']

const roleMeta: Record<WorkspaceRole, { label: string; color: string; hint: string }> = {
  OWNER: { label: '所有者', color: '#4F46E5', hint: '工作区的创建者，拥有全部权限' },
  ADMIN: { label: '管理员', color: '#0EA5E9', hint: '可管理成员与工作区设置' },
  PM: { label: '项目经理', color: '#8B5CF6', hint: '可管理项目与任务，不可管理成员' },
  MEMBER: { label: '成员', color: '#16A34A', hint: '可读写项目与任务' },
  VIEWER: { label: '访客', color: '#94A3B8', hint: '只读，适合外部干系人' },
}

const assignableRoles = roleValues.filter((role) => role !== 'OWNER')
const roleOptions = assignableRoles.map((role) => ({ label: roleMeta[role].label, value: role }))

const members = computed<MemberDto[]>(() => workspaceStore.members)
const loading = computed(() => workspaceStore.membersLoading)

/** 系统管理员或工作区 OWNER/ADMIN 才能写：与后端 requireManager 保持一致 */
const canManage = computed(() => {
  if (auth.user?.systemAdmin) return true
  return workspaceStore.currentRole === 'OWNER' || workspaceStore.currentRole === 'ADMIN'
})

const currentRoleLabel = computed(() => {
  const role = workspaceStore.currentRole
  return role && role in roleMeta ? roleMeta[role as WorkspaceRole].label : '未知角色'
})

const roleCounts = computed(() => {
  const counts: Record<WorkspaceRole, number> = {
    OWNER: 0,
    ADMIN: 0,
    PM: 0,
    MEMBER: 0,
    VIEWER: 0,
  }
  for (const member of members.value) {
    if (member.role in counts) counts[member.role] += 1
  }
  return counts
})

const statCards = computed(() => [
  {
    key: 'total',
    label: '成员总数',
    value: members.value.length,
    hint: `工作区「${workspaceStore.currentName}」`,
    icon: TeamOutlined,
    tone: 'primary',
  },
  {
    key: 'manager',
    label: '管理员',
    value: roleCounts.value.OWNER + roleCounts.value.ADMIN,
    hint: `含 ${roleCounts.value.OWNER} 位所有者`,
    icon: SafetyOutlined,
    tone: 'violet',
  },
  {
    key: 'pm',
    label: '项目经理',
    value: roleCounts.value.PM,
    hint: '可管理项目与任务',
    icon: CrownOutlined,
    tone: 'warning',
  },
  {
    key: 'plain',
    label: '成员 / 访客',
    value: roleCounts.value.MEMBER + roleCounts.value.VIEWER,
    hint: `${roleCounts.value.MEMBER} 成员 · ${roleCounts.value.VIEWER} 访客`,
    icon: UsergroupAddOutlined,
    tone: 'success',
  },
])

const inviteRules = {
  email: [
    { required: true, message: '请输入成员邮箱', trigger: 'blur' },
    { type: 'email' as const, message: '邮箱格式不正确', trigger: 'blur' },
  ],
  role: [{ required: true, message: '请选择角色', trigger: 'change' }],
}

function isWorkspaceRole(value: string): value is WorkspaceRole {
  return (roleValues as string[]).includes(value)
}

function avatarText(member: MemberDto): string {
  return (member.displayName || member.email || '?').slice(0, 1).toUpperCase()
}

function memberAvatar(member: MemberDto) {
  return h(
    Avatar,
    {
      size: 32,
      style: {
        backgroundColor: member.avatarColor || '#E2E8F0',
        color: member.avatarColor ? '#fff' : '#64748B',
        fontWeight: 600,
        flex: '0 0 32px',
      },
    },
    () => avatarText(member),
  )
}

const columns = computed<TableColumnsType<MemberDto>>(() => [
  {
    title: '成员',
    dataIndex: 'displayName',
    key: 'displayName',
    minWidth: 260,
    render: (_, record) =>
      h('div', { class: 'member-cell' }, [
        memberAvatar(record),
        h('div', { class: 'member-cell__meta' }, [
          h('span', { class: 'member-cell__name' }, record.displayName || '未命名成员'),
          h('span', { class: 'member-cell__email' }, record.email),
        ]),
      ]),
  },
  {
    title: '职位',
    dataIndex: 'title',
    key: 'title',
    width: 150,
    render: (_, record) =>
      record.title
        ? h('span', { class: 'member-title' }, record.title)
        : h('span', { class: 'text-muted' }, '未填写'),
  },
  {
    title: '角色',
    dataIndex: 'role',
    key: 'role',
    width: 170,
    render: (_, record) => {
      const editable = canManage.value && record.role !== 'OWNER'
      if (!editable) {
        return h(
          Tag,
          {
            variant: 'filled',
            color: roleMeta[record.role]?.color ?? '#94A3B8',
            style: { marginInlineEnd: 0, fontWeight: 550 },
          },
          () => roleMeta[record.role]?.label ?? record.role,
        )
      }
      return h(Select, {
        value: record.role,
        options: roleOptions,
        size: 'small',
        disabled: updatingId.value === record.userId,
        style: { width: '132px' },
        onChange: (value: unknown) => {
          void changeRole(record, String(value))
        },
      })
    },
  },
  {
    title: '加入时间',
    dataIndex: 'joinedAt',
    key: 'joinedAt',
    width: 130,
    render: (_, record) =>
      h(
        'span',
        { class: 'member-joined' },
        record.joinedAt ? dayjs(record.joinedAt).format('YYYY-MM-DD') : '—',
      ),
  },
  {
    title: '操作',
    key: 'actions',
    width: 110,
    align: 'right',
    render: (_, record) => {
      if (!canManage.value) return h('span', { class: 'text-muted' }, '只读')
      if (record.role === 'OWNER') return h('span', { class: 'text-muted' }, '不可移除')
      return h(
        'a',
        {
          class: `member-remove${removingId.value === record.userId ? ' member-remove--busy' : ''}`,
          onClick: () => confirmRemove(record),
        },
        removingId.value === record.userId ? '移除中…' : '移除',
      )
    },
  },
])

async function fetchAll(): Promise<void> {
  if (!workspaceStore.currentId) return
  try {
    await workspaceStore.fetchMembers()
  } catch {
    // 拦截器已提示，列表保持为空
  }
}

function openInvite(): void {
  if (!canManage.value) {
    message.warning('当前角色没有添加成员的权限')
    return
  }
  inviteForm.email = ''
  inviteForm.role = 'MEMBER'
  inviteOpen.value = true
  formRef.value?.clearValidate()
}

async function submitInvite(): Promise<void> {
  if (!canManage.value) return
  if (!workspaceStore.currentId) {
    message.warning('请先选择工作区')
    return
  }
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  inviting.value = true
  try {
    const created = await workspaceApi.addMember(workspaceStore.currentId, {
      email: inviteForm.email.trim(),
      role: inviteForm.role,
    })
    message.success(`已把「${created.displayName || created.email}」加入工作区`)
    inviteOpen.value = false
    inviteForm.email = ''
    inviteForm.role = 'MEMBER'
    await fetchAll()
  } catch {
    // 拦截器已提示（如邮箱不存在、已是成员）
  } finally {
    inviting.value = false
  }
}

async function changeRole(record: MemberDto, value: string): Promise<void> {
  if (!canManage.value || !workspaceStore.currentId) return
  if (!isWorkspaceRole(value) || value === record.role) return
  if (value === 'OWNER') {
    message.warning('所有者角色不可通过此处变更')
    return
  }
  updatingId.value = record.userId
  try {
    await workspaceApi.changeMemberRole(workspaceStore.currentId, record.userId, value)
    await fetchAll()
    message.success(`已将「${record.displayName}」的角色调整为「${roleMeta[value].label}」`)
  } catch {
    await fetchAll()
  } finally {
    updatingId.value = null
  }
}

function confirmRemove(record: MemberDto): void {
  if (!canManage.value) return
  Modal.confirm({
    title: `移除成员「${record.displayName}」？`,
    content: '移除后该成员会立即失去当前工作区的访问权限，已指派给他的任务会保留。',
    okText: '确认移除',
    okType: 'danger',
    cancelText: '取消',
    onOk: () => removeMember(record),
  })
}

async function removeMember(record: MemberDto): Promise<void> {
  if (!workspaceStore.currentId) return
  removingId.value = record.userId
  try {
    await workspaceApi.removeMember(workspaceStore.currentId, record.userId)
    message.success(`已移除「${record.displayName}」`)
    await fetchAll()
  } catch {
    // 拦截器已提示（例如最后一位管理员不可移除）
  } finally {
    removingId.value = null
  }
}

function rowKey(record: MemberDto): number {
  return record.userId
}

onMounted(() => {
  if (!members.value.length) void fetchAll()
})
</script>

<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h1 class="page-title">团队成员</h1>
        <p class="page-subtitle">
          {{ workspaceStore.currentName }} · 共 {{ members.length }} 位成员
          <template v-if="workspaceStore.currentRole">· 你的角色：{{ currentRoleLabel }}</template>
        </p>
      </div>
      <a-space>
        <a-button :disabled="!canManage" @click="openWorkspaceSettings">
          <SettingOutlined /> 工作区设置
        </a-button>
        <a-button :loading="loading" @click="fetchAll">
          <ReloadOutlined /> 刷新
        </a-button>
        <a-button type="primary" :disabled="!canManage" @click="openInvite">
          <UserAddOutlined /> 添加成员
        </a-button>
      </a-space>
    </div>

    <a-alert
      v-if="!workspaceStore.currentId"
      type="info"
      show-icon
      class="team-alert"
      title="还没有选择工作区"
      description="切换到一个工作区后，这里会列出该工作区的成员与角色。"
    />

    <a-alert
      v-else-if="!canManage"
      type="warning"
      show-icon
      class="team-alert"
      title="当前为只读视图"
      :description="`你的角色是「${currentRoleLabel}」，添加成员、调整角色与移除成员需要工作区所有者（OWNER）或管理员（ADMIN）权限。新账号必须由系统管理员在「用户管理」中创建。`"
    />

    <div class="stat-grid">
      <div
        v-for="card in statCards"
        :key="card.key"
        class="stat-card surface"
        :class="`stat-card--${card.tone}`"
      >
        <div class="stat-card__head">
          <span class="stat-card__label">{{ card.label }}</span>
          <span class="stat-card__icon"><component :is="card.icon" /></span>
        </div>
        <div class="stat-card__value">{{ card.value }}</div>
        <div class="stat-card__hint">{{ card.hint }}</div>
      </div>
    </div>

    <div class="surface panel">
      <div class="panel__head">
        <div>
          <h2 class="section-title">成员列表</h2>
          <p class="panel__sub">
            角色下拉可直接调整成员权限；移除成员需要二次确认
          </p>
        </div>
        <a-tag v-if="!canManage" variant="filled" color="#FEF3C7" class="panel__tag">
          只读
        </a-tag>
      </div>

      <a-spin :spinning="loading" description="正在加载成员…">
        <a-table
          v-if="members.length"
          :columns="columns"
          :data-source="members"
          :pagination="false"
          :row-key="rowKey"
          size="middle"
          :scroll="{ x: 900 }"
        />
        <a-empty v-else-if="!workspaceStore.currentId" description="选择工作区后查看成员" class="panel__empty" />
        <a-empty v-else description="这个工作区还没有成员" class="panel__empty" />
      </a-spin>
    </div>

    <a-modal
      v-model:open="inviteOpen"
      title="添加成员"
      ok-text="添加"
      cancel-text="取消"
      width="480px"
      destroy-on-hidden
      :confirm-loading="inviting"
      @ok="submitInvite"
    >
      <a-form
        ref="formRef"
        :model="inviteForm"
        :rules="inviteRules"
        layout="vertical"
        class="invite-form"
      >
        <a-form-item
          label="成员邮箱"
          name="email"
          extra="只能添加系统管理员已创建的账号；没有账号请先让管理员在「用户管理」中开通"
        >
          <a-input
            v-model:value="inviteForm.email"
            placeholder="name@company.com"
            allow-clear
            :maxlength="120"
          >
            <template #prefix><UserAddOutlined class="invite-form__icon" /></template>
          </a-input>
        </a-form-item>

        <a-form-item label="工作区角色" name="role" :extra="roleMeta[inviteForm.role].hint">
          <a-select v-model:value="inviteForm.role" :options="roleOptions" />
        </a-form-item>
      </a-form>

      <div class="role-hints">
        <div v-for="role in roleValues" :key="role" class="role-hints__item">
          <a-tag variant="filled" :color="roleMeta[role].color" class="role-hints__tag">
            {{ roleMeta[role].label }}
          </a-tag>
          <span class="role-hints__text">{{ roleMeta[role].hint }}</span>
        </div>
      </div>
    </a-modal>

    <!-- 工作区设置 -->
    <a-modal
      v-model:open="wsOpen"
      title="工作区设置"
      ok-text="保存"
      cancel-text="取消"
      width="480px"
      destroy-on-hidden
      :confirm-loading="wsSaving"
      @ok="submitWorkspace"
    >
      <a-form :model="wsForm" layout="vertical">
        <a-form-item label="工作区名称" required extra="显示在左侧栏顶部与所有成员的工作区切换菜单里">
          <a-input v-model:value="wsForm.name" placeholder="例如：浪潮云研发中心" :maxlength="60" show-count />
        </a-form-item>

        <a-form-item label="简介">
          <a-textarea
            v-model:value="wsForm.description"
            placeholder="一句话说明这个工作区做什么（可选）"
            :rows="3"
            :maxlength="200"
            show-count
          />
        </a-form-item>

        <a-form-item label="主题色">
          <div class="ws-colors">
            <button
              v-for="c in wsColors"
              :key="c"
              type="button"
              class="ws-colors__dot"
              :class="{ 'ws-colors__dot--active': wsForm.color === c }"
              :style="{ background: c }"
              @click="wsForm.color = c"
            />
          </div>
        </a-form-item>
      </a-form>
    </a-modal>
  </div>
</template>

<style scoped>
.ws-colors {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.ws-colors__dot {
  width: 26px;
  height: 26px;
  border-radius: 8px;
  border: 2px solid transparent;
  cursor: pointer;
  padding: 0;
  transition: transform 0.15s ease, box-shadow 0.15s ease;
}

.ws-colors__dot:hover {
  transform: translateY(-1px);
}

.ws-colors__dot--active {
  border-color: #fff;
  box-shadow: 0 0 0 2px var(--astra-primary);
}

.team-alert {
  margin-bottom: var(--astra-gap);
  border-radius: var(--astra-radius);
}

.stat-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: var(--astra-gap);
  margin-bottom: var(--astra-gap-lg);
}

.stat-card {
  padding: 16px 18px;
  position: relative;
  overflow: hidden;
}

.stat-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.stat-card__label {
  font-size: 12.5px;
  color: var(--astra-text-muted);
  font-weight: 500;
}

.stat-card__icon {
  width: 30px;
  height: 30px;
  border-radius: 9px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 15px;
  background: rgba(79, 70, 229, 0.1);
  color: var(--astra-primary);
}

.stat-card__value {
  font-size: 27px;
  font-weight: 680;
  letter-spacing: -0.02em;
  line-height: 1.3;
  margin: 8px 0 2px;
  color: var(--astra-text);
}

.stat-card__hint {
  font-size: 12px;
  color: var(--astra-text-muted);
}

.stat-card--violet .stat-card__icon {
  background: rgba(139, 92, 246, 0.12);
  color: #7c3aed;
}

.stat-card--warning .stat-card__icon {
  background: rgba(245, 158, 11, 0.12);
  color: var(--astra-warning);
}

.stat-card--success .stat-card__icon {
  background: rgba(22, 163, 74, 0.12);
  color: var(--astra-success);
}

.panel {
  padding: 18px 20px 20px;
}

.panel__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.panel__sub {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--astra-text-muted);
}

.panel__tag {
  border-radius: 999px;
  font-size: 11px;
  font-weight: 600;
}

.panel__empty {
  padding: 40px 0;
}

.invite-form {
  margin-top: 8px;
}

.invite-form__icon {
  color: #a3aec4;
}

.role-hints {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px 14px;
  border: 1px dashed var(--astra-border);
  border-radius: 10px;
  background: #fafbff;
}

.role-hints__item {
  display: flex;
  align-items: center;
  gap: 10px;
}

.role-hints__tag {
  flex: 0 0 76px;
  margin-inline-end: 0;
  text-align: center;
  font-size: 11.5px;
  font-weight: 550;
}

.role-hints__text {
  font-size: 12px;
  color: var(--astra-text-muted);
}

:deep(.member-cell) {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

:deep(.member-cell__meta) {
  display: flex;
  flex-direction: column;
  line-height: 1.35;
  min-width: 0;
}

:deep(.member-cell__name) {
  font-size: 13px;
  font-weight: 550;
  color: var(--astra-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

:deep(.member-cell__email) {
  font-size: 11.5px;
  color: var(--astra-text-muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

:deep(.member-title) {
  font-size: 12.5px;
  color: var(--astra-text-secondary);
}

:deep(.member-joined) {
  font-size: 12.5px;
  color: var(--astra-text-secondary);
  font-variant-numeric: tabular-nums;
}

:deep(.member-remove) {
  font-size: 12.5px;
  color: var(--astra-danger);
  cursor: pointer;
}

:deep(.member-remove:hover) {
  text-decoration: underline;
}

:deep(.member-remove--busy) {
  color: var(--astra-text-muted);
  cursor: default;
  text-decoration: none;
}

@media (max-width: 1100px) {
  .stat-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 560px) {
  .stat-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
