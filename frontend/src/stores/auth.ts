import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import * as authApi from '@/api/auth'
import { TOKEN_KEY } from '@/api/http'
import type { AuthRes, LoginPayload, RegisterPayload, UserDto } from '@/types'
import { useWorkspaceStore } from './workspace'

export const useAuthStore = defineStore('auth', () => {
  const token = ref<string>(localStorage.getItem(TOKEN_KEY) ?? '')
  const user = ref<UserDto | null>(null)
  const submitting = ref(false)
  const initialized = ref(false)

  const isLoggedIn = computed(() => Boolean(token.value))
  const displayName = computed(() => user.value?.displayName || '访客')
  const avatarText = computed(() => (user.value?.displayName || 'A').slice(0, 1).toUpperCase())
  const avatarColor = computed(() => user.value?.avatarColor || '#4F46E5')

  function persistToken(value: string): void {
    token.value = value
    if (value) localStorage.setItem(TOKEN_KEY, value)
    else localStorage.removeItem(TOKEN_KEY)
  }

  function applySession(res: AuthRes): void {
    persistToken(res.token)
    user.value = res.user
    useWorkspaceStore().hydrate(res.workspaces)
  }

  /** 账号密码登录 */
  async function login(payload: LoginPayload): Promise<AuthRes> {
    submitting.value = true
    try {
      const res = await authApi.login(payload)
      applySession(res)
      initialized.value = true
      return res
    } finally {
      submitting.value = false
    }
  }

  /** 注册（后端直接返回 token，等同于登录成功） */
  async function register(payload: RegisterPayload): Promise<AuthRes> {
    submitting.value = true
    try {
      const res = await authApi.register(payload)
      applySession(res)
      initialized.value = true
      return res
    } finally {
      submitting.value = false
    }
  }

  /** 刷新当前用户与工作区（进入主框架时调用一次） */
  async function loadMe(): Promise<void> {
    if (!token.value) return
    try {
      const res = await authApi.fetchMe()
      user.value = res.user
      useWorkspaceStore().hydrate(res.workspaces)
    } finally {
      initialized.value = true
    }
  }

  function updateUser(next: UserDto): void {
    user.value = next
  }

  /** 退出登录：清空 token / 用户 / 工作区 */
  function logout(): void {
    persistToken('')
    user.value = null
    initialized.value = false
    useWorkspaceStore().reset()
  }

  return {
    token,
    user,
    submitting,
    initialized,
    isLoggedIn,
    displayName,
    avatarText,
    avatarColor,
    login,
    register,
    loadMe,
    updateUser,
    logout,
  }
})
