<template>
  <div class="login-page">
    <section class="login-hero aurora-bg">
      <div class="login-hero__top">
        <span class="brand-mark">
          <svg
            viewBox="0 0 32 32"
            aria-hidden="true"
          ><path
            d="M8 23V9h4l4 8 4-8h4v14h-4v-7l-3 6h-2l-3-6v7z"
            fill="currentColor"
          /></svg>
        </span>
        <span>
          <strong>企业智能中枢</strong>
          <small>Enterprise Intelligence Hub</small>
        </span>
      </div>

      <div class="login-hero__copy stagger-in">
        <p class="eyebrow">
          AI-NATIVE · DATA INTELLIGENCE
        </p>
        <h1>让数据、知识与 AI<br>在同一张中枢上协同</h1>
        <p class="lede">
          统一数据治理、数据分析、知识管理、AI 决策、智能监控与自动化执行，
          把分散的业务系统收束为可观测、可决策、可执行的企业智能底座。
        </p>
      </div>

      <div class="login-hero__stats">
        <div
          v-for="item in heroStats"
          :key="item.label"
          class="hero-stat glass-dark"
        >
          <strong>{{ item.value }}</strong>
          <span>{{ item.label }}</span>
        </div>
      </div>

      <div class="login-hero__capabilities">
        <span
          v-for="cap in capabilities"
          :key="cap"
        >{{ cap }}</span>
      </div>
    </section>

    <section class="login-panel">
      <div class="login-card glass">
        <p class="login-card__eyebrow">
          WELCOME BACK
        </p>
        <h2>登录控制台</h2>
        <p class="login-card__sub">
          使用企业账号进入智能中枢工作台
        </p>

        <el-form
          ref="formRef"
          :model="form"
          :rules="rules"
          label-position="top"
          size="large"
          @submit.prevent="submit"
        >
          <el-form-item
            label="账号"
            prop="username"
          >
            <el-input
              v-model="form.username"
              placeholder="请输入用户名"
              autocomplete="username"
            >
              <template #prefix>
                <el-icon><User /></el-icon>
              </template>
            </el-input>
          </el-form-item>
          <el-form-item
            label="密码"
            prop="password"
          >
            <el-input
              v-model="form.password"
              type="password"
              show-password
              placeholder="请输入密码"
              autocomplete="current-password"
              @keyup.enter="submit"
            >
              <template #prefix>
                <el-icon><Lock /></el-icon>
              </template>
            </el-input>
          </el-form-item>

          <div class="login-row">
            <el-checkbox v-model="remember">
              记住账号
            </el-checkbox>
            <span class="login-hint">演示环境：任意账号 / 密码</span>
          </div>

          <el-button
            class="login-submit"
            type="primary"
            :loading="loading"
            native-type="submit"
          >
            进入智能中枢
            <el-icon class="ml6">
              <Right />
            </el-icon>
          </el-button>
        </el-form>

        <div class="login-card__foot">
          <span class="pulse-dot" />
          服务运行正常 · {{ configName }} {{ configVersion }}
        </div>
      </div>
      <p class="login-copyright">
        {{ copyright }}
      </p>
    </section>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Lock, Right, User } from '@element-plus/icons-vue'
import { setAuth } from '@web/shared/src/auth'
import { getPublicConfig, login } from '@/api/shell'

const router = useRouter()
const route = useRoute()
const formRef = ref(null)
const loading = ref(false)
const remember = ref(true)
const configName = ref('企业智能中枢')
const configVersion = ref('v2.0.0')
const copyright = ref('© 2026 ai-demo-v2')

const form = reactive({
  username: localStorage.getItem('ai-demo-last-user') || 'admin',
  password: 'admin123'
})

const rules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}

const heroStats = [
  { value: '6', label: '核心能力域' },
  { value: '99.98%', label: '平台可用性' },
  { value: '1.2w+', label: '知识文档' }
]

const capabilities = ['数据治理', '数据分析', '知识管理', 'AI 决策', '智能监控', '自动化执行']

async function submit() {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  loading.value = true
  try {
    const res = await login({ username: form.username.trim(), password: form.password })
    const data = res.data || {}
    if (data.needTotp) {
      ElMessage.warning('该账号已开启双因素认证，请联系管理员在正式环境完成验证')
      return
    }
    setAuth({ token: data.token, refreshToken: data.refreshToken, user: data.user, permCodes: data.permCodes })
    if (remember.value) localStorage.setItem('ai-demo-last-user', form.username.trim())
    else localStorage.removeItem('ai-demo-last-user')
    ElMessage.success(`欢迎回来，${data.user?.realName || form.username}`)
    router.replace(route.query.redirect || '/home')
  } catch (error) {
    if (!error?.isApiError) ElMessage.error(error?.message || '登录失败')
  } finally {
    loading.value = false
  }
}

onMounted(async () => {
  try {
    const res = await getPublicConfig()
    const configs = res.data?.configs || {}
    configName.value = configs['system.name'] || configName.value
    configVersion.value = configs['system.version'] || configVersion.value
    copyright.value = configs['system.copyright'] || copyright.value
  } catch {
    // 配置接口不可用不阻塞登录
  }
})
</script>

<style scoped>
.login-page {
  display: grid;
  grid-template-columns: minmax(0, 1.15fr) minmax(420px, 0.85fr);
  min-height: 100vh;
  background: #f6f8fc;
}

.login-hero {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  padding: 44px 64px 40px;
  color: #e2e8f0;
  background: linear-gradient(150deg, #0b1a2b 0%, #10263c 45%, #0d1f33 100%);
  overflow: hidden;
}

.login-hero__top {
  display: flex;
  align-items: center;
  gap: 12px;
}

.login-hero__top span:last-child {
  display: flex;
  flex-direction: column;
  line-height: 1.3;
}

.login-hero__top strong {
  font-size: 16px;
  color: #f8fafc;
}

.login-hero__top small {
  font-size: 10px;
  letter-spacing: 0.08em;
  color: rgb(148 163 184 / 80%);
}

.brand-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  border-radius: 13px;
  color: #fff;
  background: linear-gradient(135deg, #3b82f6, #1d4ed8 55%, #6d28d9);
  box-shadow: 0 14px 28px -14px rgb(59 130 246 / 90%);
}

.brand-mark svg {
  width: 26px;
  height: 26px;
}

.login-hero__copy {
  max-width: 620px;
}

.eyebrow {
  margin: 0 0 14px;
  font-size: 11px;
  letter-spacing: 0.22em;
  color: #7dd3fc;
}

.login-hero__copy h1 {
  margin: 0;
  font-size: 44px;
  line-height: 1.28;
  letter-spacing: -0.02em;
  color: #f8fafc;
}

.lede {
  max-width: 540px;
  margin: 20px 0 0;
  font-size: 14px;
  line-height: 1.9;
  color: rgb(203 213 225 / 82%);
}

.login-hero__stats {
  display: flex;
  gap: 14px;
  flex-wrap: wrap;
}

.glass-dark {
  padding: 16px 22px;
  border-radius: 14px;
  background: rgb(255 255 255 / 6%);
  border: 1px solid rgb(255 255 255 / 10%);
  backdrop-filter: blur(10px);
}

.hero-stat strong {
  display: block;
  font-size: 22px;
  color: #f8fafc;
}

.hero-stat span {
  font-size: 11px;
  color: rgb(148 163 184 / 85%);
}

.login-hero__capabilities {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.login-hero__capabilities span {
  padding: 5px 12px;
  border-radius: 999px;
  font-size: 11px;
  color: rgb(191 219 254 / 85%);
  background: rgb(37 99 235 / 16%);
  border: 1px solid rgb(96 165 250 / 18%);
}

.login-panel {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 18px;
  padding: 40px 32px;
  background:
    radial-gradient(circle at 85% 10%, rgb(37 99 235 / 10%), transparent 42%),
    radial-gradient(circle at 10% 90%, rgb(109 40 217 / 8%), transparent 46%),
    #f6f8fc;
}

.login-card {
  width: min(420px, 100%);
  padding: 36px 36px 28px;
  border-radius: 20px;
  box-shadow: 0 30px 70px -50px rgb(15 23 42 / 45%), 0 1px 0 rgb(255 255 255 / 80%) inset;
}

.login-card__eyebrow {
  margin: 0 0 6px;
  font-size: 10px;
  letter-spacing: 0.2em;
  color: var(--brand-600);
}

.login-card h2 {
  margin: 0;
  font-size: 26px;
  color: var(--ink-900);
}

.login-card__sub {
  margin: 6px 0 24px;
  font-size: 13px;
  color: var(--ink-500);
}

.login-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: -4px 0 20px;
}

.login-hint {
  font-size: 11px;
  color: var(--ink-400);
}

.login-submit {
  width: 100%;
  height: 44px;
  font-size: 14px;
}

.ml6 {
  margin-left: 6px;
}

.login-card__foot {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  margin-top: 22px;
  font-size: 11px;
  color: var(--ink-400);
}

.login-copyright {
  font-size: 11px;
  color: var(--ink-400);
}

@media (width <= 980px) {
  .login-page {
    grid-template-columns: 1fr;
  }

  .login-hero {
    display: none;
  }
}
</style>
