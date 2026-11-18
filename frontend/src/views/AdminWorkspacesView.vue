<script setup lang="ts">
import { computed, h, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { message, Modal, Tag, type FormInstance, type TableProps } from 'antdv-next'
import { PlusOutlined, ReloadOutlined, SafetyCertificateOutlined } from '@antdv-next/icons'
import { useAuthStore } from '@/stores/auth'
import { useWorkspaceStore } from '@/stores/workspace'
import * as adminApi from '@/api/admin'
import type { AdminUserDto, AdminWorkspaceDto } from '@/types/admin'

const router = useRouter()
const auth = useAuthStore()
const workspaceStore = useWorkspaceStore()

const isAdmin = computed(() => Boolean(auth.user?.systemAdmin))
const denied = computed(() => auth.initialized && Boolean(auth.user) && !isAdmin.value)
const myId = computed(() => auth.user?.id ?? null)

/* ------------------------------------------------------------------ */
/* 列表                                                                 */
/* ------------------------------------------------------------------ */

const loading = ref(false)
const rows = ref<AdminWorkspaceDto[]>([])
const errorText = ref('')

const total = computed(() => rows.value.length)

async function fetchWorkspaces(): Promise<void> {
  if (!isAdmin.value) return
  loading.value = true
  errorText.value = ''
  try {
    rows.value = await adminApi.listWorkspaces()
  } catch {
    // 拦截器已经弹过错误提示，这里只保留页面内的重试入口
    rows.value = []
    errorText.value = '工作区列表加载失败，请确认后端服务可用后重试。'
  } finally {
    loading.value = false
  }
}

/* ------------------------------------------------------------------ */
/* 所有者下拉（GET /admin/users）                                        */
/* ------------------------------------------------------------------ */

const owners = ref<AdminUserDto[]>([])
const ownersLoading = ref(false)

async function fetchOwners(): Promise<void> {
  if (!isAdmin.value || owners.value.length > 0) return
  ownersLoading.value = true
  try {
    const res = await adminApi.listUsers({ page: 0, size: 200 })
    owners.value = res.items
  } catch {
    owners.value = []
  } finally {
    ownersLoading.value = false
  }
}

const ownerOptions = computed(() =>
  owners.value.map((u) => ({
    value: u.id,
    label: `${u.displayName}（${u.email}）`,
  })),
)

/* ------------------------------------------------------------------ */
/* 新建 / 编辑                                                          */
/* ------------------------------------------------------------------ */

const wsColors = ['#4F46E5', '#0EA5E9', '#10B981', '#F59E0B', '#EF4444', '#8B5CF6', '#EC4899', '#14B8A6']

const formRef = ref<FormInstance>()
const formOpen = ref(false)
const saving = ref(false)
const editing = ref<AdminWorkspaceDto | null>(null)

const form = reactive({
  name: '',
  description: '',
  color: wsColors[0],
  ownerId: null as number | null,
})

const rules = {
  name: [
    { required: true, message: '请输入工作区名称', trigger: 'blur' },
    { max: 120, message: '名称不能超过 120 个字符', trigger: 'blur' },
  ],
}

function openCreate(): void {
  editing.value = null
  form.name = ''
  form.description = ''
  form.color = wsColors[0]
  form.ownerId = myId.value
  formOpen.value = true
  formRef.value?.clearValidate()
  void fetchOwners()
}

function openEdit(record: AdminWorkspaceDto): void {
  editing.value = record
  form.name = record.name
  form.description = record.description ?? ''
  form.color = record.color || wsColors[0]
  form.ownerId = record.ownerId ?? myId.value
  formOpen.value = true
  formRef.value?.clearValidate()
  void fetchOwners()
}

async function submitForm(): Promise<void> {
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  const name = form.name.trim()
  saving.value = true
  try {
    if (editing.value) {
      await adminApi.updateWorkspace(editing.value.id, {
        name,
        description: form.description.trim() || undefined,
        color: form.color,
        ownerId: form.ownerId ?? undefined,
      })
      message.success(`已保存「${name}」`)
    } else {
      await adminApi.createWorkspace({
        name,
        description: form.description.trim() || undefined,
        color: form.color,
        ownerId: form.ownerId ?? undefined,
      })
      message.success(`已创建工作区「${name}」`)
    }
    formOpen.value = false
    // 先刷新左侧工作区切换器，再重拉本页列表
    await workspaceStore.fetchList()
    await fetchWorkspaces()
  } catch {
    // 拦截器已提示
  } finally {
    saving.value = false
  }
}

/* ------------------------------------------------------------------ */
/* 进入 / 归档 / 删除                                                    */
/* ------------------------------------------------------------------ */

async function enterWorkspace(record: AdminWorkspaceDto): Promise<void> {
  if (record.archived) {
    message.warning('已归档的工作区不能进入，请先恢复')
    return
  }
  try {
    await workspaceStore.switchTo(record.id)
    await router.push('/projects')
  } catch {
    // 切换失败时拦截器已提示
  }
}

function toggleArchived(record: AdminWorkspaceDto): void {
  const next = !record.archived
  Modal.confirm({
    title: next ? `归档「${record.name}」？` : `恢复「${record.name}」？`,
    content: next
      ? `归档后该工作区转为只读：${record.memberCount} 名成员仍能看到历史项目与任务，但不能再新建或修改，也不会出现在工作区切换菜单里。归档不会删除任何数据。`
      : '恢复后成员可以继续在该工作区里新建项目、任务并正常协作。',
    okText: next ? '归档' : '恢复',
    cancelText: '取消',
    onOk: async () => {
      try {
        await adminApi.updateWorkspace(record.id, { archived: next })
        message.success(next ? `已归档「${record.name}」` : `已恢复「${record.name}」`)
        await workspaceStore.fetchList()
        await fetchWorkspaces()
      } catch {
        // 拦截器已提示
      }
    },
  })
}

const delOpen = ref(false)
const delTarget = ref<AdminWorkspaceDto | null>(null)
const delText = ref('')
const deleting = ref(false)

const delMatched = computed(
  () => Boolean(delTarget.value) && delText.value.trim() === (delTarget.value?.name ?? ''),
)
const delIsCurrent = computed(
  () => Boolean(delTarget.value) && workspaceStore.currentId === delTarget.value?.id,
)

function openDelete(record: AdminWorkspaceDto): void {
  delTarget.value = record
  delText.value = ''
  delOpen.value = true
}

async function confirmDelete(): Promise<void> {
  const target = delTarget.value
  if (!target || !delMatched.value) return
  deleting.value = true
  try {
    await adminApi.deleteWorkspace(target.id)
    message.success(`已删除工作区「${target.name}」`)
    delOpen.value = false
    delTarget.value = null
    delText.value = ''
    // 左侧切换器可能正好停在被删的工作区上，刷新后 store 会自动纠正选择
    await workspaceStore.fetchList()
    await fetchWorkspaces()
  } catch {
    // 拦截器已提示
  } finally {
    deleting.value = false
  }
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
    title: '工作区',
    dataIndex: 'name',
    key: 'workspace',
    width: 240,
    render: (_, record) =>
      h('div', { class: 'ws-cell' }, [
        h('span', {
          class: 'ws-cell__dot',
          style: { background: record.color || '#4F46E5' },
        }),
        h('div', { class: 'ws-cell__meta' }, [
          h('strong', record.name),
          h('em', `/${record.slug}`),
        ]),
      ]),
  },
  {
    title: '所有者',
    dataIndex: 'ownerName',
    key: 'ownerName',
    width: 140,
    render: (_, record) =>
      record.ownerName
        ? h('span', record.ownerName)
        : h('span', { class: 'muted' }, '—'),
  },
  {
    title: '成员数',
    dataIndex: 'memberCount',
    key: 'memberCount',
    width: 80,
    render: (_, record) => h('span', { class: 'muted' }, `${record.memberCount}`),
  },
  {
    title: '项目数',
    dataIndex: 'projectCount',
    key: 'projectCount',
    width: 80,
    render: (_, record) => h('span', { class: 'muted' }, `${record.projectCount}`),
  },
  {
    title: '任务数',
    dataIndex: 'taskCount',
    key: 'taskCount',
    width: 80,
    render: (_, record) => h('span', { class: 'muted' }, `${record.taskCount}`),
  },
  {
    title: '状态',
    dataIndex: 'archived',
    key: 'archived',
    width: 96,
    render: (_, record) =>
      record.archived
        ? h(Tag, { color: 'default', variant: 'filled' }, () => '已归档')
        : h(Tag, { color: 'success', variant: 'filled' }, () => '正常'),
  },
  {
    title: '创建时间',
    dataIndex: 'createdAt',
    key: 'createdAt',
    width: 150,
    render: (_, record) => h('span', { class: 'muted' }, formatTime(record.createdAt)),
  },
  {
    title: '操作',
    key: 'action',
    width: 250,
    fixed: 'right',
    render: (_, record) =>
      h('div', { class: 'row-actions' }, [
        record.archived
          ? h('span', { class: 'row-actions__disabled', title: '已归档的工作区不能进入' }, '进入')
          : h('a', { onClick: () => void enterWorkspace(record as AdminWorkspaceDto) }, '进入'),
        h('a', { onClick: () => openEdit(record as AdminWorkspaceDto) }, '编辑'),
        h('a', {
          onClick: () => toggleArchived(record as AdminWorkspaceDto),
        }, record.archived ? '恢复' : '归档'),
        h('a', {
          class: 'row-actions__danger',
          onClick: () => openDelete(record as AdminWorkspaceDto),
        }, '删除'),
      ]),
  },
])

// auth.user 由 MainLayout 异步加载，第一次进入时可能还是 null，等 isAdmin 变 true 再拉数据
watch(
  isAdmin,
  (value) => {
    if (value && rows.value.length === 0 && !loading.value) {
      void fetchWorkspaces()
      void fetchOwners()
    }
  },
  { immediate: true },
)
</script>

<template>
  <div class="page">
    <a-result
      v-if="denied"
      status="403"
      title="只有系统管理员可以管理工作区"
      sub-title="当前账号没有工作区管理权限。跨工作区的查看、新建、归档与删除均由系统管理员统一处理。"
    >
      <template #extra>
        <a-button type="primary" @click="$router.push('/dashboard')">回到工作台</a-button>
      </template>
    </a-result>

    <template v-else>
      <div class="page-header">
        <div>
          <h1 class="page-title">工作区管理</h1>
          <p class="page-subtitle">
            共 {{ total }} 个工作区 · 只有系统管理员能跨工作区查看
          </p>
        </div>
        <a-space>
          <a-button :loading="loading" @click="fetchWorkspaces">
            <ReloadOutlined /> 刷新
          </a-button>
          <a-button type="primary" @click="openCreate">
            <PlusOutlined /> 新建工作区
          </a-button>
        </a-space>
      </div>

      <a-alert
        class="notice"
        type="info"
        show-icon
        title="工作区是最外层的数据边界"
        description="每个工作区拥有独立的项目、任务、成员与标签。归档只会转为只读；删除是硬删除，会连带清空该工作区下的全部业务数据。"
      />

      <div class="surface panel">
        <div class="panel__head">
          <div>
            <h2 class="section-title">工作区列表</h2>
            <p class="panel__sub">进入会切换左侧当前工作区并跳到项目页；删除会级联清理项目、任务、工时与附件</p>
          </div>
          <a-tag variant="filled" color="#EEF2FF" class="panel__tag">
            <SafetyCertificateOutlined /> 管理员专属
          </a-tag>
        </div>

        <a-alert
          v-if="errorText"
          class="panel__error"
          type="error"
          show-icon
          :title="errorText"
        >
          <template #action>
            <a-button size="small" @click="fetchWorkspaces">重试</a-button>
          </template>
        </a-alert>

        <a-table
          v-if="loading || rows.length > 0"
          :columns="columns"
          :data-source="rows"
          :loading="loading"
          row-key="id"
          size="middle"
          :pagination="false"
          :scroll="{ x: 1120 }"
        />

        <a-empty v-else-if="!errorText" class="panel__empty" description="还没有任何工作区，先创建一个吧">
          <a-button type="primary" @click="openCreate">
            <PlusOutlined /> 新建工作区
          </a-button>
        </a-empty>
      </div>
    </template>

    <!-- 新建 / 编辑 -->
    <a-modal
      v-model:open="formOpen"
      :title="editing ? '编辑工作区' : '新建工作区'"
      :ok-text="editing ? '保存' : '创建'"
      cancel-text="取消"
      width="540px"
      destroy-on-hidden
      :confirm-loading="saving"
      @ok="submitForm"
    >
      <a-form ref="formRef" :model="form" :rules="rules" layout="vertical">
        <a-form-item
          label="名称"
          name="name"
          extra="显示在左侧栏顶部与所有成员的工作区切换菜单里"
        >
          <a-input v-model:value="form.name" placeholder="例如：浪潮云研发中心" :maxlength="120" show-count />
        </a-form-item>

        <a-form-item label="描述">
          <a-textarea
            v-model:value="form.description"
            placeholder="一句话说明这个工作区做什么（可选）"
            :rows="3"
            :maxlength="500"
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
              :class="{ 'ws-colors__dot--active': form.color === c }"
              :style="{ background: c }"
              @click="form.color = c"
            />
          </div>
        </a-form-item>

        <a-form-item label="所有者" extra="所有者默认拥有该工作区的管理权限">
          <a-select
            v-model:value="form.ownerId"
            show-search
            allow-clear
            option-filter-prop="label"
            placeholder="选择所有者"
            :loading="ownersLoading"
            :options="ownerOptions"
          />
        </a-form-item>
      </a-form>
    </a-modal>

    <!-- 删除：必须输入工作区名称才能确认 -->
    <a-modal
      v-model:open="delOpen"
      :title="delTarget ? `删除工作区「${delTarget.name}」？` : '删除工作区'"
      width="540px"
      destroy-on-hidden
      ok-text="永久删除"
      cancel-text="取消"
      ok-type="danger"
      :confirm-loading="deleting"
      :ok-button-props="{ disabled: !delMatched, danger: true }"
      :mask-closable="!deleting"
      @ok="confirmDelete"
    >
      <template v-if="delTarget">
        <a-alert
          type="error"
          show-icon
          title="硬删除，删除后无法恢复"
          description="工作区连同其中的全部数据会立即从数据库移除，没有回收站，也不能通过归档替代。"
        />

        <div class="ws-del-confirm">
          <p>即将永久删除 <strong>{{ delTarget.name }}</strong>，同时清理：</p>
          <ul>
            <li><strong>{{ delTarget.projectCount }}</strong> 个项目与 <strong>{{ delTarget.taskCount }}</strong> 个任务</li>
            <li>这些任务下的评论、附件、工时记录与活动动态</li>
            <li>里程碑、迭代、标签、站内通知与知识库绑定</li>
            <li>该工作区的 <strong>{{ delTarget.memberCount }}</strong> 名成员关系（成员账号本身保留）</li>
            <li>该工作区相关的 AI 会话记录</li>
          </ul>
          <p v-if="delIsCurrent" class="ws-del-confirm__warn">
            这个工作区正是你当前正在使用的，删除后会自动切换到其他工作区。
          </p>
          <p class="ws-del-confirm__warn">如果只是想让工作区停下来，请改用「归档」。</p>
        </div>

        <div class="ws-del-verify">
          <label for="ws-del-input">
            请输入工作区名称 <code>{{ delTarget.name }}</code> 以确认
          </label>
          <a-input
            id="ws-del-input"
            v-model:value="delText"
            :placeholder="delTarget.name"
            autocomplete="off"
            @press-enter="confirmDelete"
          />
          <p v-if="delText && !delMatched" class="ws-del-verify__hint">名称不一致，确定按钮已禁用</p>
        </div>
      </template>
    </a-modal>
  </div>
</template>

<style scoped>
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

.panel__error {
  margin-bottom: 14px;
  border-radius: 10px;
}

.panel__empty {
  padding: 48px 0;
}

/* 表格单元格里的内容是用 h() 渲染的，拿不到 scoped 属性，
   所以这里必须用 :deep() 从 .panel 往下穿透，否则样式完全不生效 */
.panel :deep(.ws-cell) {
  display: flex;
  align-items: center;
  gap: 10px;
}

.panel :deep(.ws-cell__dot) {
  width: 12px;
  height: 12px;
  flex: 0 0 12px;
  border-radius: 4px;
  display: inline-block;
}

.panel :deep(.ws-cell__meta) {
  display: flex;
  flex-direction: column;
  line-height: 1.35;
  min-width: 0;
}

.panel :deep(.ws-cell__meta strong) {
  font-size: 13.5px;
  color: var(--astra-text);
}

.panel :deep(.ws-cell__meta em) {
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

.panel :deep(.row-actions > *) {
  position: relative;
  font-size: 13px;
  line-height: 20px;
  white-space: nowrap;
}

.panel :deep(.row-actions a) {
  color: var(--astra-primary);
}

/* 操作之间的竖向分隔线，让几个操作各自独立、不粘在一起 */
.panel :deep(.row-actions > * + *)::before {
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

.panel :deep(.row-actions__disabled) {
  color: var(--astra-text-muted);
  cursor: not-allowed;
}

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

.ws-del-verify {
  margin-top: 14px;
  padding-top: 14px;
  border-top: 1px dashed var(--astra-border);
}

.ws-del-verify label {
  display: block;
  font-size: 12.5px;
  color: var(--astra-text-secondary);
  margin-bottom: 8px;
}

.ws-del-verify code {
  padding: 1px 6px;
  border-radius: 5px;
  background: #f1f5f9;
  color: #b91c1c;
  font-family: 'JetBrains Mono', 'SFMono-Regular', Consolas, monospace;
}

.ws-del-verify__hint {
  margin: 6px 0 0;
  font-size: 12px;
  color: #b91c1c;
}

/* Modal 内容被 teleport 到 body，scoped 的 [data-v] 祖先匹配不到，
   所以删除确认弹窗里的排版用 :global() 落到真实 DOM 上 */
:global(.ws-del-confirm) {
  margin-top: 12px;
}

:global(.ws-del-confirm p) {
  margin: 0 0 8px;
  font-size: 13px;
  line-height: 1.7;
  color: var(--astra-text);
}

:global(.ws-del-confirm ul) {
  margin: 0 0 10px;
  padding-left: 18px;
  font-size: 13px;
  line-height: 1.8;
  color: var(--astra-text-secondary);
}

:global(.ws-del-confirm__warn) {
  color: #b91c1c;
  font-size: 12.5px;
}
</style>
