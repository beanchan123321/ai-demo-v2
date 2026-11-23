<!-- 登录页 · 按 Figma 42:2（登录 · 智慧大脑 · 1920）重建；交互规则同步 V1（等保2.0 验证码 / 防重入 / 行内校验） -->
<template>
  <div class="login-page">
    <div class="login-body">
      <section
        class="login-brand"
        aria-labelledby="login-title"
      >
        <header class="brand">
          <img
            class="brand__logo"
            :src="logoUrl"
            alt="企业智能中枢"
          >
        </header>

        <div class="account">
          <div class="welcome">
            <p class="welcome__eyebrow">
              ENTERPRISE INTELLIGENCE HUB
            </p>
            <h1
              id="login-title"
              class="welcome__title"
            >
              企业智能中枢
            </h1>
            <p class="welcome__sub">
              欢迎回来，请登录您的账号
            </p>
          </div>

          <el-form
            v-if="!totpStep"
            ref="formRef"
            class="login-form"
            :model="form"
            :rules="rules"
            label-position="top"
            hide-required-asterisk
            @submit.prevent="submit"
          >
            <el-form-item
              label="用户名"
              prop="username"
            >
              <el-input
                v-model="form.username"
                placeholder="请输入用户名"
                autocomplete="username"
                clearable
                @keyup.enter="submit"
              />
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
                autocomplete="off"
                @keyup.enter="submit"
              />
            </el-form-item>

            <el-form-item
              label="验证码"
              prop="captchaCode"
            >
              <div class="captcha-row">
                <el-input
                  v-model="form.captchaCode"
                  placeholder="请输入验证码"
                  maxlength="4"
                  @keyup.enter="submit"
                />
                <button
                  type="button"
                  class="captcha-box"
                  :title="captchaHint"
                  :aria-label="captchaHint"
                  @click="refreshCaptcha"
                >
                  <img
                    v-if="captchaImage"
                    :src="captchaImage"
                    alt="验证码，点击刷新"
                  >
                  <span v-else>{{ captchaLoading ? '加载中' : '点击刷新' }}</span>
                </button>
              </div>
            </el-form-item>

            <el-button
              class="login-submit"
              type="primary"
              native-type="submit"
              :loading="loading"
            >
              登录
            </el-button>
          </el-form>

          <el-form
            v-else
            class="login-form totp-form"
            @submit.prevent="submitTotp"
          >
            <el-alert
              type="info"
              :closable="false"
              show-icon
              title="请打开验证器 App，输入当前 6 位动态码"
              class="totp-alert"
            />
            <el-form-item label="动态码">
              <el-input
                v-model="totpCode"
                placeholder="6 位动态码"
                maxlength="6"
                @keyup.enter="submitTotp"
              />
            </el-form-item>
            <div class="totp-actions">
              <el-button
                class="login-submit"
                type="primary"
                :loading="loading"
                @click="submitTotp"
              >
                验证
              </el-button>
              <el-button
                link
                @click="backToStepOne"
              >
                返回重新登录
              </el-button>
            </div>
          </el-form>
        </div>

        <footer class="secure">
          <span class="secure__dot" />
          <span>安全认证 · 可信连接 · 智慧协同</span>
        </footer>
      </section>

      <section
        class="visual"
        aria-hidden="true"
      >
        <div class="visual__grid" />
        <div class="visual__claim">
          <span class="ai-badge">AI · 智慧中枢</span>
          <p class="visual__title">
            连接企业数据，驱动智慧决策
          </p>
        </div>
        <div class="visual__stage">
          <span class="orbit" />
          <span class="halo" />
          <img
            class="brain"
            :src="brainUrl"
            alt=""
          >
          <span
            v-for="n in 8"
            :key="n"
            class="particle"
            :class="`particle--${n}`"
          />
        </div>
      </section>
    </div>
  </div>
</template>

<script setup>
import { onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { setAuth } from '@web/shared/src/auth'
import logoUrl from '@web/shared/src/assets/logo.svg'
import brainUrl from '@/assets/login/brain.svg'
import { getCaptcha, getPublicConfig, login, loginTotp } from '@/api/shell'

const router = useRouter()
const route = useRoute()
const formRef = ref(null)
const loading = ref(false)
const copyright = ref('© 2026 ai-demo-v2')

// 演示环境预填（V2 既有行为，便于本地联调）；生产首次进入由浏览器自动填充接管
const form = reactive({
  username: localStorage.getItem('ai-demo-last-user') || 'admin',
  password: 'admin123',
  captchaKey: '',
  captchaCode: ''
})

const rules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { min: 2, max: 50, message: '用户名长度应在 2-50 个字符之间', trigger: 'blur' }
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 8, max: 128, message: '密码长度应在 8-128 个字符之间', trigger: 'blur' }
  ],
  captchaCode: [
    { required: true, message: '请输入验证码', trigger: 'blur' },
    { len: 4, message: '验证码为 4 位字符', trigger: 'blur' }
  ]
}

// ── 图形验证码（等保2.0：一次性、点击刷新） ─────────────
const captchaImage = ref('')
const captchaLoading = ref(false)
const captchaHint = ref('点击刷新验证码')

async function refreshCaptcha() {
  if (captchaLoading.value) return
  captchaLoading.value = true
  try {
    const res = await getCaptcha()
    captchaImage.value = res.data?.image || ''
    form.captchaKey = res.data?.key || ''
    form.captchaCode = ''
    captchaHint.value = '点击刷新验证码'
  } catch {
    // 验证码接口不可用不阻断页面：登录时后端会给出明确错误
    captchaImage.value = ''
    captchaHint.value = '验证码接口暂不可用，点击重试'
  } finally {
    captchaLoading.value = false
  }
}

// ── 双因素第二步（等保三级） ───────────────────────────
const totpStep = ref(false)
const totpCode = ref('')
const preAuthToken = ref('')

async function submit() {
  if (!formRef.value || loading.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) {
    ElMessage.warning('请填写完整的登录信息')
    return
  }
  loading.value = true
  try {
    const res = await login({
      username: form.username.trim(),
      password: form.password,
      captchaKey: form.captchaKey,
      captchaCode: form.captchaCode.trim()
    })
    const data = res.data || {}
    if (data.needTotp) {
      preAuthToken.value = data.preAuthToken
      totpStep.value = true
      totpCode.value = ''
      return
    }
    applyLogin(data)
  } catch {
    // 错误提示由请求层统一弹出；验证码一次性销毁，失败后必须刷新
  } finally {
    loading.value = false
    if (!totpStep.value) refreshCaptcha()
  }
}

async function submitTotp() {
  if (loading.value) return
  if (!/^\d{6}$/.test(totpCode.value)) {
    ElMessage.warning('请输入 6 位动态码')
    return
  }
  loading.value = true
  try {
    const res = await loginTotp({ preAuthToken: preAuthToken.value, code: totpCode.value })
    applyLogin(res.data || {})
  } catch (error) {
    if (String(error?.message || '').includes('过期')) backToStepOne()
  } finally {
    loading.value = false
  }
}

function applyLogin(data) {
  setAuth({ token: data.token, refreshToken: data.refreshToken, user: data.user, permCodes: data.permCodes })
  localStorage.setItem('ai-demo-last-user', form.username.trim())
  ElMessage.success(`欢迎回来，${data.user?.realName || form.username}`)
  router.replace(route.query.redirect || '/home')
}

function backToStepOne() {
  totpStep.value = false
  totpCode.value = ''
  preAuthToken.value = ''
  form.password = ''
  refreshCaptcha()
}

let configTimer = null

onMounted(() => {
  refreshCaptcha()
  // 系统配置只影响页脚版权，慢接口不阻塞首屏
  configTimer = window.setTimeout(async () => {
    try {
      const res = await getPublicConfig()
      copyright.value = res.data?.configs?.['system.copyright'] || copyright.value
    } catch {
      // 配置接口不可用不影响登录
    }
  }, 300)
})

onBeforeUnmount(() => {
  if (configTimer) window.clearTimeout(configTimer)
})
</script>

<style scoped>
/* Figma 42:2：Body p24 gap24；左栏 672/p40；右栏 flex1 圆角 20 底色 #eff6ff */
.login-page {
  min-height: 100vh;
  background: var(--surface-card, #fff);
}

.login-body {
  display: flex;
  gap: 24px;
  align-items: stretch;
  min-height: 100vh;
  padding: 24px;
  box-sizing: border-box;
}

.login-brand {
  display: flex;
  flex: 0 0 672px;
  flex-direction: column;
  justify-content: space-between;
  width: 672px;
  padding: 40px;
  box-sizing: border-box;
}

.brand {
  display: flex;
  align-items: flex-start;
  height: 100px;
}

.brand__logo {
  display: block;
  width: 134px;
  height: 28px;
}

.account {
  display: flex;
  flex-direction: column;
  gap: 32px;
  width: 440px;
  max-width: 100%;
  animation: rise-in 0.5s ease-out both;
}

.welcome {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.welcome__eyebrow {
  margin: 0;
  font-size: 12px;
  line-height: 18px;
  letter-spacing: 0.04em;
  color: var(--brand-600, #1d4ed8);
}

.welcome__title {
  margin: 0;
  font-size: 32px;
  font-weight: 700;
  line-height: 42px;
  color: var(--ink-900, #0f172a);
}

.welcome__sub {
  margin: 0;
  font-size: 14px;
  line-height: 22px;
  color: var(--ink-500, #64748b);
}

.login-form {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.login-form :deep(.el-form-item) {
  display: block;
  margin: 0;
}

.login-form :deep(.el-form-item__label) {
  display: block;
  height: auto;
  padding: 0 0 8px;
  font-size: 14px;
  font-weight: 500;
  line-height: 22px;
  color: var(--ink-700, #334155);
}

.login-form :deep(.el-form-item__content) {
  display: block;
  line-height: normal;
}

.login-form :deep(.el-input__wrapper) {
  height: 52px;
  padding: 0 12px;
  border: 1px solid var(--border-default, #e2e8f0);
  border-radius: 10px;
  box-shadow: none;
}

.login-form :deep(.el-input__wrapper:hover) {
  border-color: #cbd5e1;
}

.login-form :deep(.el-input__wrapper.is-focus) {
  border-color: var(--brand-500, #2563eb);
  box-shadow: 0 0 0 3px rgb(37 99 235 / 12%);
}

.login-form :deep(.el-input__inner) {
  height: 50px;
  font-size: 14px;
  color: var(--ink-900, #0f172a);
}

.login-form :deep(.el-input__inner::placeholder) {
  color: var(--ink-500, #64748b);
}

.login-form :deep(.el-form-item__error) {
  padding-top: 4px;
  font-size: 12px;
  line-height: 18px;
}

.captcha-row {
  display: flex;
  gap: 12px;
  align-items: center;
}

.captcha-row :deep(.el-input) {
  flex: 1 1 auto;
  min-width: 0;
}

.captcha-box {
  display: flex;
  flex: 0 0 126px;
  align-items: center;
  justify-content: center;
  width: 126px;
  height: 52px;
  padding: 0;
  overflow: hidden;
  font-size: 12px;
  color: var(--ink-500, #64748b);
  cursor: pointer;
  background: var(--surface-card, #fff);
  border: 1px solid var(--border-default, #e2e8f0);
  border-radius: 10px;
  transition: border-color 0.2s ease;
}

.captcha-box:hover {
  border-color: #cbd5e1;
}

.captcha-box img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: contain;
}

.login-submit {
  width: 100%;
  height: 52px;
  font-size: 14px;
  font-weight: 500;
  border: 0;
  border-radius: 10px;
  background: var(--brand-500, #2563eb);
  transition: background-color 0.2s ease, transform 0.2s ease, box-shadow 0.2s ease;
}

.login-submit:hover,
.login-submit:focus-visible {
  background: var(--brand-600, #1d4ed8);
  box-shadow: 0 10px 24px -14px rgb(37 99 235 / 90%);
  transform: translateY(-1px);
}

.totp-alert {
  margin-bottom: 4px;
}

.totp-actions {
  display: flex;
  gap: 12px;
  align-items: center;
}

.secure {
  display: flex;
  gap: 8px;
  align-items: center;
  height: 100px;
  font-size: 12px;
  line-height: 18px;
  color: var(--ink-500, #64748b);
}

.secure__dot {
  width: 6px;
  height: 6px;
  background: #16a34a;
  border-radius: 50%;
  box-shadow: 0 0 0 4px rgb(22 163 74 / 12%);
  animation: dot-pulse 2.4s ease-in-out infinite;
}

/* ── 右侧智慧大脑（特效层：网格 / 轨道 / 光晕 / 粒子） ── */
.visual {
  position: relative;
  display: flex;
  flex: 1 1 auto;
  flex-direction: column;
  gap: 4px;
  align-items: center;
  justify-content: center;
  min-width: 0;
  overflow: hidden;
  background: #eff6ff;
  border-radius: 20px;
  isolation: isolate;
}

.visual__grid {
  position: absolute;
  inset: 0;
  z-index: -1;
  background-image:
    repeating-linear-gradient(to right, #dbeafe 0 1px, transparent 1px 64px),
    repeating-linear-gradient(to bottom, #dbeafe 0 1px, transparent 1px 64px);
  opacity: 0.35;
  animation: grid-drift 26s linear infinite;
}

.visual__claim {
  position: relative;
  z-index: 2;
  display: flex;
  flex-direction: column;
  gap: 14px;
  align-items: center;
  animation: rise-in 0.7s ease-out 0.1s both;
}

.ai-badge {
  padding: 6px 12px;
  font-size: 12px;
  line-height: 18px;
  color: #6d28d9;
  background: #f5f3ff;
  border-radius: 20px;
}

.visual__title {
  margin: 0;
  font-size: 32px;
  font-weight: 700;
  line-height: 42px;
  color: var(--ink-900, #0f172a);
}

.visual__stage {
  position: relative;
  width: 720px;
  max-width: 100%;
  height: 640px;
  max-height: 62vh;
  animation: rise-in 0.9s ease-out 0.18s both;
}

.brain {
  position: absolute;
  inset: 0;
  z-index: 2;
  width: 100%;
  height: 100%;
  object-fit: contain;
  animation: brain-float 9s ease-in-out infinite;
}

.orbit {
  position: absolute;
  top: 50%;
  left: 50%;
  z-index: 1;
  width: 78%;
  aspect-ratio: 1;
  background: conic-gradient(from 0deg, rgb(37 99 235 / 0%) 0deg, rgb(37 99 235 / 26%) 70deg, rgb(139 92 246 / 24%) 150deg, rgb(34 211 238 / 22%) 230deg, rgb(37 99 235 / 0%) 330deg);
  border-radius: 50%;
  filter: blur(18px);
  transform: translate(-50%, -50%);
  animation: orbit-spin 22s linear infinite;
}

.halo {
  position: absolute;
  top: 50%;
  left: 50%;
  z-index: 0;
  width: 56%;
  aspect-ratio: 1;
  background: radial-gradient(circle, rgb(37 99 235 / 22%) 0%, rgb(37 99 235 / 6%) 55%, transparent 72%);
  border-radius: 50%;
  transform: translate(-50%, -50%);
  animation: halo-pulse 6s ease-in-out infinite;
}

.particle {
  position: absolute;
  z-index: 3;
  width: 5px;
  height: 5px;
  background: #2563eb;
  border-radius: 50%;
  box-shadow: 0 0 10px 2px rgb(37 99 235 / 45%);
  animation: particle-drift 7s ease-in-out infinite;
}

.particle--1 { top: 18%; left: 26%; animation-delay: 0s; }
.particle--2 { top: 30%; left: 74%; background: #8b5cf6; animation-delay: 0.9s; }
.particle--3 { top: 62%; left: 16%; background: #22d3ee; animation-delay: 1.7s; }
.particle--4 { top: 76%; left: 66%; animation-delay: 2.4s; }
.particle--5 { top: 12%; left: 52%; background: #22d3ee; animation-delay: 3.1s; }
.particle--6 { top: 48%; left: 88%; background: #8b5cf6; animation-delay: 3.8s; }
.particle--7 { top: 86%; left: 38%; animation-delay: 4.5s; }
.particle--8 { top: 42%; left: 8%; animation-delay: 5.2s; }

@keyframes rise-in {
  from { opacity: 0; transform: translateY(14px); }
  to { opacity: 1; transform: none; }
}

@keyframes brain-float {
  0%, 100% { transform: translateY(-6px) scale(1); }
  50% { transform: translateY(8px) scale(1.015); }
}

@keyframes orbit-spin {
  to { transform: translate(-50%, -50%) rotate(360deg); }
}

@keyframes halo-pulse {
  0%, 100% { opacity: 0.55; transform: translate(-50%, -50%) scale(0.94); }
  50% { opacity: 0.9; transform: translate(-50%, -50%) scale(1.06); }
}

@keyframes particle-drift {
  0%, 100% { opacity: 0.35; transform: translate3d(0, 0, 0); }
  50% { opacity: 0.95; transform: translate3d(6px, -12px, 0); }
}

@keyframes grid-drift {
  to { background-position: 64px 64px, 64px 64px; }
}

@keyframes dot-pulse {
  0%, 100% { box-shadow: 0 0 0 4px rgb(22 163 74 / 12%); }
  50% { box-shadow: 0 0 0 7px rgb(22 163 74 / 6%); }
}

/* 1920 以下逐级收窄：右栏是氛围层，允许先让位给表单 */
@media (width <= 1440px) {
  .login-brand {
    flex-basis: 560px;
    width: 560px;
    padding: 32px;
  }

  .visual__stage {
    height: 520px;
  }
}

@media (width <= 1120px) {
  .login-body {
    justify-content: center;
  }

  .login-brand {
    flex: 0 1 560px;
    width: 100%;
    max-width: 560px;
    padding: 24px;
  }

  .visual {
    display: none;
  }
}

@media (width <= 640px) {
  .login-body {
    padding: 20px 16px;
  }

  .login-brand {
    padding: 8px 0;
  }

  .brand {
    height: 64px;
  }

  .welcome__title {
    font-size: 26px;
    line-height: 36px;
  }

  .account {
    gap: 24px;
  }

  .secure {
    height: 64px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .brain,
  .orbit,
  .halo,
  .particle,
  .visual__grid,
  .secure__dot,
  .account,
  .visual__claim,
  .visual__stage {
    animation: none;
  }
}
</style>
