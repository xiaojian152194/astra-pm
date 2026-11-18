<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { message, Modal, type FormInstance } from 'antdv-next'
import {
  CheckCircleOutlined,
  EditOutlined,
  PlayCircleOutlined,
  PlusOutlined,
  RocketOutlined,
} from '@antdv-next/icons'
import dayjs, { type Dayjs } from 'dayjs'
import * as milestoneApi from '@/api/milestone'
import type { SprintDto, SprintPayload, SprintStatus } from '@/types/plan'

const props = defineProps<{
  projectId: number
  /** 可选：父级在关联数据变更后自增，用于触发重新拉取 */
  version?: number
}>()

const emit = defineEmits<{
  changed: []
}>()

const statusMeta: Record<SprintStatus, { label: string; color: string }> = {
  PLANNED: { label: '计划中', color: '#64748B' },
  ACTIVE: { label: '进行中', color: '#4F46E5' },
  COMPLETED: { label: '已完成', color: '#16A34A' },
}

const statusOrder: Record<SprintStatus, number> = { ACTIVE: 0, PLANNED: 1, COMPLETED: 2 }

const loading = ref(false)
const sprints = ref<SprintDto[]>([])
const busyId = ref<number | null>(null)

const modalOpen = ref(false)
const saving = ref(false)
const editingId = ref<number | null>(null)
const formRef = ref<FormInstance>()

const form = reactive({
  name: '',
  goal: '',
  range: null as [Dayjs, Dayjs] | null,
})

const rules = {
  name: [
    { required: true, message: '请输入迭代名称', trigger: 'blur' },
    { max: 80, message: '名称最多 80 个字符', trigger: 'blur' },
  ],
}

const modalTitle = computed(() => (editingId.value === null ? '新建迭代' : '编辑迭代'))

const sortedSprints = computed(() =>
  [...sprints.value].sort(
    (a, b) =>
      statusOrder[a.status] - statusOrder[b.status] ||
      (a.startDate ?? '').localeCompare(b.startDate ?? '') ||
      a.id - b.id,
  ),
)

const activeSprint = computed(() => sprints.value.find((item) => item.status === 'ACTIVE') ?? null)

function percentOf(item: SprintDto): number {
  if (!item.taskCount) return 0
  return Math.round((item.doneCount / item.taskCount) * 100)
}

function rangeText(item: SprintDto): string {
  if (!item.startDate && !item.endDate) return '未设置起止日期'
  return `${item.startDate || '未定'} ~ ${item.endDate || '未定'}`
}

function remainingText(item: SprintDto): string {
  if (item.status !== 'ACTIVE' || !item.endDate) return ''
  const diff = dayjs(item.endDate).startOf('day').diff(dayjs().startOf('day'), 'day')
  if (diff < 0) return `已超期 ${Math.abs(diff)} 天`
  if (diff === 0) return '今天结束'
  return `剩余 ${diff} 天`
}

async function load(): Promise<void> {
  loading.value = true
  try {
    sprints.value = await milestoneApi.listSprints(props.projectId)
  } catch {
    sprints.value = []
  } finally {
    loading.value = false
  }
}

function resetForm(): void {
  form.name = ''
  form.goal = ''
  form.range = null
  formRef.value?.clearValidate()
}

function openCreate(): void {
  editingId.value = null
  resetForm()
  modalOpen.value = true
}

function openEdit(item: SprintDto): void {
  editingId.value = item.id
  form.name = item.name
  form.goal = item.goal ?? ''
  form.range =
    item.startDate && item.endDate ? [dayjs(item.startDate), dayjs(item.endDate)] : null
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
    const payload: SprintPayload = {
      name: form.name.trim(),
      goal: form.goal.trim() || undefined,
      startDate: form.range?.[0]?.format('YYYY-MM-DD'),
      endDate: form.range?.[1]?.format('YYYY-MM-DD'),
    }
    if (editingId.value === null) {
      await milestoneApi.createSprint(props.projectId, payload)
      message.success('迭代已创建')
    } else {
      await milestoneApi.updateSprint(editingId.value, payload)
      message.success('迭代已更新')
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

async function start(item: SprintDto): Promise<void> {
  busyId.value = item.id
  try {
    await milestoneApi.startSprint(item.id)
    message.success(`迭代「${item.name}」已开始，其它进行中的迭代会被自动完成`)
    emit('changed')
    await load()
  } catch {
    // 请求拦截器已提示
  } finally {
    busyId.value = null
  }
}

function complete(item: SprintDto): void {
  Modal.confirm({
    title: '完成迭代',
    content: `确定完成迭代「${item.name}」吗？完成后该迭代不能再登记新任务，未完成的任务可以挪到下一个迭代。`,
    okText: '完成迭代',
    cancelText: '取消',
    onOk: async () => {
      busyId.value = item.id
      try {
        await milestoneApi.completeSprint(item.id)
        message.success('迭代已完成')
        emit('changed')
        await load()
      } finally {
        busyId.value = null
      }
    },
  })
}

onMounted(load)

watch(
  [() => props.projectId, () => props.version],
  () => {
    void load()
  },
)
</script>

<template>
  <div class="sprint">
    <div class="panel__head">
      <div>
        <h2 class="section-title"><RocketOutlined /> 迭代</h2>
        <p class="panel__sub">
          共 {{ sprints.length }} 个迭代<template v-if="activeSprint">
            ，当前进行中：{{ activeSprint.name }}</template
          >
        </p>
      </div>
      <a-button type="primary" size="small" @click="openCreate">
        <PlusOutlined /> 新建迭代
      </a-button>
    </div>

    <a-spin :spinning="loading" description="正在加载迭代…">
      <div v-if="sortedSprints.length" class="sprint__grid">
        <article
          v-for="item in sortedSprints"
          :key="item.id"
          class="sprint-card"
          :class="{ 'sprint-card--active': item.status === 'ACTIVE' }"
        >
          <header class="sprint-card__head">
            <div class="sprint-card__title-wrap">
              <span class="sprint-card__name" :title="item.name">{{ item.name }}</span>
              <a-tag
                variant="filled"
                :color="statusMeta[item.status].color"
                class="sprint-card__status"
              >
                {{ statusMeta[item.status].label }}
              </a-tag>
              <a-tag
                v-if="item.status === 'ACTIVE'"
                variant="filled"
                color="#EEF2FF"
                class="sprint-card__current"
              >
                当前迭代
              </a-tag>
            </div>
            <span v-if="remainingText(item)" class="sprint-card__remaining">
              {{ remainingText(item) }}
            </span>
          </header>

          <p class="sprint-card__goal">{{ item.goal || '未填写迭代目标' }}</p>

          <div class="sprint-card__dates">
            <span>{{ rangeText(item) }}</span>
            <span class="sprint-card__count">{{ item.doneCount }}/{{ item.taskCount }} 任务</span>
          </div>

          <a-progress
            :percent="percentOf(item)"
            size="small"
            :show-info="false"
            :stroke-color="statusMeta[item.status].color"
          />

          <footer class="sprint-card__foot">
            <div class="sprint-card__actions">
              <a-button
                v-if="item.status === 'PLANNED'"
                type="primary"
                size="small"
                :loading="busyId === item.id"
                @click="start(item)"
              >
                <PlayCircleOutlined /> 开始迭代
              </a-button>
              <a-button
                v-else-if="item.status === 'ACTIVE'"
                type="primary"
                ghost
                size="small"
                :loading="busyId === item.id"
                @click="complete(item)"
              >
                <CheckCircleOutlined /> 完成迭代
              </a-button>
              <a-button type="link" size="small" @click="openEdit(item)">
                <EditOutlined /> 编辑
              </a-button>
            </div>
            <span class="sprint-card__progress-text">{{ percentOf(item) }}%</span>
          </footer>
        </article>
      </div>

      <a-empty
        v-else-if="!loading"
        class="panel__empty"
        description="还没有迭代，创建一个迭代把这段时间要做的任务框起来"
      >
        <a-button type="primary" size="small" @click="openCreate">
          <PlusOutlined /> 新建迭代
        </a-button>
      </a-empty>
    </a-spin>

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
      <a-form ref="formRef" :model="form" :rules="rules" layout="vertical" class="sprint-form">
        <a-form-item label="迭代名称" name="name">
          <a-input v-model:value="form.name" placeholder="例如：Sprint 12（11/18 - 12/01）" :maxlength="80" />
        </a-form-item>

        <a-form-item label="起止日期" name="range" extra="新建时留空也可以在迭代开始后再补">
          <a-range-picker
            v-model:value="form.range"
            class="form-full"
            :placeholder="['开始日期', '结束日期']"
            :presets="[
              { label: '两周', value: [dayjs(), dayjs().add(13, 'day')] },
              { label: '一个月', value: [dayjs(), dayjs().add(29, 'day')] },
            ]"
          />
        </a-form-item>

        <a-form-item label="迭代目标" name="goal">
          <a-textarea
            v-model:value="form.goal"
            placeholder="这段时间要达成的目标，比如：完成支付链路联调"
            :rows="3"
            :maxlength="1000"
            show-count
          />
        </a-form-item>
      </a-form>
    </a-modal>
  </div>
</template>

<style scoped>
.sprint {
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

.sprint__grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(300px, 1fr));
  gap: 12px;
}

.sprint-card {
  border: 1px solid var(--astra-border);
  border-radius: var(--astra-radius-sm);
  padding: 14px 15px 10px;
  background: #fff;
  display: flex;
  flex-direction: column;
  gap: 8px;
  transition: border-color 0.16s ease, box-shadow 0.16s ease;
}

.sprint-card:hover {
  border-color: #d9dcf0;
  box-shadow: 0 6px 20px -14px rgba(15, 23, 42, 0.45);
}

.sprint-card--active {
  border-color: #c7c9f8;
  background: linear-gradient(180deg, #f7f8ff 0%, #ffffff 42%);
  box-shadow: 0 8px 24px -20px rgba(79, 70, 229, 0.75);
}

.sprint-card__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
}

.sprint-card__title-wrap {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  min-width: 0;
}

.sprint-card__name {
  font-size: 13.5px;
  font-weight: 620;
  line-height: 1.45;
  color: var(--astra-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 190px;
}

.sprint-card__status,
.sprint-card__current {
  margin-inline-end: 0;
  font-size: 11px;
  font-weight: 500;
}

.sprint-card__current {
  color: var(--astra-primary);
  font-weight: 600;
}

.sprint-card__remaining {
  flex: 0 0 auto;
  font-size: 11px;
  font-weight: 600;
  color: var(--astra-primary);
  background: var(--astra-primary-soft);
  border-radius: 999px;
  padding: 1px 8px;
  white-space: nowrap;
}

.sprint-card__goal {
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

.sprint-card__dates {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: 11.5px;
  color: var(--astra-text-secondary);
  font-variant-numeric: tabular-nums;
}

.sprint-card__count {
  flex: 0 0 auto;
  color: var(--astra-text-muted);
}

.sprint-card__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  border-top: 1px dashed var(--astra-border);
  padding-top: 6px;
  margin-top: 2px;
}

.sprint-card__actions {
  display: flex;
  align-items: center;
  gap: 4px;
  flex-wrap: wrap;
}

.sprint-card__progress-text {
  font-size: 11.5px;
  font-weight: 650;
  color: var(--astra-text-secondary);
  font-variant-numeric: tabular-nums;
}

.sprint-form {
  margin-top: 8px;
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
</style>
