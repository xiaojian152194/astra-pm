<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message, type Rule } from 'antdv-next'
import {
  ArrowRightOutlined,
  BookOutlined,
  LockOutlined,
  MailOutlined,
  ProjectOutlined,
  RocketOutlined,
  ThunderboltOutlined,
  UserOutlined,
} from '@antdv-next/icons'
import { useAuthStore } from '@/stores/auth'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()

type Mode = 'login' | 'register'
const mode = ref<Mode>('login')
const activeTab = computed<Mode>(() => mode.value)

const form = reactive({
  email: '',
  password: '',
  displayName: '',
  workspaceName: '',
})

const rules = computed<Record<string, Rule[]>>(() => ({
  email: [
    { required: true, message: '请输入邮箱', trigger: 'blur' },
    { type: 'email', message: '邮箱格式不正确', trigger: 'blur' },
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, max: 64, message: '密码长度需在 6-64 位之间', trigger: 'blur' },
  ],
  displayName:
    mode.value === 'register'
      ? [
          { required: true, message: '请输入昵称', trigger: 'blur' },
          { max: 60, message: '昵称过长', trigger: 'blur' },
        ]
      : [],
}))

const highlights = [
  {
    icon: ThunderboltOutlined,
    title: 'AI 原生协作',
    desc: '一句话拆解需求、自动生成任务与排期',
  },
  {
    icon: ProjectOutlined,
    title: '一条链路管到底',
    desc: '项目 · 看板 · 甘特 · 工时，全局进度一目了然',
  },
  {
    icon: BookOutlined,
    title: '知识随项目流动',
    desc: '文档沉淀进知识库，让 AI 读懂你的项目上下文',
  },
]

const submitText = computed(() => (mode.value === 'login' ? '登录' : '创建账号'))
const switchHint = computed(() =>
  mode.value === 'login' ? '还没有账号？立即注册' : '已有账号？返回登录',
)

function switchMode(next?: Mode): void {
  mode.value = next ?? (mode.value === 'login' ? 'register' : 'login')
}

function fillDemo(): void {
  mode.value = 'login'
  form.email = 'admin@astra.dev'
  form.password = 'admin123'
}

async function handleSubmit(): Promise<void> {
  try {
    if (mode.value === 'login') {
      await auth.login({ email: form.email.trim(), password: form.password })
      message.success('欢迎回来')
    } else {
      await auth.register({
        email: form.email.trim(),
        password: form.password,
        displayName: form.displayName.trim(),
        workspaceName: form.workspaceName.trim() || undefined,
      })
      message.success('账号创建成功，已为你登录')
    }
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/dashboard'
    await router.replace(redirect)
  } catch {
    // 错误提示已由 axios 拦截器统一处理
  }
}
</script>

<template>
  <div class="login-page">
    <!-- 左侧品牌区 -->
    <section class="brand-panel">
      <div class="brand-glow brand-glow--one"></div>
      <div class="brand-glow brand-glow--two"></div>

      <header class="brand-logo">
        <span class="brand-logo__mark">
          <RocketOutlined />
        </span>
        <span class="brand-logo__text">Astra PM</span>
      </header>

      <div class="brand-main">
        <h1 class="brand-slogan">让项目管理<br />长出大脑</h1>
        <p class="brand-desc">
          AI 原生项目管理系统：需求进来，任务出去。项目、任务、知识库在同一张网上长成。
        </p>

        <ul class="brand-points">
          <li v-for="point in highlights" :key="point.title" class="brand-point">
            <span class="brand-point__icon">
              <component :is="point.icon" />
            </span>
            <span>
              <strong>{{ point.title }}</strong>
              <em>{{ point.desc }}</em>
            </span>
          </li>
        </ul>
      </div>

      <footer class="brand-footer">
        <span>© {{ new Date().getFullYear() }} Astra PM</span>
        <span class="brand-footer__dot">·</span>
        <span>为真实团队而生的项目操作系统</span>
      </footer>
    </section>

    <!-- 右侧表单 -->
    <section class="form-panel">
      <div class="form-card">
        <div class="form-head">
          <h2 class="form-title">{{ mode === 'login' ? '登录 Astra PM' : '创建你的账号' }}</h2>
          <p class="form-subtitle">
            {{
              mode === 'login'
                ? '继续推进你的项目，AI 已经在待命。'
                : '30 秒完成注册，自动创建一个属于你的工作区。'
            }}
          </p>
        </div>

        <div class="mode-switch" role="tablist">
          <button
            type="button"
            class="mode-switch__item"
            :class="{ 'mode-switch__item--active': activeTab === 'login' }"
            @click="switchMode('login')"
          >
            登录
          </button>
          <button
            type="button"
            class="mode-switch__item"
            :class="{ 'mode-switch__item--active': activeTab === 'register' }"
            @click="switchMode('register')"
          >
            注册
          </button>
        </div>

        <a-form
          :model="form"
          :rules="rules"
          layout="vertical"
          required-mark="optional"
          @finish="handleSubmit"
        >
          <a-form-item v-if="mode === 'register'" label="昵称" name="displayName">
            <a-input v-model:value="form.displayName" size="large" placeholder="你希望大家怎么称呼你">
              <template #prefix><UserOutlined class="field-icon" /></template>
            </a-input>
          </a-form-item>

          <a-form-item label="邮箱" name="email">
            <a-input
              v-model:value="form.email"
              size="large"
              placeholder="you@company.com"
              autocomplete="username"
            >
              <template #prefix><MailOutlined class="field-icon" /></template>
            </a-input>
          </a-form-item>

          <a-form-item label="密码" name="password">
            <a-input-password
              v-model:value="form.password"
              size="large"
              placeholder="至少 6 位"
              autocomplete="current-password"
            >
              <template #prefix><LockOutlined class="field-icon" /></template>
            </a-input-password>
          </a-form-item>

          <a-form-item
            v-if="mode === 'register'"
            label="工作区名称"
            name="workspaceName"
            extra="留空则自动创建「我的工作区」"
          >
            <a-input v-model:value="form.workspaceName" size="large" placeholder="例如：星图研发中心">
              <template #prefix><ProjectOutlined class="field-icon" /></template>
            </a-input>
          </a-form-item>

          <a-button
            type="primary"
            size="large"
            html-type="submit"
            block
            class="submit-btn"
            :loading="auth.submitting"
          >
            {{ submitText }}
            <ArrowRightOutlined v-if="!auth.submitting" />
          </a-button>
        </a-form>

        <button type="button" class="switch-link" @click="switchMode()">
          {{ switchHint }}
        </button>

        <div class="demo-card">
          <div>
            <span class="demo-card__label">演示账号</span>
            <code>admin@astra.dev / admin123</code>
          </div>
          <a-button size="small" type="link" @click="fillDemo">一键填充</a-button>
        </div>
      </div>
    </section>
  </div>
</template>

<style scoped>
.login-page {
  min-height: 100vh;
  display: grid;
  grid-template-columns: minmax(0, 1.05fr) minmax(0, 0.95fr);
  background: var(--astra-bg);
}

/* ---------------- 左侧品牌区 ---------------- */
.brand-panel {
  position: relative;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  padding: 40px 56px;
  color: #e2e8f0;
  background: linear-gradient(145deg, #4f46e5 0%, #4338ca 34%, #1e1b4b 68%, #0f172a 100%);
}

.brand-glow {
  position: absolute;
  border-radius: 50%;
  filter: blur(8px);
  pointer-events: none;
}

.brand-glow--one {
  width: 420px;
  height: 420px;
  right: -120px;
  top: -140px;
  background: radial-gradient(circle, rgba(129, 140, 248, 0.55), transparent 68%);
}

.brand-glow--two {
  width: 360px;
  height: 360px;
  left: -100px;
  bottom: -120px;
  background: radial-gradient(circle, rgba(56, 189, 248, 0.28), transparent 70%);
}

.brand-logo {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 17px;
  font-weight: 650;
  letter-spacing: 0.01em;
  position: relative;
  z-index: 1;
}

.brand-logo__mark {
  width: 34px;
  height: 34px;
  border-radius: 10px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: rgba(255, 255, 255, 0.16);
  border: 1px solid rgba(255, 255, 255, 0.22);
  font-size: 17px;
}

.brand-main {
  flex: 1;
  display: flex;
  flex-direction: column;
  justify-content: center;
  max-width: 520px;
  position: relative;
  z-index: 1;
}

.brand-slogan {
  font-size: 46px;
  line-height: 1.18;
  font-weight: 700;
  letter-spacing: -0.02em;
  margin: 0 0 18px;
  color: #fff;
}

.brand-desc {
  font-size: 15px;
  line-height: 1.8;
  color: rgba(226, 232, 240, 0.78);
  margin: 0 0 34px;
  max-width: 440px;
}

.brand-points {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.brand-point {
  display: flex;
  align-items: flex-start;
  gap: 14px;
}

.brand-point__icon {
  width: 38px;
  height: 38px;
  flex: 0 0 38px;
  border-radius: 11px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
  color: #c7d2fe;
  background: rgba(255, 255, 255, 0.1);
  border: 1px solid rgba(255, 255, 255, 0.14);
}

.brand-point strong {
  display: block;
  font-size: 14.5px;
  font-weight: 600;
  color: #f8fafc;
  margin-bottom: 3px;
}

.brand-point em {
  display: block;
  font-style: normal;
  font-size: 13px;
  line-height: 1.6;
  color: rgba(203, 213, 225, 0.72);
}

.brand-footer {
  position: relative;
  z-index: 1;
  font-size: 12px;
  color: rgba(148, 163, 184, 0.75);
  display: flex;
  gap: 6px;
}

.brand-footer__dot {
  opacity: 0.6;
}

/* ---------------- 右侧表单 ---------------- */
.form-panel {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 48px 32px;
  background: #fff;
}

.form-card {
  width: 100%;
  max-width: 400px;
  animation: rise 0.35s ease both;
}

@keyframes rise {
  from {
    opacity: 0;
    transform: translateY(10px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

.form-head {
  margin-bottom: 24px;
}

.form-title {
  font-size: 26px;
  font-weight: 680;
  letter-spacing: -0.02em;
  margin: 0 0 8px;
  color: var(--astra-text);
}

.form-subtitle {
  margin: 0;
  font-size: 13.5px;
  line-height: 1.7;
  color: var(--astra-text-muted);
}

.mode-switch {
  display: inline-flex;
  padding: 4px;
  gap: 2px;
  border-radius: 10px;
  background: #f1f3f9;
  margin-bottom: 22px;
}

.mode-switch__item {
  border: none;
  background: transparent;
  cursor: pointer;
  padding: 7px 22px;
  border-radius: 8px;
  font-size: 13.5px;
  font-weight: 550;
  color: var(--astra-text-secondary);
  transition: all 0.18s ease;
}

.mode-switch__item:hover {
  color: var(--astra-text);
}

.mode-switch__item--active {
  background: #fff;
  color: var(--astra-primary);
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.12);
}

.field-icon {
  color: #b3bdd0;
}

.submit-btn {
  height: 44px;
  font-size: 15px;
  margin-top: 6px;
  box-shadow: 0 10px 22px -12px rgba(79, 70, 229, 0.9);
}

.switch-link {
  display: block;
  margin: 16px auto 0;
  border: none;
  background: none;
  cursor: pointer;
  color: var(--astra-primary);
  font-size: 13px;
  font-weight: 550;
  padding: 4px;
}

.switch-link:hover {
  text-decoration: underline;
}

.demo-card {
  margin-top: 28px;
  padding: 12px 14px;
  border-radius: 12px;
  border: 1px dashed #d9dcec;
  background: #f8f9fe;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.demo-card__label {
  display: block;
  font-size: 12px;
  color: var(--astra-text-muted);
  margin-bottom: 2px;
}

.demo-card code {
  font-size: 12.5px;
  color: var(--astra-text-secondary);
  font-family: 'JetBrains Mono', 'SFMono-Regular', Consolas, monospace;
}

:deep(.ant-form-item) {
  margin-bottom: 18px;
}

:deep(.ant-form-item-label > label) {
  font-size: 13px;
  font-weight: 550;
  color: var(--astra-text-secondary);
}

:deep(.ant-form-item-extra) {
  font-size: 12px;
  margin-top: 4px;
  color: var(--astra-text-muted);
}

/* ---------------- 响应式 ---------------- */
@media (max-width: 1024px) {
  .login-page {
    grid-template-columns: minmax(0, 1fr);
  }

  .brand-panel {
    padding: 32px;
    min-height: 320px;
  }

  .brand-main {
    padding: 28px 0 12px;
  }

  .brand-slogan {
    font-size: 32px;
  }

  .brand-points {
    display: none;
  }

  .brand-footer {
    display: none;
  }

  .form-panel {
    padding: 32px 24px 48px;
  }
}
</style>
