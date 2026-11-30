<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { message } from '@antdv-next/mobile'
import { useAuthStore } from '@/stores/auth'
import { useWorkspaceStore } from '@/stores/workspace'

const router = useRouter()
const auth = useAuthStore()
const workspace = useWorkspaceStore()

const email = ref('')
const password = ref('')
const submitting = ref(false)

async function submit(): Promise<void> {
  if (!email.value.trim() || !password.value) {
    message.warning('请输入邮箱和密码')
    return
  }
  submitting.value = true
  try {
    await auth.login(email.value, password.value)
    workspace.hydrate(auth.workspaces)
    message.success('欢迎回来')
    await router.replace('/home')
  } catch {
    // 错误已由拦截器提示
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="login">
    <div class="login__brand">
      <div class="login__logo">A</div>
      <h1 class="login__title">Astra PM</h1>
      <p class="login__sub">随身携带的项目工作台</p>
    </div>

    <div class="login__form surface">
      <label class="field">
        <span>邮箱</span>
        <am-input v-model:value="email" placeholder="name@company.com" type="email" clearable />
      </label>
      <label class="field">
        <span>密码</span>
        <am-input v-model:value="password" placeholder="请输入密码" type="password" />
      </label>

      <am-button type="primary" block :loading="submitting" @click="submit">登录</am-button>

      <p class="login__hint">账号由系统管理员开通 · 忘记密码请联系管理员</p>
    </div>
  </div>
</template>

<style scoped>
.login {
  min-height: 100vh;
  padding: calc(56px + var(--safe-top)) 20px 24px;
  background: linear-gradient(160deg, #4f46e5 0%, #4338ca 42%, #0f172a 100%);
  display: flex;
  flex-direction: column;
  gap: 28px;
}

.login__brand {
  color: #fff;
}

.login__logo {
  width: 46px;
  height: 46px;
  border-radius: 14px;
  background: rgba(255, 255, 255, 0.16);
  border: 1px solid rgba(255, 255, 255, 0.24);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 22px;
  font-weight: 700;
  margin-bottom: 16px;
}

.login__title {
  margin: 0 0 6px;
  font-size: 26px;
  font-weight: 700;
}

.login__sub {
  margin: 0;
  font-size: 13px;
  color: rgba(226, 232, 240, 0.8);
}

.login__form {
  padding: 18px 16px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  font-size: 12.5px;
  color: var(--app-text-secondary);
}

.login__hint {
  margin: 2px 0 0;
  font-size: 11.5px;
  color: var(--app-text-muted);
  text-align: center;
}
</style>
