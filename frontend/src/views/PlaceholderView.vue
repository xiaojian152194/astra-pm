<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeftOutlined, RocketOutlined, ToolOutlined } from '@antdv-next/icons'

const route = useRoute()
const router = useRouter()

const title = computed(() => route.meta.title || '建设中')
const description = computed(
  () => route.meta.description || '这个模块正在建设中，下一期上线。',
)
const highlights = computed(() => route.meta.highlights ?? [])
const projectId = computed(() => (typeof route.params.id === 'string' ? route.params.id : ''))
</script>

<template>
  <div class="page placeholder-page">
    <div class="placeholder surface">
      <div class="placeholder__icon">
        <ToolOutlined />
      </div>

      <div class="placeholder__badge">
        <RocketOutlined /> 建设中
      </div>

      <h1 class="placeholder__title">{{ title }}</h1>
      <p class="placeholder__desc">{{ description }}</p>

      <p v-if="projectId" class="placeholder__project">
        项目 ID：<code>{{ projectId }}</code> · 任务看板与任务详情将在下一期接入
      </p>

      <ul v-if="highlights.length" class="placeholder__list">
        <li v-for="item in highlights" :key="item">{{ item }}</li>
      </ul>

      <div class="placeholder__actions">
        <a-button type="primary" @click="router.push('/dashboard')">
          返回工作台
        </a-button>
        <a-button @click="router.push('/projects')">
          <ArrowLeftOutlined /> 去看项目列表
        </a-button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.placeholder-page {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: calc(100vh - 64px);
}

.placeholder {
  width: 100%;
  max-width: 620px;
  padding: 48px 44px;
  text-align: center;
  border-radius: 16px;
  background-image: radial-gradient(circle at 50% -20%, rgba(79, 70, 229, 0.12), transparent 60%);
}

.placeholder__icon {
  width: 62px;
  height: 62px;
  border-radius: 20px;
  margin: 0 auto 18px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 26px;
  color: #fff;
  background: linear-gradient(135deg, #6366f1, #4f46e5 60%, #4338ca);
  box-shadow: 0 14px 30px -16px rgba(79, 70, 229, 0.9);
}

.placeholder__badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 26px;
  padding: 0 12px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  color: var(--astra-primary);
  background: var(--astra-primary-soft);
  margin-bottom: 14px;
}

.placeholder__title {
  font-size: 26px;
  font-weight: 680;
  letter-spacing: -0.02em;
  margin: 0 0 10px;
  color: var(--astra-text);
}

.placeholder__desc {
  font-size: 14px;
  line-height: 1.8;
  color: var(--astra-text-muted);
  margin: 0 auto;
  max-width: 460px;
}

.placeholder__project {
  margin: 14px 0 0;
  font-size: 12.5px;
  color: var(--astra-text-secondary);
}

.placeholder__project code {
  padding: 2px 6px;
  border-radius: 6px;
  background: #f1f3f9;
  font-family: 'JetBrains Mono', Consolas, monospace;
}

.placeholder__list {
  list-style: none;
  margin: 26px auto;
  padding: 18px 20px;
  max-width: 420px;
  text-align: left;
  border-radius: 12px;
  background: #f8f9fe;
  border: 1px solid var(--astra-border);
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.placeholder__list li {
  position: relative;
  padding-left: 18px;
  font-size: 13px;
  line-height: 1.6;
  color: var(--astra-text-secondary);
}

.placeholder__list li::before {
  content: '';
  position: absolute;
  left: 0;
  top: 7px;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--astra-primary);
  opacity: 0.7;
}

.placeholder__actions {
  display: flex;
  justify-content: center;
  gap: 10px;
  flex-wrap: wrap;
}
</style>
