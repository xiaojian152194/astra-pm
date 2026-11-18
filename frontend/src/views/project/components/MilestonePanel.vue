<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { message, Modal, type FormInstance } from 'antdv-next'
import { DeleteOutlined, EditOutlined, FlagOutlined, PlusOutlined } from '@antdv-next/icons'
import dayjs, { type Dayjs } from 'dayjs'
import * as milestoneApi from '@/api/milestone'
import type { MilestoneStatus, MilestoneDto, MilestonePayload } from '@/types/plan'

const props = defineProps<{
  projectId: number
  /** 可选：父级在关联数据变更后自增，用于触发重新拉取 */
  version?: number
}>()

const emit = defineEmits<{
  changed: []
}>()

const statusMeta: Record<MilestoneStatus, { label: string; color: string }> = {
  PLANNED: { label: '计划中', color: '#4F46E5' },
  AT_RISK: { label: '有风险', color: '#F59E0B' },
  DONE: { label: '已完成', color: '#16A34A' },
}

const statusOptions = (Object.keys(statusMeta) as MilestoneStatus[]).map((value) => ({
  value,
  label: statusMeta[value].label,
}))

const loading = ref(false)
const milestones = ref<MilestoneDto[]>([])
const expanded = ref(false)

const modalOpen = ref(false)
const saving = ref(false)
const editingId = ref<number | null>(null)
const formRef = ref<FormInstance>()

const form = reactive({
  name: '',
  description: '',
  dueDate: null as Dayjs | null,
  status: 'PLANNED' as MilestoneStatus,
})

const rules = {
  name: [
    { required: true, message: '请输入里程碑名称', trigger: 'blur' },
    { max: 120, message: '名称最多 120 个字符', trigger: 'blur' },
  ],
}

const modalTitle = computed(() => (editingId.value === null ? '新建里程碑' : '编辑里程碑'))

function percentOf(item: MilestoneDto): number {
  if (!item.taskCount) return 0
  return Math.round((item.doneCount / item.taskCount) * 100)
}

function overdueDays(item: MilestoneDto): number {
  if (!item.dueDate || item.status === 'DONE') return 0
  const diff = dayjs(item.dueDate).startOf('day').diff(dayjs().startOf('day'), 'day')
  return diff < 0 ? Math.abs(diff) : 0
}

async function load(): Promise<void> {
  loading.value = true
  try {
    milestones.value = await milestoneApi.listMilestones(props.projectId)
  } catch {
    milestones.value = []
  } finally {
    loading.value = false
  }
}

function resetForm(): void {
  form.name = ''
  form.description = ''
  form.dueDate = null
  form.status = 'PLANNED'
  formRef.value?.clearValidate()
}

function openCreate(): void {
  editingId.value = null
  resetForm()
  modalOpen.value = true
}

function openEdit(item: MilestoneDto): void {
  editingId.value = item.id
  form.name = item.name
  form.description = item.description ?? ''
  form.dueDate = item.dueDate ? dayjs(item.dueDate) : null
  form.status = item.status
  modalOpen.value = true
}

async function submit(): Promise<void> {
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  saving.value = true
  try {
    const payload: MilestonePayload = {
      name: form.name.trim(),
      description: form.description.trim() || undefined,
      dueDate: form.dueDate ? form.dueDate.format('YYYY-MM-DD') : undefined,
      status: form.status,
    }
    if (editingId.value === null) {
      await milestoneApi.createMilestone(props.projectId, payload)
      message.success('里程碑已创建')
    } else {
      await milestoneApi.updateMilestone(editingId.value, payload)
      message.success('里程碑已更新')
    }
    modalOpen.value = false
    emit('changed')
    await load()
  } catch {
    // 请求拦截器已提示
  } finally {
    saving.value = false
  }
}

function confirmDelete(item: MilestoneDto): void {
  Modal.confirm({
    title: '删除里程碑',
    content: `确定删除「${item.name}」吗？已关联的 ${item.taskCount} 个任务不会被删除，只会解除关联。`,
    okText: '删除',
    okType: 'danger',
    cancelText: '取消',
    onOk: async () => {
      await milestoneApi.deleteMilestone(item.id)
      message.success('里程碑已删除')
      emit('changed')
      await load()
    },
  })
}

const visibleList = computed(() =>
  expanded.value ? milestones.value : milestones.value.slice(0, 9),
)

onMounted(load)

watch(
  [() => props.projectId, () => props.version],
  () => {
    expanded.value = false
    void load()
  },
)
</script>

<template>
  <div class="milestone">
    <div class="panel__head">
      <div>
        <h2 class="section-title"><FlagOutlined /> 里程碑</h2>
        <p class="panel__sub">
          共 {{ milestones.length }} 个里程碑，按截止日期检查风险，逾期未完成的会标红
        </p>
      </div>
      <a-button type="primary" size="small" @click="openCreate">
        <PlusOutlined /> 新建里程碑
      </a-button>
    </div>

    <a-spin :spinning="loading" description="正在加载里程碑…">
      <div v-if="milestones.length" class="milestone__grid">
        <article
          v-for="item in visibleList"
          :key="item.id"
          class="milestone-card"
          :class="{ 'milestone-card--overdue': overdueDays(item) > 0 }"
        >
          <header class="milestone-card__head">
            <span class="milestone-card__name" :title="item.name">{{ item.name }}</span>
            <a-tag variant="filled" :color="statusMeta[item.status].color" class="milestone-card__status">
              {{ statusMeta[item.status].label }}
            </a-tag>
          </header>

          <p class="milestone-card__desc">{{ item.description || '暂无描述' }}</p>

          <div class="milestone-card__meta">
            <span class="milestone-card__date" :class="{ 'milestone-card__date--overdue': overdueDays(item) > 0 }">
              {{ item.dueDate ? `截止 ${item.dueDate}` : '未设置截止日期' }}
              <em v-if="overdueDays(item) > 0">· 逾期 {{ overdueDays(item) }} 天</em>
            </span>
            <span class="milestone-card__count">{{ item.doneCount }}/{{ item.taskCount }}</span>
          </div>

          <a-progress
            :percent="percentOf(item)"
            size="small"
            :show-info="false"
            :stroke-color="overdueDays(item) > 0 ? '#DC2626' : statusMeta[item.status].color"
          />

          <footer class="milestone-card__foot">
            <a-button type="link" size="small" @click="openEdit(item)">
              <EditOutlined /> 编辑
            </a-button>
            <a-button type="link" size="small" danger @click="confirmDelete(item)">
              <DeleteOutlined /> 删除
            </a-button>
          </footer>
        </article>
      </div>

      <a-empty
        v-else-if="!loading"
        class="panel__empty"
        description="还没有里程碑，用里程碑把关键的交付节点标出来"
      >
        <a-button type="primary" size="small" @click="openCreate">
          <PlusOutlined /> 新建里程碑
        </a-button>
      </a-empty>
    </a-spin>

    <div v-if="milestones.length > 9" class="milestone__more">
      <a-button type="link" size="small" @click="expanded = !expanded">
        {{ expanded ? '收起' : `展开全部 ${milestones.length} 个` }}
      </a-button>
    </div>

    <a-modal
      v-model:open="modalOpen"
      :title="modalTitle"
      ok-text="保存"
      cancel-text="取消"
      width="540px"
      destroy-on-hidden
      :confirm-loading="saving"
      @ok="submit"
      @cancel="resetForm"
    >
      <a-form ref="formRef" :model="form" :rules="rules" layout="vertical" class="milestone-form">
        <a-form-item label="里程碑名称" name="name">
          <a-input v-model:value="form.name" placeholder="例如：1.0 版本发布" :maxlength="120" />
        </a-form-item>

        <div class="form-row">
          <a-form-item label="截止日期" name="dueDate">
            <a-date-picker v-model:value="form.dueDate" class="form-full" placeholder="选择日期" />
          </a-form-item>
          <a-form-item label="状态" name="status">
            <a-select v-model:value="form.status" :options="statusOptions" class="form-full" />
          </a-form-item>
        </div>

        <a-form-item label="描述" name="description">
          <a-textarea
            v-model:value="form.description"
            placeholder="这个里程碑包含哪些交付物、验收标准是什么"
            :rows="3"
            :maxlength="2000"
            show-count
          />
        </a-form-item>
      </a-form>
    </a-modal>
  </div>
</template>

<style scoped>
.milestone {
  min-width: 0;
}

.panel__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 14px;
  flex-wrap: wrap;
}

.panel__head .section-title {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.panel__sub {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--astra-text-muted);
}

.panel__empty {
  padding: 44px 0;
}

.milestone__grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(268px, 1fr));
  gap: 12px;
}

.milestone-card {
  border: 1px solid var(--astra-border);
  border-radius: var(--astra-radius-sm);
  padding: 14px 15px 8px;
  background: #fff;
  display: flex;
  flex-direction: column;
  gap: 8px;
  transition: border-color 0.16s ease, box-shadow 0.16s ease;
}

.milestone-card:hover {
  border-color: #d9dcf0;
  box-shadow: 0 6px 20px -14px rgba(15, 23, 42, 0.45);
}

.milestone-card--overdue {
  border-color: #f3c9c9;
  background: #fffafa;
}

.milestone-card__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
}

.milestone-card__name {
  font-size: 13.5px;
  font-weight: 620;
  line-height: 1.45;
  color: var(--astra-text);
  overflow: hidden;
  text-overflow: ellipsis;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  line-clamp: 2;
  -webkit-box-orient: vertical;
}

.milestone-card__status {
  flex: 0 0 auto;
  margin-inline-end: 0;
  font-size: 11px;
  font-weight: 500;
}

.milestone-card__desc {
  margin: 0;
  font-size: 12px;
  line-height: 1.6;
  color: var(--astra-text-muted);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  min-height: 38px;
}

.milestone-card__meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: 11.5px;
  color: var(--astra-text-secondary);
}

.milestone-card__date--overdue {
  color: var(--astra-danger);
  font-weight: 600;
}

.milestone-card__date em {
  font-style: normal;
}

.milestone-card__count {
  flex: 0 0 auto;
  font-variant-numeric: tabular-nums;
  color: var(--astra-text-muted);
}

.milestone-card__foot {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 4px;
  border-top: 1px dashed var(--astra-border);
  padding-top: 4px;
}

.milestone__more {
  display: flex;
  justify-content: center;
  margin-top: 8px;
}

.milestone-form {
  margin-top: 8px;
}

.form-row {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.form-full {
  width: 100%;
}

:deep(.ant-form-item) {
  margin-bottom: 18px;
}

:deep(.ant-form-item-label > label) {
  font-size: 13px;
  font-weight: 550;
  color: var(--astra-text-secondary);
}

:deep(.ant-progress) {
  margin: 0;
  line-height: 1;
}

@media (max-width: 640px) {
  .form-row {
    grid-template-columns: minmax(0, 1fr);
    gap: 0;
  }
}
</style>
