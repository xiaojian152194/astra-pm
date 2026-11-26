<script setup lang="ts">
import { computed, h, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message, type MenuInfo, type MenuProps } from 'antdv-next'
import {
  AppstoreOutlined,
  BarChartOutlined,
  BellOutlined,
  BookOutlined,
  CheckSquareOutlined,
  ClusterOutlined,
  DashboardOutlined,
  DownOutlined,
  LogoutOutlined,
  MenuFoldOutlined,
  MenuUnfoldOutlined,
  ProjectOutlined,
  RobotOutlined,
  SafetyCertificateOutlined,
  SearchOutlined,
  SettingOutlined,
  TeamOutlined,
  UserOutlined,
} from '@antdv-next/icons'
import { useAuthStore } from '@/stores/auth'
import { useWorkspaceStore } from '@/stores/workspace'
import * as notificationApi from '@/api/notification'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const workspaceStore = useWorkspaceStore()

const collapsed = ref(false)
const keyword = ref('')
const unread = ref(0)
let unreadTimer: ReturnType<typeof setInterval> | null = null

const pageTitle = computed(() => route.meta.title || '工作台')
const workspaceName = computed(() => workspaceStore.currentName)

const menuItems = computed<MenuProps['items']>(() => [
  {
    type: 'group',
    label: '工作',
    children: [
      { key: '/dashboard', icon: h(DashboardOutlined), label: '工作台' },
      { key: '/projects', icon: h(ProjectOutlined), label: '项目' },
      { key: '/my-tasks', icon: h(CheckSquareOutlined), label: '我的任务' },
    ],
  },
  {
    type: 'group',
    label: '协作',
    children: [
      { key: '/activities', icon: h(AppstoreOutlined), label: '动态' },
      { key: '/notifications', icon: h(BellOutlined), label: '通知' },
      { key: '/team', icon: h(TeamOutlined), label: '团队成员' },
    ],
  },
  {
    type: 'group',
    label: '智能',
    children: [
      { key: '/ai', icon: h(RobotOutlined), label: 'AI 助手' },
      { key: '/knowledge', icon: h(BookOutlined), label: '知识库' },
      { key: '/reports', icon: h(BarChartOutlined), label: '报表' },
    ],
  },
  {
    type: 'group',
    label: '系统',
    children: [
      { key: '/settings', icon: h(SettingOutlined), label: '设置' },
      ...(auth.user?.systemAdmin
        ? [
            { key: '/admin/workspaces', icon: h(ClusterOutlined), label: '工作区管理' },
            { key: '/admin/users', icon: h(SafetyCertificateOutlined), label: '用户管理' },
          ]
        : []),
    ],
  },
])

const selectedKeys = computed<string[]>(() =>
  route.path.startsWith('/projects') ? ['/projects'] : [route.path],
)

const workspaceMenu = computed<MenuProps>(() => ({
  items: workspaceStore.workspaces.map((item) => ({
    key: String(item.id),
    label: `${item.name} · ${item.memberCount} 人`,
  })),
  selectedKeys: workspaceStore.currentId ? [String(workspaceStore.currentId)] : [],
  onClick: handleWorkspaceSelect,
}))

const userMenu = computed<MenuProps>(() => ({
  items: [
    { key: 'profile', label: '个人资料', icon: h(UserOutlined), disabled: true },
    { key: 'settings', label: '工作区设置', icon: h(SettingOutlined) },
    { type: 'divider' },
    { key: 'logout', label: '退出登录', icon: h(LogoutOutlined), danger: true },
  ],
  onClick: handleUserMenu,
}))

function handleMenuClick(info: MenuInfo): void {
  const key = String(info.key)
  if (key !== route?.path) void router.push(key)
}

function handleWorkspaceSelect(info: MenuInfo): void {
  const id = Number(info.key)
  if (!Number.isFinite(id) || id === workspaceStore.currentId) return
  const name = workspaceStore.workspaces.find((item) => item.id === id)?.name
  // 工作区是数据边界：先写死当前工作区，再整页刷新，
  // 避免上一个工作区的列表、筛选条件、打开的抽屉等残留
  workspaceStore.setCurrent(id)
  message.success(`正在切换到「${name ?? id}」…`)
  window.setTimeout(() => window.location.reload(), 120)
}

function handleUserMenu(info: MenuInfo): void {
  const key = String(info.key)
  if (key === 'logout') {
    auth.logout()
    message.success('已退出登录')
    void router.replace('/login')
  } else if (key === 'settings') {
    void router.push('/settings')
  }
}

function submitSearch(): void {
  const value = keyword.value.trim()
  void router.push({ path: '/projects', query: value ? { keyword: value } : {} })
}

function refreshUnread(): void {
  notificationApi
    .unreadCount()
    .then((res) => {
      unread.value = res.count ?? 0
    })
    .catch(() => {
      unread.value = 0
    })
}

onMounted(async () => {
  if (!auth.user) {
    await auth.loadMe().catch(() => undefined)
  }
  if (!workspaceStore.workspaces.length) {
    await workspaceStore.fetchList().catch(() => undefined)
  }
  refreshUnread()
  unreadTimer = setInterval(refreshUnread, 60_000)
})

onBeforeUnmount(() => {
  if (unreadTimer) clearInterval(unreadTimer)
  unreadTimer = null
})
</script>

<template>
  <a-layout class="app-shell">
    <a-layout-sider
      v-model:collapsed="collapsed"
      class="app-sider"
      theme="dark"
      :width="236"
      :collapsed-width="72"
      :trigger="null"
    >
      <div class="sider-brand">
        <span class="sider-brand__mark">A</span>
        <span v-if="!collapsed" class="sider-brand__meta">
          <strong>Astra PM</strong>
        </span>
      </div>

      <div class="sider-nav astra-scroll-dark">
        <a-menu
          class="app-menu"
          mode="inline"
          theme="dark"
          :items="menuItems"
          :selected-keys="selectedKeys"
          :inline-collapsed="collapsed"
          @click="handleMenuClick"
        />
      </div>
    </a-layout-sider>

    <a-layout class="app-main">
      <a-layout-header class="app-header">
        <div class="header-left">
          <a-tooltip :title="collapsed ? '展开导航' : '收起导航'" placement="bottomLeft">
            <button
              type="button"
              class="header-collapse"
              :aria-label="collapsed ? '展开导航' : '收起导航'"
              @click="collapsed = !collapsed"
            >
              <MenuUnfoldOutlined v-if="collapsed" />
              <MenuFoldOutlined v-else />
            </button>
          </a-tooltip>

          <div class="header-heading">
            <h1 class="header-heading__title">{{ pageTitle }}</h1>
            <span class="header-heading__sub">{{ workspaceName }}</span>
          </div>
        </div>

        <div class="header-right">
          <a-dropdown :menu="workspaceMenu" placement="bottomRight" :trigger="['click']">
            <button type="button" class="workspace-trigger">
              <span
                class="workspace-trigger__dot"
                :style="{ background: workspaceStore.current?.color || '#4F46E5' }"
              ></span>
              <span class="workspace-trigger__name">{{ workspaceName }}</span>
              <DownOutlined class="workspace-trigger__caret" />
            </button>
          </a-dropdown>

          <a-input
            v-model:value="keyword"
            class="header-search"
            placeholder="搜索项目、任务…"
            allow-clear
            @press-enter="submitSearch"
          >
            <template #prefix><SearchOutlined class="header-search__icon" /></template>
          </a-input>

          <a-tooltip title="通知中心">
            <a-badge :count="unread" :overflow-count="99" :offset="[-4, 6]" size="small">
              <button
                type="button"
                class="header-icon-btn"
                @click="router.push('/notifications')"
              >
                <BellOutlined />
              </button>
            </a-badge>
          </a-tooltip>

          <a-dropdown :menu="userMenu" placement="bottomRight" :trigger="['click']">
            <button type="button" class="user-trigger">
              <a-avatar
                :size="32"
                :style="{ backgroundColor: auth.avatarColor, fontWeight: 600 }"
              >
                {{ auth.avatarText }}
              </a-avatar>
              <span class="user-trigger__name">{{ auth.displayName }}</span>
              <DownOutlined class="user-trigger__caret" />
            </button>
          </a-dropdown>
        </div>
      </a-layout-header>

      <a-layout-content class="app-content">
        <router-view v-slot="{ Component }">
          <transition name="fade" mode="out-in">
            <component :is="Component" :key="route.path" />
          </transition>
        </router-view>
      </a-layout-content>
    </a-layout>
  </a-layout>
</template>

<style scoped>
.app-shell {
  min-height: 100vh;
  background: var(--astra-bg);
}

/* ---------------- 左侧栏 ---------------- */
.app-sider {
  position: sticky;
  top: 0;
  height: 100vh;
  background: var(--astra-sidebar) !important;
  overflow: hidden;
  box-shadow: 1px 0 0 rgba(255, 255, 255, 0.04);
}

/* a-layout-sider 会把内容包一层 .ant-layout-sider-children，
   真正的 flex 列布局要落在这层上，否则菜单撑高后整栏超出且没有滚动条 */
.app-sider :deep(.ant-layout-sider-children) {
  display: flex;
  flex-direction: column;
  height: 100%;
  overflow: hidden;
}

.sider-brand {
  height: 64px;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 18px;
  flex: 0 0 64px;
  border-bottom: 1px solid rgba(148, 163, 184, 0.12);
}

.sider-brand__mark {
  width: 34px;
  height: 34px;
  flex: 0 0 34px;
  border-radius: 10px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-weight: 700;
  font-size: 16px;
  color: #fff;
  background: linear-gradient(135deg, #6366f1, #4f46e5 55%, #3730a3);
  box-shadow: 0 6px 16px -8px rgba(99, 102, 241, 0.9);
}

.sider-brand__meta {
  display: flex;
  flex-direction: column;
  line-height: 1.25;
  overflow: hidden;
}

.sider-brand__meta strong {
  font-size: 14.5px;
  font-weight: 650;
  color: #f8fafc;
  letter-spacing: 0.01em;
}

.sider-nav {
  flex: 1 1 auto;
  /* flex 子项默认 min-height:auto，会被菜单内容顶开；置 0 才能收缩并出现滚动条 */
  min-height: 0;
  overflow-y: auto;
  overscroll-behavior: contain;
  padding: 10px 0;
}

/* 菜单深色定制 */
:deep(.app-menu.ant-menu) {
  background: transparent;
  border-inline-end: none;
  font-size: 13.5px;
}

:deep(.app-menu .ant-menu-item-group-title) {
  padding: 14px 22px 6px;
  font-size: 10.5px;
  font-weight: 600;
  letter-spacing: 0.1em;
  text-transform: uppercase;
  color: #475569;
}

:deep(.app-menu .ant-menu-item) {
  margin: 2px 10px;
  width: calc(100% - 20px);
  height: 38px;
  line-height: 38px;
  border-radius: 8px;
  color: #94a3b8;
  transition: background 0.16s ease, color 0.16s ease;
}

:deep(.app-menu .ant-menu-item .anticon) {
  font-size: 15px;
}

:deep(.app-menu .ant-menu-item:hover) {
  background: rgba(148, 163, 184, 0.12);
  color: #f1f5f9;
}

:deep(.app-menu .ant-menu-item-selected) {
  background: linear-gradient(90deg, rgba(79, 70, 229, 0.95), rgba(99, 102, 241, 0.75));
  color: #fff;
  font-weight: 550;
  box-shadow: 0 8px 18px -12px rgba(79, 70, 229, 1);
}

:deep(.app-menu .ant-menu-item-selected .anticon) {
  color: #e0e7ff;
}

/* ---------------- 顶部栏 ---------------- */
.app-main {
  min-width: 0;
  background: var(--astra-bg);
}

.app-header {
  height: 64px;
  padding: 0 24px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  background: #fff;
  border-bottom: 1px solid var(--astra-border);
  position: sticky;
  top: 0;
  z-index: 20;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.header-collapse {
  width: 34px;
  height: 34px;
  flex: 0 0 34px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: 1px solid var(--astra-border);
  border-radius: 9px;
  background: #fff;
  color: var(--astra-text-secondary);
  font-size: 15px;
  cursor: pointer;
  transition: color 0.18s ease, border-color 0.18s ease, background 0.18s ease;
}

.header-collapse:hover {
  color: var(--astra-primary);
  border-color: #c7cdf0;
  background: var(--astra-primary-soft);
}

.header-heading {
  display: flex;
  flex-direction: column;
  line-height: 1.25;
}

.header-heading__title {
  font-size: 16px;
  font-weight: 650;
  margin: 0;
  color: var(--astra-text);
  letter-spacing: -0.01em;
}

.header-heading__sub {
  font-size: 11.5px;
  color: var(--astra-text-muted);
}

.header-right {
  display: flex;
  align-items: center;
  gap: 10px;
}

.workspace-trigger,
.user-trigger {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  height: 36px;
  padding: 0 10px;
  border: 1px solid var(--astra-border);
  border-radius: 9px;
  background: #fff;
  cursor: pointer;
  color: var(--astra-text-secondary);
  font-size: 13px;
  transition: border-color 0.16s ease, background 0.16s ease;
}

.workspace-trigger:hover,
.user-trigger:hover {
  border-color: #cfd4e6;
  background: #fafbff;
}

.workspace-trigger__dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex: 0 0 8px;
}

.workspace-trigger__name {
  max-width: 160px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 500;
}

.workspace-trigger__caret,
.user-trigger__caret {
  font-size: 10px;
  color: #94a3b8;
}

.header-search {
  width: 232px;
  border-radius: 9px;
  background: #f6f7fb;
  border-color: transparent;
}

.header-search:hover {
  background: #f1f3f9;
  border-color: #e2e6f0;
}

.header-search__icon {
  color: #a3aec4;
}

.header-icon-btn {
  width: 36px;
  height: 36px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: 1px solid var(--astra-border);
  border-radius: 9px;
  background: #fff;
  color: var(--astra-text-secondary);
  font-size: 15px;
  cursor: pointer;
  transition: border-color 0.16s ease, color 0.16s ease;
}

.header-icon-btn:hover {
  border-color: #cfd4e6;
  color: var(--astra-primary);
}

.user-trigger {
  padding-left: 6px;
}

.user-trigger__name {
  font-weight: 500;
  max-width: 120px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.app-content {
  min-height: calc(100vh - 64px);
}

@media (max-width: 1180px) {
  .header-search {
    display: none;
  }
}

@media (max-width: 820px) {
  .workspace-trigger__name,
  .user-trigger__name {
    display: none;
  }

  .app-header {
    padding: 0 14px;
  }
}
</style>
