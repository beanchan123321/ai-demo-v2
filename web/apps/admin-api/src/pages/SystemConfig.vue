<!-- @AI-GEN:2026-11-23 [R2] by [Codex] vue_developer - 系统配置：按 Figma 54:2 重建（AI 栏 + 基础信息卡 + 扩展配置派生区 + 构建信息卡） -->
<template>
  <div class="page-shell config-page">
    <PageHeader
      title="系统配置"
      subtitle="统一企业品牌与平台基础配置"
      :breadcrumb="['系统管理', '系统配置']"
    >
      <template #actions>
        <el-button
          class="header-ai-btn"
          @click="focusAi"
        >
          <el-icon :size="16">
            <MagicStick />
          </el-icon>
          <span>AI 管理助手</span>
        </el-button>
      </template>
    </PageHeader>

    <AiAskBar placeholder="例如：了解系统配置的影响范围" />

    <el-alert
      v-if="loadError"
      type="error"
      :closable="false"
      show-icon
      :title="loadError"
    >
      <template #default>
        <el-button
          link
          type="primary"
          @click="loadConfig"
        >
          重试
        </el-button>
      </template>
    </el-alert>

    <div
      v-if="loading && !loaded"
      class="skeleton-list"
      aria-busy="true"
      aria-label="系统配置加载中"
    >
      <div class="skeleton-row shimmer" />
      <div class="skeleton-row shimmer" />
    </div>

    <template v-else>
      <section class="panel-card config-card config-basic">
        <header class="config-card__head">
          <h2 class="config-card__title">
            基础信息
          </h2>
          <span class="config-card__note">仅展示/定制类配置；运行参数类配置由配置中心（Nacos）管理</span>
        </header>
        <div class="config-card__body">
          <el-form
            ref="formRef"
            :model="form"
            :rules="rules"
            label-position="left"
            label-width="110px"
            class="config-form"
            @submit.prevent
          >
            <div class="logo-row">
              <span class="logo-label">系统 Logo</span>
              <div class="logo-main">
                <div class="logo-box">
                  <img
                    v-if="form['system.logo']"
                    :src="form['system.logo']"
                    alt="系统 Logo"
                    class="logo-img"
                  >
                  <el-icon
                    v-else
                    :size="28"
                  >
                    <Monitor />
                  </el-icon>
                </div>
                <div class="logo-actions">
                  <el-button
                    :icon="Picture"
                    class="logo-btn logo-btn--104"
                    :loading="logoUploading"
                    :disabled="logoUploading"
                    @click="pickLogo"
                  >
                    选择图片
                  </el-button>
                  <el-button
                    :icon="RefreshLeft"
                    class="logo-btn logo-btn--118"
                    :loading="logoResetting"
                    :disabled="logoResetting"
                    @click="resetLogo"
                  >
                    重置为默认
                  </el-button>
                  <input
                    ref="logoInput"
                    type="file"
                    accept="image/png,image/jpeg,image/webp"
                    class="logo-input"
                    @change="onLogoChange"
                  >
                </div>
                <p class="logo-hint">
                  建议为正方形 PNG/JPEG/WebP，不超过 100KB；不配置或重置时使用内置默认 Logo（浏览器标签同步展示 Logo）。
                </p>
              </div>
            </div>
            <el-form-item
              label="系统名称"
              prop="system.name"
            >
              <el-input
                v-model="form['system.name']"
                maxlength="50"
                show-word-limit
                placeholder="请输入系统名称（5-50 字）"
              />
            </el-form-item>
            <el-form-item
              label="版本"
              prop="system.version"
            >
              <el-input
                v-model="form['system.version']"
                maxlength="32"
                placeholder="如：1.0.0"
              />
            </el-form-item>
            <el-form-item
              label="版权信息"
              prop="system.copyright"
            >
              <el-input
                v-model="form['system.copyright']"
                type="textarea"
                :rows="2"
                resize="none"
                maxlength="500"
                show-word-limit
                placeholder="如：© 2026 AI Admin"
              />
            </el-form-item>
          </el-form>
          <footer class="config-card__footer">
            <el-button
              type="primary"
              :icon="DocumentChecked"
              :loading="saving"
              :disabled="!canSave || saving"
              @click="submit"
            >
              保存
            </el-button>
            <el-button
              :icon="Refresh"
              :disabled="saving"
              @click="loadConfig"
            >
              重置
            </el-button>
          </footer>
        </div>
      </section>

      <section class="panel-card config-card config-extended">
        <header class="config-card__head">
          <h2 class="config-card__title">
            扩展配置
          </h2>
          <span class="config-card__derive">Figma 无此区；扩展开关暂由配置中心管理，本页保存仅提交基础信息</span>
        </header>
        <el-form
          ref="extraRef"
          :model="form"
          :rules="rules"
          label-position="left"
          label-width="120px"
          @submit.prevent
        >
          <el-form-item
            label="备案号"
            prop="system.icp"
          >
            <el-input
              v-model="form['system.icp']"
              maxlength="64"
              placeholder="如：京ICP备2026000001号"
            />
          </el-form-item>
        </el-form>
        <div class="switch-row">
          <div>
            <p class="switch-row__label">
              AI 数据助手
            </p>
            <p class="switch-row__desc">
              允许在列表页使用自然语言问数
            </p>
          </div>
          <el-switch
            v-model="form['ai.assistant.enabled']"
            active-value="true"
            inactive-value="false"
            aria-label="AI 数据助手开关"
          />
        </div>
        <div class="switch-row">
          <div>
            <p class="switch-row__label">
              登录图形验证码
            </p>
            <p class="switch-row__desc">
              登录失败后要求输入图形验证码
            </p>
          </div>
          <el-switch
            v-model="form['login.captcha.enabled']"
            active-value="true"
            inactive-value="false"
            aria-label="登录图形验证码开关"
          />
        </div>
        <div class="switch-row">
          <div>
            <p class="switch-row__label">
              SM4 链路加密
            </p>
            <p class="switch-row__desc">
              前后端敏感字段使用国密 SM4 传输
            </p>
          </div>
          <el-switch
            v-model="form['security.sm4.enabled']"
            active-value="true"
            inactive-value="false"
            aria-label="SM4 链路加密开关"
          />
        </div>
        <el-form
          label-position="left"
          label-width="120px"
          @submit.prevent
        >
          <el-form-item label="审计日志留存">
            <el-input-number
              v-model="form['audit.retention.days']"
              :min="30"
              :max="3650"
              :step="30"
              controls-position="right"
              aria-label="审计日志留存天数"
            />
            <span class="field-hint">天，范围 30-3650，默认 180 天</span>
          </el-form-item>
        </el-form>
      </section>

      <section class="panel-card config-card config-build">
        <header class="config-card__head">
          <h2 class="config-card__title">
            构建信息
          </h2>
        </header>
        <div class="config-card__body">
          <dl class="build-grid">
            <div class="build-item">
              <dt class="build-item__label">
                前端构建时间
              </dt>
              <dd class="build-item__value">
                -
              </dd>
            </div>
            <div class="build-item">
              <dt class="build-item__label">
                后端版本
              </dt>
              <dd class="build-item__value mono">
                {{ build.version || '-' }}
              </dd>
            </div>
            <div class="build-item">
              <dt class="build-item__label">
                后端构建时间
              </dt>
              <dd class="build-item__value">
                {{ formatDateTime(build.time) }}
              </dd>
            </div>
            <div class="build-item">
              <dt class="build-item__label">
                配置更新时间
              </dt>
              <dd class="build-item__value">
                -
              </dd>
            </div>
          </dl>
          <p class="build-note">
            构建时间在打包时自动写入，用于部署后确认各环境实际运行的产物版本。
          </p>
        </div>
      </section>
    </template>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { DocumentChecked, MagicStick, Monitor, Picture, Refresh, RefreshLeft } from '@element-plus/icons-vue'
import { AiAskBar, PageHeader, formatDateTime, hasPermission } from '@web/shared/src'
import { getSystemConfig, saveSystemConfig, uploadConfigLogo } from '../api/admin'

const canSave = computed(() => hasPermission('sys-config:edit') || hasPermission('system:config'))

const loading = ref(false)
const loaded = ref(false)
const saving = ref(false)
const loadError = ref('')
const formRef = ref(null)
const extraRef = ref(null)
const build = reactive({ version: '', time: '' })
const form = reactive({
  'system.name': '',
  'system.version': '',
  'system.copyright': '',
  'system.logo': '',
  'system.icp': '',
  'ai.assistant.enabled': 'false',
  'login.captcha.enabled': 'false',
  'security.sm4.enabled': 'false',
  'audit.retention.days': 180
})

const rules = {
  'system.name': [
    { required: true, message: '请输入系统名称', trigger: 'blur' },
    { min: 5, max: 50, message: '系统名称需在 5-50 个字符之间', trigger: 'blur' }
  ],
  'system.version': [
    { required: true, message: '请输入版本号', trigger: 'blur' },
    { max: 32, message: '版本号不能超过 32 个字符', trigger: 'blur' }
  ],
  'system.copyright': [{ max: 500, message: '版权信息不能超过 500 个字符', trigger: 'blur' }],
  'system.icp': [{ max: 64, message: '备案号不能超过 64 个字符', trigger: 'blur' }]
}

function applyConfig(configs = {}) {
  Object.keys(form).forEach((key) => {
    if (configs[key] === undefined || configs[key] === null) return
    if (key === 'audit.retention.days') {
      const num = Number(configs[key])
      form[key] = Number.isNaN(num) ? 180 : num
    } else {
      form[key] = String(configs[key])
    }
  })
}

async function loadConfig() {
  loading.value = true
  loadError.value = ''
  try {
    const res = await getSystemConfig()
    const data = res?.data || {}
    applyConfig(data.configs || {})
    build.version = data.build?.version || ''
    build.time = data.build?.time || ''
    loaded.value = true
    formRef.value?.clearValidate()
  } catch (error) {
    loadError.value = error?.message || '系统配置加载失败，请重试'
  } finally {
    loading.value = false
  }
}

function focusAi() {
  document.querySelector('.ai-ask input')?.focus()
}

async function submit() {
  if (saving.value) return
  const results = await Promise.all([
    formRef.value?.validate().catch(() => false),
    extraRef.value?.validate().catch(() => false)
  ])
  if (results.some((result) => !result)) return
  saving.value = true
  try {
    // 后端 ALLOWED_KEYS 白名单：仅提交可维护键，其余派生开关由配置中心管理
    const SAVE_KEYS = ['system.name', 'system.version', 'system.copyright', 'system.logo']
    const configs = SAVE_KEYS.reduce((acc, key) => {
      acc[key] = String(form[key])
      return acc
    }, {})
    await saveSystemConfig(configs)
    ElMessage.success('系统配置已保存')
    // 重新拉取，确认服务端已持久化后再呈现
    await loadConfig()
  } catch {
    // 失败提示由请求层统一展示（后端中文错误），保留已填内容
  } finally {
    saving.value = false
  }
}

/* ---------- Logo 上传 / 重置 ---------- */
const logoInput = ref(null)
const logoUploading = ref(false)
const logoResetting = ref(false)

function pickLogo() {
  if (logoUploading.value) return
  logoInput.value?.click()
}

function onLogoChange(event) {
  const file = event.target?.files?.[0]
  if (event.target) event.target.value = ''
  if (!file) return
  if (!/^image\/(png|jpeg|webp)$/.test(file.type)) {
    ElMessage.error('Logo 仅支持 PNG/JPEG/WebP 图片')
    return
  }
  if (file.size > 100 * 1024) {
    ElMessage.error('Logo 图片大小不能超过 100KB')
    return
  }
  uploadLogo(file)
}

async function uploadLogo(file) {
  logoUploading.value = true
  try {
    const res = await uploadConfigLogo(file)
    const url = res?.data?.url
    if (url) form['system.logo'] = url
    ElMessage.success('Logo 已更新')
    // 以服务端为准刷新展示
    await loadConfig()
  } catch {
    // 失败提示由请求层统一展示（含接口未就绪时的后端中文错误）
  } finally {
    logoUploading.value = false
  }
}

async function resetLogo() {
  if (logoResetting.value) return
  const ok = await ElMessageBox.confirm('重置后将使用内置默认 Logo，确认继续？', '重置 Logo', {
    type: 'warning',
    confirmButtonText: '确认重置',
    cancelButtonText: '取消'
  }).then(() => true).catch(() => false)
  if (!ok) return
  logoResetting.value = true
  try {
    await saveSystemConfig({ 'system.logo': '' })
    ElMessage.success('Logo 已重置为默认')
    await loadConfig()
  } catch {
    // 失败提示由请求层统一展示
  } finally {
    logoResetting.value = false
  }
}

onMounted(loadConfig)
</script>

<style scoped>
/* Figma 54:2 几何：页头 68 / AI 栏 72 / 基础信息卡 514 / 构建信息卡 207，块间距 20 */
.config-page {
  gap: 20px;
}

.header-ai-btn {
  width: 136px;
  height: 40px;
  gap: 6px;
  padding: 0 12px;
  color: var(--ink-700);
  background: var(--brand-50);
  border: 1px solid var(--border-strong);
  border-radius: 6px;
}

.config-card {
  padding: 0;
}

.config-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  min-height: 56px;
  padding: 18px 20px;
  border-bottom: 1px solid var(--border-default);
}

.config-card__title {
  margin: 0;
  font-size: 16px;
  line-height: 19px;
  font-weight: 400;
  color: var(--ink-700);
}

.config-card__note,
.config-card__derive {
  font-size: 12px;
  line-height: 18px;
  color: var(--ink-400);
  text-align: right;
}

.config-card__derive {
  flex-shrink: 0;
}

.config-card__body {
  padding: 20px;
}

.config-form {
  width: 640px;
  max-width: 100%;
  padding-bottom: 18px;
}

.config-extended {
  padding: 20px;
}

.config-extended .config-card__head {
  min-height: 0;
  padding: 0 0 16px;
  margin-bottom: 16px;
}

.config-extended .el-form {
  max-width: 720px;
}

.logo-row {
  display: flex;
  align-items: flex-start;
  height: 176px;
  margin-bottom: 18px;
}

.logo-label {
  flex: 0 0 110px;
  padding-top: 4px;
  font-size: 14px;
  line-height: 22px;
  color: var(--ink-700);
}

.logo-main {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  width: 530px;
  max-width: 100%;
}

.logo-box {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 64px;
  height: 64px;
  border-radius: 12px;
  color: var(--brand-600);
  background: var(--brand-50);
  border: 1px solid var(--brand-100);
}

.logo-img {
  width: 100%;
  height: 100%;
  object-fit: contain;
  border-radius: 12px;
}

.logo-input {
  display: none;
}

.logo-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 32px;
  margin-top: 8px;
}

.logo-btn {
  height: 32px;
  margin-left: 0;
  padding: 0 12px;
}

.logo-btn--104 {
  width: 104px;
}

.logo-btn--118 {
  width: 118px;
}

.op-disabled {
  display: inline-flex;
}

.logo-hint {
  margin: 8px 0 0;
  max-width: 530px;
  font-size: 12px;
  line-height: 20px;
  color: var(--ink-400);
}

.config-form :deep(.el-input),
.config-form :deep(.el-textarea) {
  width: 530px;
  max-width: 100%;
}

.config-form :deep(.el-input__wrapper) {
  height: 32px;
}

.config-form :deep(.el-textarea__inner) {
  height: 52px;
  min-height: 52px;
}

.config-form :deep(.el-form-item) {
  margin-bottom: 18px;
}

.config-form > :deep(.el-form-item:last-child) {
  margin-bottom: 0;
}

.config-basic .config-card__body {
  padding-bottom: 22px;
}

.config-extended :deep(.el-input) {
  max-width: 420px;
}

.config-extended :deep(.el-form-item) {
  margin-bottom: 22px;
}

.config-card__footer {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 18px;
  padding-left: 110px;
}

.config-card__footer :deep(.el-button) {
  height: 32px;
  margin-left: 0;
  padding: 0 12px;
}

.switch-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  max-width: 720px;
  padding: 12px 0;
  border-bottom: 1px dashed var(--border-default);
}

.switch-row__label {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
  color: var(--ink-700);
}

.switch-row__desc {
  margin: 2px 0 0;
  font-size: 12px;
  color: var(--ink-500);
}

.field-hint {
  margin-left: 12px;
  font-size: 12px;
  color: var(--ink-400);
}

.config-build {
  border-radius: 4px;
}

.config-build .config-card__body {
  padding: 16px 16px 30px;
}

.build-grid {
  display: grid;
  grid-template-columns: 138px 197px 138px 167px;
  width: 640px;
  max-width: 100%;
  margin: 0;
  border: 1px solid var(--border-default);
}

.build-item {
  display: contents;
}

.build-grid > * {
  border-right: 1px solid var(--border-default);
}

.build-grid > :nth-child(4n) {
  border-right: 0;
}

.build-grid > :nth-child(-n + 4) {
  border-bottom: 1px solid var(--border-default);
}

.build-item__label {
  display: flex;
  align-items: center;
  height: 32px;
  padding: 0 8px;
  font-size: 12px;
  line-height: 23px;
  font-weight: 400;
  color: var(--ink-700);
  background: var(--surface-page);
}

.build-item__value {
  display: flex;
  align-items: center;
  height: 32px;
  margin: 0;
  padding: 0 8px;
  overflow: hidden;
  font-size: 12px;
  line-height: 23px;
  color: #13293d;
  text-overflow: ellipsis;
  white-space: nowrap;
  background: #fff;
}

.build-note {
  margin: 4px 0 0;
  font-size: 12px;
  line-height: 18px;
  color: var(--ink-500);
}

.skeleton-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.skeleton-row {
  height: 180px;
  border-radius: var(--radius-lg);
}

@media (width <= 900px) {
  .config-card__head {
    flex-direction: column;
    align-items: flex-start;
  }

  .build-grid {
    grid-template-columns: 96px minmax(0, 1fr) 96px minmax(0, 1fr);
  }

  .config-card__footer,
  .logo-hint {
    padding-left: 0;
    margin-left: 0;
  }

  .logo-row {
    flex-direction: column;
    height: auto;
  }

  .logo-label {
    flex: none;
    padding-top: 0;
    margin-bottom: 8px;
  }

  .logo-main {
    width: 100%;
  }
}
</style>
