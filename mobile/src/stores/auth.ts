import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import * as api from '@/api'
import { TOKEN_KEY, setWorkspaceId } from '@/api/http'
import type { UserDto, WorkspaceDto } from '@/types'

export const useAuthStore = defineStore('auth', () => {
  const token = ref(localStorage.getItem(TOKEN_KEY) ?? '')
  const user = ref<UserDto | null>(null)
  const workspaces = ref<WorkspaceDto[]>([])
  const loading = ref(false)

  const isLoggedIn = computed(() => Boolean(token.value))
  const displayName = computed(() => user.value?.displayName || '未登录')
  const avatarText = computed(() => (user.value?.displayName || 'A').slice(0, 1).toUpperCase())
  const avatarColor = computed(() => user.value?.avatarColor || '#4F46E5')

  function applySession(res: { token: string; user: UserDto; workspaces: WorkspaceDto[] }): void {
    token.value = res.token
    localStorage.setItem(TOKEN_KEY, res.token)
    user.value = res.user
    workspaces.value = res.workspaces
  }

  async function login(email: string, password: string): Promise<void> {
    loading.value = true
    try {
      const res = await api.login({ email: email.trim(), password })
      applySession(res)
      if (res.workspaces.length && !localStorage.getItem('astra.workspace.id')) {
        setWorkspaceId(res.workspaces[0].id)
      }
    } finally {
      loading.value = false
    }
  }

  async function loadMe(): Promise<void> {
    if (!token.value) return
    const res = await api.fetchMe()
    user.value = res.user
    workspaces.value = res.workspaces
    if (res.workspaces.length && !localStorage.getItem('astra.workspace.id')) {
      setWorkspaceId(res.workspaces[0].id)
    }
  }

  function logout(): void {
    token.value = ''
    user.value = null
    workspaces.value = []
    localStorage.removeItem(TOKEN_KEY)
    localStorage.removeItem('astra.workspace.id')
  }

  return {
    token,
    user,
    workspaces,
    loading,
    isLoggedIn,
    displayName,
    avatarText,
    avatarColor,
    login,
    loadMe,
    logout,
    applySession,
  }
})
