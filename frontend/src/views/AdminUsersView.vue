<script setup lang="ts">
import { computed, h, reactive, ref, watch } from 'vue'
import { message, Modal, type FormInstance, type TableProps } from 'antdv-next'
import {
  CopyOutlined,
  LockOutlined,
  PlusOutlined,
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

const loading = ref(false)
const rows = ref<AdminUserDto[]>([])
const total = ref(0)
const page = ref(0)
const size = ref(20)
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

function handleTableChange(pagination: { current?: number; pageSize?: number }): void {
  page.value = Math.max(0, (pagination.current ?? 1) - 1)
  size.value = pagination.pageSize ?? 20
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
      await adminApi.updateUser(editing.value.id, {
        displayName: form.displayName.trim(),
        title: form.title.trim() || undefined,
        systemAdmin: form.systemAdmin,
        enabled: form.enabled,
      })
      message.success('已保存')
      formOpen.value = false
      await fetchUsers()
      if (editing.value.id === auth.user?.id) await auth.loadMe()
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
/* 一次性密码展示                                                        */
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

function resetPassword(record: AdminUserDto): void {
  Modal.confirm({
    title: '重置密码',
    content: `将为「${record.displayName}（${record.email}）」生成一个新的随机密码，旧密码立即失效。`,
    okText: '重置',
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

/* ------------------------------------------------------------------ */
/* 表格                                                                */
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
    width: 280,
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
    width: 140,
    render: (_, record) => record.title || '—',
  },
  {
    title: '角色',
    dataIndex: 'systemAdmin',
    key: 'role',
    width: 120,
    render: (_, record) =>
      record.systemAdmin
        ? h('span', { class: 'tag tag--admin' }, '系统管理员')
        : h('span', { class: 'tag' }, '普通用户'),
  },
  {
    title: '工作区',
    dataIndex: 'workspaceCount',
    key: 'workspaceCount',
    width: 90,
    render: (_, record) => `${record.workspaceCount} 个`,
  },
  {
    title: '状态',
    dataIndex: 'enabled',
    key: 'enabled',
    width: 90,
    render: (_, record) =>
      record.enabled
        ? h('span', { class: 'tag tag--ok' }, '启用')
        : h('span', { class: 'tag tag--off' }, '已停用'),
  },
  {
    title: '最后登录',
    dataIndex: 'lastLoginAt',
    key: 'lastLoginAt',
    width: 160,
    render: (_, record) => formatTime(record.lastLoginAt),
  },
  {
    title: '创建时间',
    dataIndex: 'createdAt',
    key: 'createdAt',
    width: 160,
    render: (_, record) => formatTime(record.createdAt),
  },
  {
    title: '操作',
    key: 'action',
    width: 170,
    fixed: 'right',
    render: (_, record) =>
      h('div', { class: 'row-actions' }, [
        h('a', { onClick: () => openEdit(record as AdminUserDto) }, '编辑'),
        h('a', { class: 'row-actions__danger', onClick: () => resetPassword(record as AdminUserDto) }, '重置密码'),
      ]),
  },
])

// auth.user 由 MainLayout 异步加载，第一次进入时可能还是 null，
// 所以等 isAdmin 变为 true 再拉数据（立即执行一次以覆盖已登录场景）
watch(
  isAdmin,
  (value) => {
    if (value && total.value === 0 && !loading.value) void fetchUsers()
  },
  { immediate: true },
)
</script>

<template>
  <div class="admin-page">
    <a-result
      v-if="denied"
      status="403"
      title="只有系统管理员可以管理用户"
      sub-title="当前账号没有用户管理权限。账号的创建、停用与密码重置均由系统管理员统一处理。"
    >
      <template #extra>
        <a-button type="primary" @click="$router.push('/dashboard')">回到工作台</a-button>
      </template>
    </a-result>

    <template v-else>
      <header class="page-head">
        <div>
          <h2 class="page-title">
            <SafetyCertificateOutlined />
            用户管理
          </h2>
          <p class="page-sub">
            系统已关闭自助注册：所有账号都在这里创建，创建后可加入工作区并分配角色。
          </p>
        </div>
        <a-button type="primary" @click="openCreate">
          <PlusOutlined /> 新建账号
        </a-button>
      </header>

      <div class="toolbar">
        <a-input
          v-model:value="keyword"
          class="toolbar__search"
          placeholder="搜索邮箱或姓名"
          allow-clear
          @press-enter="handleSearch"
          @change="() => { if (!keyword) handleSearch() }"
        >
          <template #prefix><SearchOutlined /></template>
        </a-input>
        <a-button @click="handleSearch">搜索</a-button>
        <span class="toolbar__count">共 {{ total }} 个账号</span>
      </div>

      <a-table
        :columns="columns"
        :data-source="rows"
        :loading="loading"
        row-key="id"
        size="middle"
        :scroll="{ x: 1080 }"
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

      <a-alert
        class="tip"
        type="info"
        show-icon
        title="账号安全"
        description="初始密码只展示一次，请通过安全渠道转交本人；对方登录后可在右上角修改密码。系统管理员账号数量建议不超过 2 个。"
      />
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
            <a-input-password v-model:value="form.password" placeholder="留空自动生成" autocomplete="new-password">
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
            <em>可创建账号、停用用户、重置密码，并访问全部工作区配置</em>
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
.admin-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.page-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}

.page-title {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0 0 6px;
  font-size: 20px;
  font-weight: 650;
  color: var(--astra-text);
}

.page-sub {
  margin: 0;
  font-size: 13px;
  color: var(--astra-text-muted);
}

.toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 14px;
  background: #fff;
  border: 1px solid #ebedf5;
  border-radius: 12px;
}

.toolbar__search {
  max-width: 300px;
}

.toolbar__count {
  margin-left: auto;
  font-size: 12.5px;
  color: var(--astra-text-muted);
}

.user-cell {
  display: flex;
  align-items: center;
  gap: 10px;
}

.user-cell__avatar {
  width: 30px;
  height: 30px;
  flex: 0 0 30px;
  border-radius: 9px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  font-size: 13px;
  font-weight: 600;
}

.user-cell__meta {
  display: flex;
  flex-direction: column;
  line-height: 1.35;
}

.user-cell__meta strong {
  font-size: 13.5px;
  color: var(--astra-text);
}

.user-cell__meta em {
  font-style: normal;
  font-size: 12px;
  color: var(--astra-text-muted);
}

.tag {
  display: inline-block;
  padding: 1px 8px;
  border-radius: 6px;
  font-size: 12px;
  background: #f1f3f9;
  color: var(--astra-text-secondary);
}

.tag--admin {
  background: #eef2ff;
  color: #4338ca;
}

.tag--ok {
  background: #ecfdf5;
  color: #047857;
}

.tag--off {
  background: #fef2f2;
  color: #b91c1c;
}

.row-actions {
  display: flex;
  gap: 12px;
}

.row-actions a {
  color: var(--astra-primary);
  font-size: 13px;
}

.row-actions__danger {
  color: #b91c1c !important;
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
  border-top: 1px dashed #eceef6;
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

.tip {
  margin-top: 4px;
  border-radius: 12px;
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
</style>
