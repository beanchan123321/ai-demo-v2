<!-- 登录页 · 严格对照 Figma 42:2（登录 · 智慧大脑 · 1920）
     右侧为 Figma 导出的分层 SVG 资产（轨道环 / 大脑核心 / 左右褶皱 / 神经网格 / 节点辉光 / 粒子）
     等保2.0 一次性验证码、防重入、行内校验、TOTP 第二步；permCodes 并入 userInfo，保证全站按钮/路由权限读取不变 -->
<template>
  <div
    class="login-page"
    :style="pageVars"
  >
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
              :class="{ 'is-submitting': loading }"
              type="primary"
              native-type="submit"
              :aria-busy="loading"
            >
              <span
                v-if="loading"
                class="login-submit__busy"
              >
                <span
                  class="login-submit__spinner"
                  aria-hidden="true"
                />
                登录中…
              </span>
              <span v-else>登录</span>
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
                :class="{ 'is-submitting': loading }"
                type="primary"
                :aria-busy="loading"
                @click="submitTotp"
              >
                <span
                  v-if="loading"
                  class="login-submit__busy"
                >
                  <span
                    class="login-submit__spinner"
                    aria-hidden="true"
                  />
                  验证中…
                </span>
                <span v-else>验证</span>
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
          <img
            class="secure__dot"
            :src="dotSecure"
            alt=""
          >
          <span>安全认证 · 可信连接 · 智慧协同</span>
        </footer>
      </section>

      <section
        ref="visualRef"
        class="visual"
        aria-hidden="true"
      >
        <div class="visual__grid" />
        <div class="visual__aura visual__aura--blue" />
        <div class="visual__aura visual__aura--violet" />

        <div class="visual__content">
          <div class="visual__claim">
            <span class="ai-badge">AI · 智慧中枢</span>
            <p class="visual__title">
              连接企业数据，驱动智慧决策
            </p>
          </div>

          <div class="visual__stage-wrap">
            <div class="visual__stage">
              <img
                class="layer layer--orbital"
                :src="orbitalRings"
                alt=""
              >
              <img
                class="layer layer--core"
                :src="brainCore"
                alt=""
              >
              <img
                class="layer layer--folds-left"
                :src="leftFolds"
                alt=""
              >
              <img
                class="layer layer--folds-right"
                :src="rightFolds"
                alt=""
              >
              <img
                class="layer layer--lattice"
                :src="neuralLattice"
                alt=""
              >

              <div class="signal-nodes">
                <img
                  class="layer layer--glows"
                  :src="nodeGlows"
                  alt=""
                >
                <img
                  class="layer layer--junctions"
                  :src="cyanJunctions"
                  alt=""
                >
                <img
                  class="layer layer--fine"
                  :src="fineJunctions"
                  alt=""
                >
              </div>

              <div class="particles">
                <img
                  v-for="particle in particles"
                  :key="particle.name"
                  class="particle"
                  :src="particle.src"
                  :style="particle.style"
                  alt=""
                >
              </div>
            </div>
          </div>

          <ul class="visual__legend">
            <li
              v-for="item in capabilities"
              :key="item"
              class="legend__item"
            >
              <img
                class="legend__dot"
                :src="dotLegend"
                alt=""
              >
              <span>{{ item }}</span>
            </li>
          </ul>
        </div>
      </section>
    </div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { notifySuccess, notifyWarning } from '@web/shared/utils/notify'
import { useUserStore } from '@web/shared/src/store/user'
import { setToken, setUserInfo, getUserInfo, setMustChangePwd } from '@web/shared/src/utils/authStorage'
import { getCaptcha, login, loginTotp } from '@web/shared/src/api/user'
import { getPublicConfig } from '@web/shared/src/api/systemConfig'

// Figma 42:2 导出的分层素材（原样使用，禁止手绘替代）
import orbitalRings from '../assets/login/brain/orbital-rings.svg'
import brainCore from '../assets/login/brain/brain-core.svg'
import leftFolds from '../assets/login/brain/left-folds.svg'
import rightFolds from '../assets/login/brain/right-folds.svg'
import neuralLattice from '../assets/login/brain/neural-lattice.svg'
import nodeGlows from '../assets/login/brain/node-glows.svg'
import cyanJunctions from '../assets/login/brain/cyan-junctions.svg'
import fineJunctions from '../assets/login/brain/fine-junctions.svg'
import dotSecure from '../assets/login/brain/dot-secure.svg'
import dotLegend from '../assets/login/brain/dot-legend.svg'
import particle01 from '../assets/login/brain/particle-01.svg'
import particle02 from '../assets/login/brain/particle-02.svg'
import particle03 from '../assets/login/brain/particle-03.svg'
import particle04 from '../assets/login/brain/particle-04.svg'
import particle05 from '../assets/login/brain/particle-05.svg'
import particle06 from '../assets/login/brain/particle-06.svg'
import particle07 from '../assets/login/brain/particle-07.svg'
import particle08 from '../assets/login/brain/particle-08.svg'
import particle09 from '../assets/login/brain/particle-09.svg'
import particle10 from '../assets/login/brain/particle-10.svg'
import particle11 from '../assets/login/brain/particle-11.svg'
import particle12 from '../assets/login/brain/particle-12.svg'
// 品牌标识沿用 V2 交付资产
import logoUrl from '../assets/login/logo.svg'

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()
const formRef = ref(null)
const loading = ref(false)
const copyright = ref('© 2026 ai-demo-v2')

// ── 右栏等比缩放：以 Figma 42:2 的 1920×1080 为基准，右栏 1176×1032 随视口连续缩放 ──
const DESIGN_VISUAL_W = 1176
const DESIGN_VISUAL_H = 1032
const visualRef = ref(null)
const stageScale = ref(1)
const claimScale = ref(1)
const uiScale = ref(1)
let visualObserver = null

const pageVars = computed(() => ({
  '--ui-scale': uiScale.value,
  '--stage-scale': stageScale.value,
  '--claim-scale': claimScale.value
}))

function syncUiScale() {
  // 以 1920×1080 为设计基准，左栏框体、间距与文字整体同比缩放；下限保证可读性，上限避免超大屏失控
  const ratio = Math.min(window.innerWidth / 1920, window.innerHeight / 1080)
  // 1440 整体偏小：≤1440 整页上调一档（标题 32→28），线性收敛，1920 起回到 Figma 原值
  const bump = Math.min(0.125, Math.max(0, (1920 - window.innerWidth) / 3840))
  uiScale.value = +Math.min(1.35, Math.max(0.72, ratio) + bump).toFixed(4)
}

function syncVisualScale() {
  const el = visualRef.value
  syncUiScale()
  if (!el) return
  const w = el.clientWidth
  const h = el.clientHeight
  if (!w || !h) return
  const ratio = Math.min(w / DESIGN_VISUAL_W, h / DESIGN_VISUAL_H)
  stageScale.value = +Math.min(1.6, Math.max(0.4, ratio)).toFixed(4)
  // 文案随舞台等比，但收敛上下限，避免小屏字号不可读、大屏字号失控
  claimScale.value = +Math.min(1.3, Math.max(0.88, ratio)).toFixed(4)
}

// 悬浮粒子：位置/缩放严格取 Figma 42:2 内层 inset，错峰漂浮
const particles = [
  { name: 'p01', src: particle01, style: { inset: 'calc(54.53% + 20.29px) calc(85.69% + 58.47px) calc(42.03% - 27.45px) calc(11.25% - 63.28px)', animationDelay: '0s' } },
  { name: 'p02', src: particle02, style: { inset: 'calc(55.81% + 22.96px) calc(86.83% + 60.26px) calc(43.31% - 24.78px) calc(12.39% - 61.49px)', animationDelay: '-1.4s', transform: 'scale(1.14)' } },
  { name: 'p03', src: particle03, style: { inset: 'calc(38.08% - 13.98px) calc(13.57% - 55.13px) calc(61.2% + 12.49px) calc(85.79% + 54.12px)', animationDelay: '-2.6s' } },
  { name: 'p04', src: particle04, style: { inset: 'calc(27.19% - 36.67px) calc(19.86% - 45.22px) calc(72.19% + 35.37px) calc(79.58% + 44.34px)', animationDelay: '-3.8s' } },
  { name: 'p05', src: particle05, style: { inset: 'calc(24% - 43.31px) calc(78.97% + 47.88px) calc(74.94% + 41.09px) calc(20.08% - 49.37px)', animationDelay: '-0.8s', transform: 'scale(1.13)' } },
  { name: 'p06', src: particle06, style: { inset: 'calc(74.69% + 62.27px) calc(21.81% - 42.16px) calc(24.37% - 64.23px) calc(77.36% + 40.84px)', animationDelay: '-2s', transform: 'scale(1.15)' } },
  { name: 'p07', src: particle07, style: { inset: 'calc(77.23% + 67.58px) calc(72.13% + 37.1px) calc(22.23% - 68.69px) calc(27.4% - 37.84px)', animationDelay: '-3.2s' } },
  { name: 'p08', src: particle08, style: { inset: 'calc(81.41% + 76.27px) calc(37.5% - 17.44px) calc(17.97% - 77.57px) calc(61.94% + 16.56px)', animationDelay: '-4.4s' } },
  { name: 'p09', src: particle09, style: { inset: 'calc(14.58% - 62.93px) calc(57.68% + 14.35px) calc(84.89% + 61.83px) calc(41.85% - 15.09px)', animationDelay: '-5.6s' } },
  { name: 'p10', src: particle10, style: { inset: 'calc(52.73% + 16.55px) calc(10.63% - 59.77px) calc(46.8% - 17.52px) calc(88.96% + 59.11px)', animationDelay: '-1.8s' } },
  { name: 'p11', src: particle11, style: { inset: 'calc(33.44% - 23.65px) calc(84.72% + 56.94px) calc(65.31% + 21.05px) calc(14.17% - 58.69px)', animationDelay: '-3s', transform: 'scale(1.12)' } },
  { name: 'p12', src: particle12, style: { inset: 'calc(64.14% + 40.3px) calc(14.86% - 53.09px) calc(34.77% - 42.58px) calc(84.17% + 51.56px)', animationDelay: '-4.8s', transform: 'scale(1.14)' } }
]

const capabilities = ['多源感知', '智能分析', '协同决策']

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
  // 防重复点击：loading 同步置位，校验期间与请求期间的二次点击都会被忽略
  if (!formRef.value || loading.value) return
  loading.value = true
  let attempted = false
  let succeeded = false
  try {
    const valid = await formRef.value.validate().catch(() => false)
    if (!valid) {
      notifyWarning('请填写完整的登录信息')
      return
    }
    attempted = true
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
    succeeded = true
    await applyLogin(data)
  } catch {
    // 错误提示由请求层统一弹出；验证码一次性销毁，失败后必须刷新
  } finally {
    loading.value = false
    if (attempted && !totpStep.value && !succeeded) refreshCaptcha()
  }
}

async function submitTotp() {
  if (loading.value) return
  if (!/^\d{6}$/.test(totpCode.value)) {
    notifyWarning('请输入 6 位动态码')
    return
  }
  loading.value = true
  try {
    const res = await loginTotp({ preAuthToken: preAuthToken.value, code: totpCode.value })
    await applyLogin(res.data || {})
  } catch (error) {
    if (String(error?.message || '').includes('过期')) backToStepOne()
  } finally {
    loading.value = false
  }
}

/**
 * 登录落地：token / userInfo 走 authStorage 唯一入口并同步 Pinia userStore；
 * LoginVO 的 permCodes 单独下发，并入 userInfo 保证 hasPermission 可读。
 */
function applyLogin(data) {
  setToken(data.token)
  const storedUser = getUserInfo()
  // V2 /admin/user/login 的 LoginVO 把 permCodes/apiPaths/menuPaths 放在 user 里
  // (/auth/* Map 形状响应则放顶层);双形状兜底,保证路由守卫 hasPermission 可读
  const user = {
    ...(storedUser || {}),
    ...(data.user || {}),
    permCodes: data.user?.permCodes ?? data.permCodes ?? storedUser?.permCodes ?? [],
    apiPaths: data.user?.apiPaths ?? data.apiPaths ?? storedUser?.apiPaths ?? [],
    menuPaths: data.user?.menuPaths ?? data.menuPaths ?? storedUser?.menuPaths ?? []
  }
  setUserInfo(user)
  setMustChangePwd(!!data.mustChangePwd)
  // 立即同步 Pinia store，避免软跳转首页后顶栏仍读取到未初始化的空 userInfo（显示 ? / 未知）
  userStore.initUserInfo()
  localStorage.setItem('ai-demo-last-user', form.username.trim())
  notifySuccess(`欢迎回来，${user.realName || form.username}`)
  // 回首页落在 dashboard（强制改密用户落改密页）
  return router.replace(data.mustChangePwd ? '/change-password' : (route.query.redirect || '/dashboard'))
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
  syncVisualScale()
  if (typeof ResizeObserver !== 'undefined' && visualRef.value) {
    visualObserver = new ResizeObserver(syncVisualScale)
    visualObserver.observe(visualRef.value)
  } else {
    window.addEventListener('resize', syncVisualScale)
  }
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
  if (visualObserver) {
    visualObserver.disconnect()
    visualObserver = null
  } else {
    window.removeEventListener('resize', syncVisualScale)
  }
})
</script>

<style scoped>
/* Figma 42:2：Body p24 gap24；左栏 672/p40 内容居中；右栏 flex1 圆角 20 底色 var(--ai-login-brand-soft)
   自适应：1181 起双栏（560 → 600 → 640 → 672），1920 基准，2560 放大舞台；1180 以下单栏 */
.login-page {
  --ui-scale: 1;
  --stage-scale: 0.74;
  min-height: 100vh;
  min-height: 100dvh;
  background: var(--ai-login-surface);
  overflow-x: hidden;
}

.login-body {
  display: flex;
  gap: calc(24px * var(--ui-scale));
  align-items: stretch;
  width: 100%;
  max-width: 2560px;
  min-height: 100vh;
  min-height: 100dvh;
  padding: calc(24px * var(--ui-scale));
  margin: 0 auto;
  box-sizing: border-box;
}

.login-brand {
  display: flex;
  flex: 0 0 clamp(520px, 35vw, 907px);
  flex-direction: column;
  align-items: center;
  justify-content: space-between;
  width: clamp(520px, 35vw, 907px);
  padding: calc(32px * var(--ui-scale));
  box-sizing: border-box;
}

.brand {
  display: flex;
  align-items: flex-start;
  justify-content: center;
  width: 100%;
  height: calc(100px * var(--ui-scale));
}

.brand__logo {
  display: block;
  width: auto;
  height: calc(32px * var(--ui-scale));
}

.account {
  display: flex;
  flex-direction: column;
  gap: calc(32px * var(--ui-scale));
  width: min(calc(440px * var(--ui-scale)), 100%);
  animation: rise-in 0.5s ease-out both;
}

.welcome {
  display: flex;
  flex-direction: column;
  gap: calc(12px * var(--ui-scale));
  /* 标题组左对齐，与表单字段同一条左基线，各分辨率下保持一致 */
  align-items: flex-start;
  text-align: left;
}

.welcome__eyebrow {
  margin: 0;
  font-size: calc(12px * var(--ui-scale));
  line-height: calc(18px * var(--ui-scale));
  letter-spacing: 0.04em;
  color: var(--ai-login-brand-strong);
}

.welcome__title {
  margin: 0;
  font-size: calc(32px * var(--ui-scale));
  font-weight: 700;
  line-height: calc(42px * var(--ui-scale));
  color: var(--ai-login-ink-strong);
}

.welcome__sub {
  margin: 0;
  font-size: calc(14px * var(--ui-scale));
  line-height: calc(22px * var(--ui-scale));
  color: var(--ai-login-ink-muted);
}

.login-form {
  display: flex;
  flex-direction: column;
  gap: calc(20px * var(--ui-scale));
  animation: step-in 0.24s ease-out both;
}

/* 密码 / 动态码两步切换时表单淡入下滑，避免生硬跳变 */
@keyframes step-in {
  from {
    opacity: 0;
    transform: translateY(6px);
  }

  to {
    opacity: 1;
    transform: none;
  }
}

.login-form :deep(.el-form-item) {
  display: block;
  margin: 0;
}

.login-form :deep(.el-form-item__label) {
  display: block;
  height: auto;
  padding: 0 0 calc(8px * var(--ui-scale));
  font-size: max(13px, calc(14px * var(--ui-scale)));
  font-weight: 500;
  line-height: calc(22px * var(--ui-scale));
  color: var(--ai-login-ink);
}

.login-form :deep(.el-form-item__content) {
  display: block;
  line-height: normal;
}

.login-form :deep(.el-input__wrapper) {
  height: calc(52px * var(--ui-scale));
  padding: 0 calc(12px * var(--ui-scale));
  border: 1px solid var(--ai-login-border);
  border-radius: calc(10px * var(--ui-scale));
  box-shadow: none;
  transition: border-color 0.18s ease, box-shadow 0.18s ease;
}

.login-form :deep(.el-input__wrapper:hover) {
  border-color: var(--ai-login-border-strong);
  box-shadow: none;
}

.login-form :deep(.el-input__wrapper.is-focus) {
  border-color: var(--ai-login-brand);
  box-shadow: 0 0 0 3px color-mix(in srgb, var(--ai-login-brand) 12%, transparent);
}

.login-form :deep(.el-input__inner) {
  height: calc(50px * var(--ui-scale));
  font-size: max(13px, calc(14px * var(--ui-scale)));
  color: var(--ai-login-ink-strong);
  outline: none;
  box-shadow: none;
}

.login-form :deep(.el-input__inner::placeholder) {
  color: var(--ai-login-ink-muted);
}

.login-form :deep(.el-form-item__error) {
  /* 在文档流内平滑展开/收起：不留空位，也不会生硬撑开布局 */
  position: static;
  overflow: hidden;
  padding-top: calc(4px * var(--ui-scale));
  font-size: max(12px, calc(12px * var(--ui-scale)));
  line-height: calc(18px * var(--ui-scale));
  white-space: nowrap;
  text-overflow: ellipsis;
}

.login-form :deep(.el-zoom-in-top-enter-active),
.login-form :deep(.el-zoom-in-top-leave-active) {
  transform-origin: center top;
  transition: max-height 0.24s ease, padding-top 0.24s ease, opacity 0.2s ease, transform 0.24s ease;
}

.login-form :deep(.el-zoom-in-top-enter-from),
.login-form :deep(.el-zoom-in-top-leave-to) {
  opacity: 0;
  max-height: 0;
  padding-top: 0;
  transform: translateY(-4px);
}

.login-form :deep(.el-zoom-in-top-enter-to),
.login-form :deep(.el-zoom-in-top-leave-from) {
  opacity: 1;
  max-height: calc(60px * var(--ui-scale));
  padding-top: calc(4px * var(--ui-scale));
  transform: none;
}

.captcha-row {
  display: flex;
  gap: calc(12px * var(--ui-scale));
  align-items: center;
}

.captcha-row :deep(.el-input) {
  flex: 1 1 auto;
  min-width: 0;
}

.captcha-box {
  display: flex;
  flex: 0 0 calc(126px * var(--ui-scale));
  align-items: center;
  justify-content: center;
  width: calc(126px * var(--ui-scale));
  height: calc(52px * var(--ui-scale));
  padding: 0;
  overflow: hidden;
  font-size: calc(12px * var(--ui-scale));
  color: var(--ai-login-ink-muted);
  cursor: pointer;
  background: var(--ai-login-surface);
  border: 1px solid var(--ai-login-border);
  border-radius: calc(10px * var(--ui-scale));
  transition: border-color 0.2s ease;
}

.captcha-box:hover {
  border-color: var(--ai-login-border-strong);
}

.captcha-box img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: contain;
}

.login-submit {
  width: 100%;
  height: calc(52px * var(--ui-scale));
  font-size: max(13px, calc(14px * var(--ui-scale)));
  font-weight: 500;
  border: 0;
  border-radius: calc(10px * var(--ui-scale));
  background: var(--ai-login-brand);
  transition: background-color 0.2s ease, transform 0.2s ease, box-shadow 0.2s ease;
}

.login-submit:hover,
.login-submit:focus-visible {
  background: var(--ai-login-brand-strong);
  box-shadow: 0 10px 24px -14px color-mix(in srgb, var(--ai-login-brand) 90%, transparent);
  transform: translateY(-1px);
}

/* 点击反馈：立刻进入不可重复点击状态，用旋转指示器 + 呼吸光环提示已提交 */
.login-submit.is-submitting {
  pointer-events: none;
  cursor: progress;
  animation: submit-pulse 1.2s ease-out infinite;
}

.login-submit__busy {
  display: inline-flex;
  gap: calc(10px * var(--ui-scale));
  align-items: center;
  justify-content: center;
}

.login-submit__spinner {
  width: calc(16px * var(--ui-scale));
  height: calc(16px * var(--ui-scale));
  border: 2px solid color-mix(in srgb, var(--ai-login-surface) 35%, transparent);
  border-top-color: var(--ai-login-surface);
  border-radius: 50%;
  animation: submit-spin 0.7s linear infinite;
}

@keyframes submit-spin {
  to {
    transform: rotate(360deg);
  }
}

@keyframes submit-pulse {
  0% {
    box-shadow: 0 0 0 0 color-mix(in srgb, var(--ai-login-brand) 45%, transparent);
  }

  70% {
    box-shadow: 0 0 0 calc(10px * var(--ui-scale)) color-mix(in srgb, var(--ai-login-brand) 0%, transparent);
  }

  100% {
    box-shadow: 0 0 0 0 color-mix(in srgb, var(--ai-login-brand) 0%, transparent);
  }
}

@media (prefers-reduced-motion: reduce) {
  .login-form {
    animation: none;
  }

  .login-submit.is-submitting {
    animation: none;
  }

  .login-submit__spinner {
    animation-duration: 1.6s;
  }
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
  gap: calc(8px * var(--ui-scale));
  align-items: center;
  justify-content: center;
  width: 100%;
  height: calc(100px * var(--ui-scale));
  font-size: max(12px, calc(12px * var(--ui-scale)));
  line-height: calc(18px * var(--ui-scale));
  color: var(--ai-login-ink-muted);
  white-space: nowrap;
}

.secure__dot {
  display: block;
  flex: 0 0 6px;
  width: 6px;
  height: 6px;
  animation: dot-pulse 2.4s ease-in-out infinite;
}

/* ── 右侧智慧大脑：Figma 分层素材 + 氛围特效 ── */
.visual {
  position: relative;
  display: flex;
  flex: 1 1 auto;
  align-items: center;
  justify-content: center;
  min-width: 0;
  overflow: hidden;
  background: var(--ai-login-brand-soft);
  border-radius: 20px;
  isolation: isolate;
}

.visual__grid {
  position: absolute;
  inset: 0;
  z-index: 0;
  background-image:
    repeating-linear-gradient(to right, var(--ai-login-brand-line) 0 1px, transparent 1px calc(64px * var(--claim-scale, 1))),
    repeating-linear-gradient(to bottom, var(--ai-login-brand-line) 0 1px, transparent 1px calc(64px * var(--claim-scale, 1)));
  opacity: 0.35;
  animation: grid-drift 26s linear infinite;
}

.visual__aura {
  position: absolute;
  z-index: 0;
  width: 62%;
  aspect-ratio: 1;
  border-radius: 50%;
  filter: blur(46px);
  opacity: 0.5;
  pointer-events: none;
}

.visual__aura--blue {
  top: 16%;
  left: 4%;
  background: radial-gradient(circle, color-mix(in srgb, var(--ai-login-brand) 26%, transparent) 0%, color-mix(in srgb, var(--ai-login-brand) 0%, transparent) 70%);
  animation: aura-breathe 11s ease-in-out infinite;
}

.visual__aura--violet {
  right: 2%;
  bottom: 10%;
  background: radial-gradient(circle, color-mix(in srgb, var(--ai-login-accent) 24%, transparent) 0%, color-mix(in srgb, var(--ai-login-accent) 0%, transparent) 70%);
  animation: aura-breathe 13s ease-in-out -4s infinite;
}

.visual__content {
  position: relative;
  z-index: 2;
  display: flex;
  flex-direction: column;
  gap: 4px;
  align-items: center;
}

.visual__claim {
  display: flex;
  flex-direction: column;
  gap: calc(14px * var(--claim-scale, 1));
  align-items: center;
  animation: rise-in 0.7s ease-out 0.1s both;
}

.ai-badge {
  padding: calc(6px * var(--claim-scale, 1)) calc(12px * var(--claim-scale, 1));
  font-size: calc(12px * var(--claim-scale, 1));
  line-height: calc(18px * var(--claim-scale, 1));
  color: var(--ai-login-accent-ink);
  white-space: nowrap;
  background: var(--ai-login-accent-soft);
  border-radius: 20px;
}

.visual__title {
  margin: 0;
  font-size: calc(32px * var(--claim-scale, 1));
  font-weight: 700;
  line-height: calc(42px * var(--claim-scale, 1));
  color: var(--ai-login-ink-strong);
  white-space: nowrap;
}

.visual__stage-wrap {
  display: flex;
  align-items: center;
  justify-content: center;
  width: calc(720px * var(--stage-scale));
  height: calc(640px * var(--stage-scale));
  /* 入场动画放在外层，避免 transform 覆盖舞台的 scale */
  animation: rise-in 0.9s ease-out 0.18s both;
}

.visual__stage {
  position: relative;
  flex: 0 0 auto;
  width: 720px;
  height: 640px;
  transform: scale(var(--stage-scale));
  transform-origin: center center;
}

.layer {
  position: absolute;
  display: block;
  /* 尺寸完全由各层的 Figma inset 决定，禁止 width/height 覆盖 */
}

.layer--orbital {
  inset: 13.48% 3.6% 18.4% 3.6%;
  animation: orbit-spin 80s linear infinite;
}

.layer--core {
  inset: 17.87% 15.43% 21.52% 15.43%;
  animation: core-float 9s ease-in-out infinite;
}

.layer--folds-left {
  inset: 19.69% 52.5% 23.59% 18.06%;
}

.layer--folds-right {
  inset: 19.69% 18.06% 23.59% 52.5%;
}

.layer--lattice {
  inset: 27.19% 20.14% 25.63% 20.14%;
  animation: lattice-breathe 6.4s ease-in-out infinite;
}

.signal-nodes {
  position: absolute;
  inset: 25.62% 20.69% 25.34% 20.69%;
  overflow: visible;
}

.layer--glows {
  inset: 0% 1.9% 9.82% 6.17%;
  animation: glow-pulse 4.6s ease-in-out infinite;
}

.layer--junctions {
  inset: 3.09% 4% 3.32% 8.25%;
  animation: junction-twinkle 3.4s ease-in-out infinite;
}

.layer--fine {
  inset: 0;
}

.particles {
  position: absolute;
  inset: 14.58% 10.63% 17.97% 11.25%;
  overflow: visible;
}

.particle {
  position: absolute;
  display: block;
  width: auto;
  height: auto;
  animation: particle-drift 7.5s ease-in-out infinite;
}

.visual__legend {
  display: flex;
  gap: calc(24px * var(--claim-scale, 1));
  align-items: center;
  padding: 0;
  margin: 0;
  list-style: none;
}

.legend__item {
  display: flex;
  gap: calc(8px * var(--claim-scale, 1));
  align-items: center;
  font-size: calc(14px * var(--claim-scale, 1));
  line-height: calc(22px * var(--claim-scale, 1));
  color: var(--ai-login-ink);
  white-space: nowrap;
}

.legend__dot {
  display: block;
  flex: 0 0 5px;
  width: 5px;
  height: 5px;
}

@keyframes rise-in {
  from { opacity: 0; transform: translateY(14px); }
  to { opacity: 1; transform: none; }
}

@keyframes core-float {
  0%, 100% { transform: translateY(-4px) scale(1); }
  50% { transform: translateY(6px) scale(1.012); }
}

@keyframes orbit-spin {
  from { transform: rotate(0deg); }
  to { transform: rotate(360deg); }
}

@keyframes lattice-breathe {
  0%, 100% { opacity: 0.82; }
  50% { opacity: 1; }
}

@keyframes glow-pulse {
  0%, 100% { opacity: 0.55; }
  50% { opacity: 0.95; }
}

@keyframes junction-twinkle {
  0%, 100% { opacity: 0.7; }
  50% { opacity: 1; }
}

@keyframes particle-drift {
  0%, 100% { opacity: 0.45; translate: 0 0; }
  50% { opacity: 1; translate: 4px -9px; }
}

@keyframes aura-breathe {
  0%, 100% { opacity: 0.38; transform: scale(0.94); }
  50% { opacity: 0.62; transform: scale(1.06); }
}

@keyframes grid-drift {
  to { background-position: 64px 64px, 64px 64px; }
}

@keyframes dot-pulse {
  0%, 100% { filter: drop-shadow(0 0 3px color-mix(in srgb, var(--ai-color-success) 45%, transparent)); }
  50% { filter: drop-shadow(0 0 7px color-mix(in srgb, var(--ai-color-success) 75%, transparent)); }
}

/* 宽度自适应：左右栏都由 --ui-scale / 35vw 连续计算，无断点跳档 */

/* 1180 以下右栏让位：单栏居中 */
@media (width <= 1180px) {
  .login-body {
    justify-content: center;
  }

  .login-brand {
    flex: 0 1 560px;
    width: 100%;
    max-width: 560px;
    padding: calc(24px * var(--ui-scale));
  }

  .visual {
    display: none;
  }
}

/* 矮屏压缩首尾留白，避免 1280×800 / 1366×768 出现纵向滚动 */
@media (height <= 900px) {
  .login-brand {
    padding-block: 24px;
  }

  .brand {
    height: 72px;
  }

  .secure {
    height: 72px;
  }
}

@media (height <= 780px) {
  .login-brand {
    padding-block: 16px;
  }

  .brand {
    height: 56px;
  }

  .secure {
    height: 56px;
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
  .layer,
  .particle,
  .visual__grid,
  .visual__aura,
  .secure__dot,
  .account,
  .visual__claim,
  .visual__stage-wrap {
    animation: none;
  }
}
</style>
