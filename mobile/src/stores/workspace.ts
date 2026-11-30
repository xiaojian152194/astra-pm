import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { setWorkspaceId } from '@/api/http'
import type { WorkspaceDto } from '@/types'

export const useWorkspaceStore = defineStore('workspace', () => {
  const list = ref<WorkspaceDto[]>([])
  const currentId = ref<number | null>(Number(localStorage.getItem('astra.workspace.id')) || null)

  const current = computed(() => list.value.find((item) => item.id === currentId.value) ?? null)
  const currentName = computed(() => current.value?.name || '未选择工作区')

  function hydrate(items: WorkspaceDto[]): void {
    list.value = items
    if (!items.length) return
    const exists = items.some((item) => item.id === currentId.value)
    if (!exists) setCurrent(items[0].id)
  }

  function setCurrent(id: number | null): void {
    currentId.value = id
    setWorkspaceId(id)
  }

  /** 切换工作区：整页刷新，避免上一个工作区的数据残留 */
  function switchTo(id: number): void {
    if (id === currentId.value) return
    setCurrent(id)
    window.setTimeout(() => window.location.reload(), 100)
  }

  return { list, currentId, current, currentName, hydrate, setCurrent, switchTo }
})
