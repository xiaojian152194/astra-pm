<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import * as api from '@/api'
import { useWorkspaceStore } from '@/stores/workspace'
import type { MemberDto } from '@/api'

const router = useRouter()
const workspace = useWorkspaceStore()
const members = ref<MemberDto[]>([])
const loading = ref(true)

const ROLE_LABEL: Record<string, string> = {
  OWNER: '所有者',
  ADMIN: '管理员',
  PM: '项目经理',
  MEMBER: '成员',
  VIEWER: '只读',
}

async function load(): Promise<void> {
  if (!workspace.currentId) {
    loading.value = false
    return
  }
  loading.value = true
  try {
    members.value = await api.listMembers(workspace.currentId)
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="page">
    <header class="bar">
      <button type="button" class="bar__back" @click="router.back()">‹</button>
      <strong>团队</strong>
      <span class="muted">{{ members.length }} 人</span>
    </header>

    <am-spin v-if="loading" />

    <div v-else-if="members.length" class="stack">
      <article v-for="member in members" :key="member.userId" class="member surface">
        <span class="member__avatar" :style="{ background: member.avatarColor || '#4F46E5' }">
          {{ (member.displayName || 'U').slice(0, 1) }}
        </span>
        <div class="member__meta">
          <strong>{{ member.displayName }}</strong>
          <span class="muted">{{ member.title || member.email }}</span>
        </div>
        <span class="member__role">{{ ROLE_LABEL[member.role] ?? member.role }}</span>
      </article>
    </div>

    <am-empty v-else description="没有成员" />
  </div>
</template>

<style scoped>
.bar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}

.bar__back {
  width: 34px;
  height: 34px;
  border-radius: 10px;
  border: 1px solid var(--app-border);
  background: #fff;
  font-size: 20px;
  line-height: 1;
}

.member {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 11px 12px;
}

.member__avatar {
  width: 36px;
  height: 36px;
  border-radius: 12px;
  color: #fff;
  font-size: 14px;
  font-weight: 600;
  display: flex;
  align-items: center;
  justify-content: center;
}

.member__meta {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.member__meta strong {
  font-size: 13.5px;
}

.member__meta span {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.member__role {
  margin-left: auto;
  font-size: 11px;
  color: var(--app-text-muted);
  background: #f1f3f9;
  border-radius: 999px;
  padding: 2px 8px;
}
</style>
