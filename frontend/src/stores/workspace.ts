import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import * as workspaceApi from '@/api/workspace'
import { WORKSPACE_KEY, setWorkspaceId } from '@/api/http'
import type { CreateWorkspacePayload, MemberDto, WorkspaceDto } from '@/types'

function readStoredId(): number | null {
  const raw = localStorage.getItem(WORKSPACE_KEY)
  if (!raw) return null
  const parsed = Number(raw)
  return Number.isFinite(parsed) ? parsed : null
}

export const useWorkspaceStore = defineStore('workspace', () => {
  const workspaces = ref<WorkspaceDto[]>([])
  const members = ref<MemberDto[]>([])
  const currentId = ref<number | null>(readStoredId())
  const loading = ref(false)
  const membersLoading = ref(false)

  const current = computed<WorkspaceDto | null>(
    () => workspaces.value.find((item) => item.id === currentId.value) ?? null,
  )
  const currentName = computed(() => current.value?.name || '未选择工作区')
  const currentRole = computed(() => current.value?.role || '')
  const hasWorkspace = computed(() => current.value !== null)

  function setCurrent(id: number | null): void {
    currentId.value = id
    setWorkspaceId(id)
  }

  /** 用登录/接口返回的工作区列表初始化，并纠正本地缓存的选择 */
  function hydrate(list: WorkspaceDto[]): void {
    workspaces.value = list
    if (!list.length) {
      setCurrent(null)
      return
    }
    const exists = list.some((item) => item.id === currentId.value)
    if (!exists) setCurrent(list[0].id)
  }

  async function fetchList(): Promise<WorkspaceDto[]> {
    loading.value = true
    try {
      const list = await workspaceApi.listWorkspaces()
      hydrate(list)
      return list
    } finally {
      loading.value = false
    }
  }

  async function switchTo(id: number): Promise<void> {
    if (id === currentId.value) return
    setCurrent(id)
    members.value = []
    await fetchMembers()
  }

  async function fetchMembers(): Promise<void> {
    if (!currentId.value) {
      members.value = []
      return
    }
    membersLoading.value = true
    try {
      members.value = await workspaceApi.listMembers(currentId.value)
    } finally {
      membersLoading.value = false
    }
  }

  async function create(payload: CreateWorkspacePayload): Promise<WorkspaceDto> {
    const created = await workspaceApi.createWorkspace(payload)
    await fetchList()
    setCurrent(created.id)
    return created
  }

  /** 修改当前工作区信息（名称/描述/颜色），并同步到本地列表 */
  async function updateInfo(payload: {
    name?: string
    description?: string
    color?: string
  }): Promise<WorkspaceDto> {
    if (!currentId.value) throw new Error('未选择工作区')
    const updated = await workspaceApi.updateWorkspace(currentId.value, payload)
    const index = workspaces.value.findIndex((item) => item.id === updated.id)
    if (index >= 0) workspaces.value[index] = updated
    return updated
  }

  function reset(): void {
    workspaces.value = []
    members.value = []
    loading.value = false
    setCurrent(null)
  }

  return {
    workspaces,
    members,
    currentId,
    current,
    currentName,
    currentRole,
    hasWorkspace,
    loading,
    membersLoading,
    hydrate,
    setCurrent,
    fetchList,
    fetchMembers,
    switchTo,
    create,
    updateInfo,
    reset,
  }
})
