<script setup lang="ts">
import { reactive } from 'vue'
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
} from '@antdv-next/icons'
import { useAuthStore } from '@/stores/auth'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()

const form = reactive({
  email: '',
  password: '',
})

const rules: Record<string, Rule[]> = {
  email: [
    { required: true, message: '请输入邮箱', trigger: 'blur' },
    { type: 'email', message: '邮箱格式不正确', trigger: 'blur' },
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, max: 64, message: '密码长度需在 6-64 位之间', trigger: 'blur' },
  ],
}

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

async function handleSubmit(): Promise<void> {
  try {
    await auth.login({ email: form.email.trim(), password: form.password })
    message.success('欢迎回来')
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
          <h2 class="form-title">登录 Astra PM</h2>
          <p class="form-subtitle">继续推进你的项目，AI 已经在待命。</p>
        </div>

        <a-form
          :model="form"
          :rules="rules"
          layout="vertical"
          required-mark="optional"
          @finish="handleSubmit"
        >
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

          <a-button
            type="primary"
            size="large"
            html-type="submit"
            block
            class="submit-btn"
            :loading="auth.submitting"
          >
            登录
            <ArrowRightOutlined v-if="!auth.submitting" />
          </a-button>
        </a-form>

        <div class="provision-tip">
          <LockOutlined />
          <span>系统不开放自助注册，账号由系统管理员开通；忘记密码请联系管理员重置。</span>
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

.field-icon {
  color: #b3bdd0;
}

.submit-btn {
  height: 44px;
  font-size: 15px;
  margin-top: 6px;
  box-shadow: 0 10px 22px -12px rgba(79, 70, 229, 0.9);
}

.provision-tip {
  margin-top: 26px;
  padding: 11px 14px;
  border-radius: 10px;
  background: #f8f9fe;
  border: 1px dashed #d9dcec;
  display: flex;
  align-items: flex-start;
  gap: 8px;
  font-size: 12.5px;
  line-height: 1.65;
  color: var(--astra-text-muted);
}

.provision-tip :deep(.anticon) {
  margin-top: 3px;
  color: #a5b0c6;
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
