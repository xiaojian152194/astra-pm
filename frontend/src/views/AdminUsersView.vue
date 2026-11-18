<script setup lang="ts">
import { computed, h, reactive, ref, watch } from 'vue'
import { message, Modal, Tag, type FormInstance, type TableProps } from 'antdv-next'
import {
  CopyOutlined,
  LockOutlined,
  PlusOutlined,
  ReloadOutlined,
  SafetyCertificateOutlined,
  SearchOutlined,
  UserOutlined,
} from '@antdv-next/icons'
import { useAuthStore } from '@/stores/auth'
import { useWorkspaceStore } from '@/stores/workspace'
import * as adminApi from '@/api/admin'
import type { AdminUserDto } from '@/types/admin'

const auth = useAuthStore()
const workspaceStore = useWorkspaceStore()

const isAdmin = computed(() => Boolean(auth.user?.systemAdmin))
const denied = computed(() => auth.initialized && Boolean(auth.user) && !isAdmin.value)
const myId = computed(() => auth.user?.id ?? -1)

const loading = ref(false)
const rows = ref<AdminUserDto[]>([])
const total = ref(0)
const page = ref(0)
const size = ref(10)
const keyword = ref('')

async function fetchUsers(): Promise<void> {
  if (!isAdmin.value) return
  loading.value = true
  try {
    const res = await adminApi.listUsers({ keyword: keyword.value.trim(), page: page.value, size: size.value })
    rows.value = res.items
    total.value = res.total
  } catch {
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function handleSearch(): void {
  page.value = 0
  void fetchUsers()
}

function clearKeyword(): void {
  if (!keyword.value) handleSearch()
}

function handleTableChange(pagination: { current?: number; pageSize?: number }): void {
  page.value = Math.max(0, (pagination.current ?? 1) - 1)
  size.value = pagination.pageSize ?? 10
  void fetchUsers()
}

/* ------------------------------------------------------------------ */
/* 新建 / 编辑                                                          */
/* ------------------------------------------------------------------ */

const formRef = ref<FormInstance>()
const formOpen = ref(false)
const saving = ref(false)
const editing = ref<AdminUserDto | null>(null)

const form = reactive({
  email: '',
  displayName: '',
  title: '',
  password: '',
  systemAdmin: false,
  enabled: true,
  workspaceId: undefined as number | undefined,
  role: 'MEMBER' as string,
})

const rules = {
  email: [
    { required: true, message: '请输入邮箱', trigger: 'blur' },
    { type: 'email' as const, message: '邮箱格式不正确', trigger: 'blur' },
  ],
  displayName: [{ required: true, message: '请输入姓名', trigger: 'blur' }],
  password: [{ min: 6, max: 64, message: '密码长度需在 6-64 位之间', trigger: 'blur' }],
}

const roleOptions = [
  { value: 'ADMIN', label: '管理员' },
  { value: 'PM', label: '项目经理' },
  { value: 'MEMBER', label: '成员' },
  { value: 'VIEWER', label: '只读' },
]

function openCreate(): void {
  editing.value = null
  form.email = ''
  form.displayName = ''
  form.title = ''
  form.password = ''
  form.systemAdmin = false
  form.enabled = true
  form.workspaceId = workspaceStore.currentId ?? undefined
  form.role = 'MEMBER'
  formOpen.value = true
  formRef.value?.clearValidate()
}

function openEdit(record: AdminUserDto): void {
  editing.value = record
  form.email = record.email
  form.displayName = record.displayName
  form.title = record.title ?? ''
  form.password = ''
  form.systemAdmin = record.systemAdmin
  form.enabled = record.enabled
  formOpen.value = true
  formRef.value?.clearValidate()
}

async function submitForm(): Promise<void> {
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  saving.value = true
  try {
    if (editing.value) {
      const current = editing.value
      await adminApi.updateUser(current.id, {
        displayName: form.displayName.trim(),
        title: form.title.trim() || undefined,
        systemAdmin: form.systemAdmin,
        enabled: form.enabled,
      })
      message.success('已保存')
      formOpen.value = false
      await fetchUsers()
      if (current.id === auth.user?.id) await auth.loadMe()
      return
    }
    const res = await adminApi.createUser({
      email: form.email.trim(),
      displayName: form.displayName.trim(),
      title: form.title.trim() || undefined,
      password: form.password.trim() || undefined,
      systemAdmin: form.systemAdmin,
      workspaceId: form.workspaceId,
      role: form.role,
    })
    formOpen.value = false
    await fetchUsers()
    showCredential(res.user, res.initialPassword, '账号已创建')
  } catch {
    // 拦截器已提示
  } finally {
    saving.value = false
  }
}

/* ------------------------------------------------------------------ */
/* 一次性密码                                                           */
/* ------------------------------------------------------------------ */

const credOpen = ref(false)
const credEmail = ref('')
const credPassword = ref('')
const credTitle = ref('')

function showCredential(user: AdminUserDto, password: string, title: string): void {
  credEmail.value = user.email
  credPassword.value = password
  credTitle.value = title
  credOpen.value = true
}

async function copyCredential(): Promise<void> {
  try {
    await navigator.clipboard.writeText(credPassword.value)
    message.success('已复制密码')
  } catch {
    message.warning('浏览器不允许自动复制，请手动选中复制')
  }
}

/* ------------------------------------------------------------------ */
/* 重置密码 / 删除                                                       */
/* ------------------------------------------------------------------ */

function resetPassword(record: AdminUserDto): void {
  Modal.confirm({
    title: `重置「${record.displayName}」的密码？`,
    content: '将生成一个新的随机密码，旧密码立即失效。新密码只展示一次。',
    okText: '重置密码',
    cancelText: '取消',
    onOk: async () => {
      try {
        const res = await adminApi.resetPassword(record.id)
        showCredential(record, res.password, '密码已重置')
      } catch {
        // 拦截器已提示
      }
    },
  })
}

function removeUser(record: AdminUserDto): void {
  if (record.id === myId.value) {
    message.warning('不能删除自己的账号')
    return
  }
  Modal.confirm({
    title: `删除账号「${record.displayName}」？`,
    width: 480,
    okText: '确认删除',
    okType: 'danger',
    cancelText: '取消',
    content: h('div', { class: 'del-confirm' }, [
      h('p', '删除后该账号立即无法登录，同时会清理：'),
      h('ul', [
        h('li', '所在工作区的成员关系与项目成员身份'),
        h('li', '他登记的工时、站内通知与 AI 会话记录'),
      ]),
      h('p', '指派给他的任务会变成「未指派」，评论与动态作为历史记录保留。'),
      h('p', { class: 'del-confirm__warn' }, '此操作不可撤销；如果只是想禁止登录，请改用「停用」。'),
    ]),
    onOk: async () => {
      try {
        await adminApi.deleteUser(record.id)
        message.success(`已删除「${record.displayName}」`)
        if (rows.value.length === 1 && page.value > 0) page.value -= 1
        await fetchUsers()
      } catch {
        // 拦截器已提示
      }
    },
  })
}

/* ------------------------------------------------------------------ */
/* 表格                                                                 */
/* ------------------------------------------------------------------ */

function formatTime(value?: string | null): string {
  if (!value) return '—'
  const d = new Date(value)
  if (Number.isNaN(d.getTime())) return '—'
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
}

const columns = computed<NonNullable<TableProps['columns']>>(() => [
  {
    title: '用户',
    dataIndex: 'displayName',
    key: 'user',
    width: 250,
    render: (_, record) =>
      h('div', { class: 'user-cell' }, [
        h('span', {
          class: 'user-cell__avatar',
          style: { background: record.avatarColor || '#4F46E5' },
        }, (record.displayName || 'U').slice(0, 1).toUpperCase()),
        h('div', { class: 'user-cell__meta' }, [
          h('strong', record.displayName),
          h('em', record.email),
        ]),
      ]),
  },
  {
    title: '职位',
    dataIndex: 'title',
    key: 'title',
    width: 130,
    render: (_, record) => record.title || h('span', { class: 'muted' }, '—'),
  },
  {
    title: '角色',
    dataIndex: 'systemAdmin',
    key: 'role',
    width: 118,
    render: (_, record) =>
      record.systemAdmin
        ? h(Tag, { color: 'blue', variant: 'filled' }, () => '系统管理员')
        : h(Tag, { variant: 'filled' }, () => '普通用户'),
  },
  {
    title: '工作区',
    dataIndex: 'workspaceCount',
    key: 'workspaceCount',
    width: 90,
    render: (_, record) => h('span', { class: 'muted' }, `${record.workspaceCount} 个`),
  },
  {
    title: '状态',
    dataIndex: 'enabled',
    key: 'enabled',
    width: 90,
    render: (_, record) =>
      record.enabled
        ? h(Tag, { color: 'success', variant: 'filled' }, () => '启用')
        : h(Tag, { color: 'default', variant: 'filled' }, () => '已停用'),
  },
  {
    title: '最后登录',
    dataIndex: 'lastLoginAt',
    key: 'lastLoginAt',
    width: 150,
    render: (_, record) => h('span', { class: 'muted' }, formatTime(record.lastLoginAt)),
  },
  {
    title: '操作',
    key: 'action',
    width: 208,
    fixed: 'right',
    render: (_, record) =>
      h('div', { class: 'row-actions' }, [
        h('a', { onClick: () => openEdit(record as AdminUserDto) }, '编辑'),
        h('a', { onClick: () => resetPassword(record as AdminUserDto) }, '重置密码'),
        h('a', {
          class: 'row-actions__danger',
          onClick: () => removeUser(record as AdminUserDto),
        }, '删除'),
      ]),
  },
])

// auth.user 由 MainLayout 异步加载，第一次进入时可能还是 null，等 isAdmin 变 true 再拉数据
watch(
  isAdmin,
  (value) => {
    if (value && total.value === 0 && !loading.value) void fetchUsers()
  },
  { immediate: true },
)
</script>

<template>
  <div class="page">
    <a-result
      v-if="denied"
      status="403"
      title="只有系统管理员可以管理用户"
      sub-title="当前账号没有用户管理权限。账号的创建、停用、删除与密码重置均由系统管理员统一处理。"
    >
      <template #extra>
        <a-button type="primary" @click="$router.push('/dashboard')">回到工作台</a-button>
      </template>
    </a-result>

    <template v-else>
      <div class="page-header">
        <div>
          <h1 class="page-title">用户管理</h1>
          <p class="page-subtitle">
            {{ workspaceStore.currentName || '全部工作区' }} · 共 {{ total }} 个账号
            <template v-if="auth.user">· 当前管理员：{{ auth.user.displayName }}</template>
          </p>
        </div>
        <a-space>
          <a-input
            v-model:value="keyword"
            class="search-box"
            placeholder="搜索邮箱或姓名"
            allow-clear
            @press-enter="handleSearch"
            @change="clearKeyword"
          >
            <template #prefix><SearchOutlined /></template>
          </a-input>
          <a-button :loading="loading" @click="fetchUsers">
            <ReloadOutlined /> 刷新
          </a-button>
          <a-button type="primary" @click="openCreate">
            <PlusOutlined /> 新建账号
          </a-button>
        </a-space>
      </div>

      <a-alert
        class="notice"
        type="info"
        show-icon
        title="账号只能由系统管理员创建"
        description="系统已关闭自助注册。新建账号后可分配工作区角色；初始密码只展示一次，请通过安全渠道转交本人。"
      />

      <div class="surface panel">
        <div class="panel__head">
          <div>
            <h2 class="section-title">账号列表</h2>
            <p class="panel__sub">停用后立即无法登录；删除会清理成员关系与工时，指派任务变为未指派</p>
          </div>
          <a-tag variant="filled" color="#EEF2FF" class="panel__tag">
            <SafetyCertificateOutlined /> 管理员专属
          </a-tag>
        </div>

        <a-table
          :columns="columns"
          :data-source="rows"
          :loading="loading"
          row-key="id"
          size="middle"
          :scroll="{ x: 1040 }"
          :pagination="{
            current: page + 1,
            pageSize: size,
            total,
            showSizeChanger: true,
            pageSizeOptions: ['10', '20', '50'],
            showTotal: (t: number) => `共 ${t} 条`,
          }"
          @change="handleTableChange"
        />
      </div>
    </template>

    <!-- 新建 / 编辑 -->
    <a-modal
      v-model:open="formOpen"
      :title="editing ? '编辑用户' : '新建账号'"
      :ok-text="editing ? '保存' : '创建'"
      cancel-text="取消"
      width="520px"
      destroy-on-hidden
      :confirm-loading="saving"
      @ok="submitForm"
    >
      <a-form ref="formRef" :model="form" :rules="rules" layout="vertical">
        <a-form-item label="邮箱（登录账号）" name="email">
          <a-input
            v-model:value="form.email"
            :disabled="Boolean(editing)"
            placeholder="name@inspur.com"
            autocomplete="off"
          >
            <template #prefix><UserOutlined /></template>
          </a-input>
        </a-form-item>

        <div class="form-grid">
          <a-form-item label="姓名" name="displayName">
            <a-input v-model:value="form.displayName" placeholder="张三" />
          </a-form-item>
          <a-form-item label="职位" name="title">
            <a-input v-model:value="form.title" placeholder="例如：前端工程师" />
          </a-form-item>
        </div>

        <template v-if="!editing">
          <a-form-item
            label="初始密码"
            name="password"
            extra="留空则自动生成 12 位随机密码，创建后展示一次"
          >
            <a-input-password
              v-model:value="form.password"
              placeholder="留空自动生成"
              autocomplete="new-password"
            >
              <template #prefix><LockOutlined /></template>
            </a-input-password>
          </a-form-item>

          <a-form-item label="加入工作区（可选）">
            <div class="form-grid">
              <a-select
                v-model:value="form.workspaceId"
                placeholder="不加入"
                allow-clear
                :options="workspaceStore.workspaces.map((w) => ({ value: w.id, label: w.name }))"
              />
              <a-select v-model:value="form.role" :options="roleOptions" />
            </div>
          </a-form-item>
        </template>

        <div class="switch-row">
          <div>
            <strong>系统管理员</strong>
            <em>可创建/删除账号、停用用户、重置密码，并访问全部工作区配置</em>
          </div>
          <a-switch v-model:checked="form.systemAdmin" />
        </div>

        <div v-if="editing" class="switch-row">
          <div>
            <strong>账号启用</strong>
            <em>停用后该账号无法登录，但历史数据保留</em>
          </div>
          <a-switch v-model:checked="form.enabled" />
        </div>
      </a-form>
    </a-modal>

    <!-- 一次性密码 -->
    <a-modal v-model:open="credOpen" :title="credTitle" :footer="null" width="440px">
      <p class="cred-tip">
        请立即把下面的初始密码转交 <strong>{{ credEmail }}</strong>，关闭后将无法再次查看。
      </p>
      <div class="cred-box">
        <code>{{ credPassword }}</code>
        <a-button type="text" size="small" @click="copyCredential">
          <CopyOutlined /> 复制
        </a-button>
      </div>
      <a-button type="primary" block class="cred-ok" @click="credOpen = false">我已记录</a-button>
    </a-modal>
  </div>
</template>

<style scoped>
.search-box {
  width: 220px;
}

.notice {
  margin-bottom: 16px;
  border-radius: 10px;
}

.panel {
  padding: 20px;
}

.panel__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 14px;
}

.panel__sub {
  margin: 4px 0 0;
  font-size: 12.5px;
  color: var(--astra-text-muted);
}

.panel__tag {
  margin: 0;
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

/* 表格单元格里的内容是用 h() 渲染的，拿不到 scoped 属性，
   所以这里必须用 :deep() 从 .panel 往下穿透，否则样式完全不生效 */
.panel :deep(.user-cell) {
  display: flex;
  align-items: center;
  gap: 10px;
}

.panel :deep(.user-cell__avatar) {
  width: 32px;
  height: 32px;
  flex: 0 0 32px;
  border-radius: 9px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  font-size: 13px;
  font-weight: 600;
}

.panel :deep(.user-cell__meta) {
  display: flex;
  flex-direction: column;
  line-height: 1.35;
  min-width: 0;
}

.panel :deep(.user-cell__meta strong) {
  font-size: 13.5px;
  color: var(--astra-text);
}

.panel :deep(.user-cell__meta em) {
  font-style: normal;
  font-size: 12px;
  color: var(--astra-text-muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.panel :deep(.muted) {
  color: var(--astra-text-muted);
  font-size: 12.5px;
}

.panel :deep(.row-actions) {
  display: flex;
  align-items: center;
  gap: 18px;
}

.panel :deep(.row-actions a) {
  position: relative;
  color: var(--astra-primary);
  font-size: 13px;
  line-height: 20px;
  white-space: nowrap;
}

/* 操作之间的竖向分隔线，让三个操作各自独立、不粘在一起 */
.panel :deep(.row-actions a + a::before) {
  content: '';
  position: absolute;
  left: -9px;
  top: 50%;
  width: 1px;
  height: 12px;
  transform: translateY(-50%);
  background: var(--astra-border);
}

.panel :deep(.row-actions__danger) {
  color: var(--astra-danger) !important;
}

.form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}

.switch-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 10px 0;
  border-top: 1px dashed var(--astra-border);
}

.switch-row strong {
  display: block;
  font-size: 13.5px;
  color: var(--astra-text);
}

.switch-row em {
  display: block;
  font-style: normal;
  font-size: 12px;
  color: var(--astra-text-muted);
  margin-top: 2px;
}

.cred-tip {
  font-size: 13px;
  color: var(--astra-text-secondary);
  margin: 0 0 12px;
}

.cred-box {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 14px;
  border-radius: 10px;
  background: #0f172a;
}

.cred-box code {
  font-size: 15px;
  letter-spacing: 0.04em;
  color: #e2e8f0;
  font-family: 'JetBrains Mono', 'SFMono-Regular', Consolas, monospace;
}

.cred-ok {
  margin-top: 16px;
}

:deep(.del-confirm p) {
  margin: 0 0 8px;
  font-size: 13px;
  line-height: 1.7;
}

:deep(.del-confirm ul) {
  margin: 0 0 10px;
  padding-left: 18px;
  font-size: 13px;
  line-height: 1.8;
  color: var(--astra-text-secondary);
}

:deep(.del-confirm__warn) {
  color: #b91c1c;
  font-size: 12.5px;
}
</style>
