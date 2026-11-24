<!-- @AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S7776 类型白名单常量数组改 Set.has（语义不变） -->
<!-- @AI-GEN:2026-11-12 [NEW] by [GLM] ZR 系统配置管理页（系统名称/版本/版权；运行参数类配置归 Nacos 不在此处） -->
<!-- @AI-GEN:2026-11-17 [MOD] by [GLM] ZR 新增系统 Logo 上传/预览/恢复默认（存 system.logo，留空用内置默认图） -->
<template>
  <div class="page-container">
    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <span>基础信息</span>
          <span class="header-tip">仅展示类/定制类配置；运行参数类配置由配置中心（Nacos）管理</span>
        </div>
      </template>

      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-width="110px"
        v-loading="loading"
        style="max-width: 640px"
      >
        <el-form-item label="系统 Logo" prop="system.logo">
          <div class="logo-editor">
            <img class="logo-preview" :src="logoPreview" alt="Logo 预览" />
            <div class="logo-controls">
              <el-upload
                :auto-upload="false"
                :show-file-list="false"
                accept="image/png,image/jpeg,image/webp,image/gif"
                :on-change="handleLogoChange"
              >
                <el-button>选择图片</el-button>
              </el-upload>
              <el-button :disabled="!form['system.logo']" @click="resetLogo">重置为默认</el-button>
            </div>
            <div class="logo-tip">建议正方形 PNG/JPEG/WebP，不超过 100KB；不配置或重置时使用内置默认 Logo（浏览器页签同步展示该 Logo）。</div>
          </div>
        </el-form-item>
        <el-form-item label="系统名称" prop="system.name">
          <el-input
            v-model="form['system.name']"
            maxlength="50"
            show-word-limit
            placeholder="如：AI Admin（登录页/侧栏/浏览器标题展示）"
          />
        </el-form-item>
        <el-form-item label="版本" prop="system.version">
          <el-input v-model="form['system.version']" maxlength="32" placeholder="如：1.0.0（对外版本号，人工维护）" />
        </el-form-item>
        <el-form-item label="版权信息" prop="system.copyright">
          <el-input
            v-model="form['system.copyright']"
            type="textarea"
            :rows="2"
            maxlength="500"
            show-word-limit
            placeholder="登录页底部与「关于系统」弹窗展示，如：© 2026 XX公司"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="saving" @click="handleSave">保存</el-button>
          <el-button @click="load">重置</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card shadow="never" style="margin-top: 16px">
      <template #header><span>构建信息</span></template>
      <el-descriptions :column="2" border size="small" style="max-width: 640px">
        <el-descriptions-item label="前端构建时间">{{ formatDateTime(BUILD_TIME) || '—' }}</el-descriptions-item>
        <el-descriptions-item label="后端版本">{{ build.version || '—' }}</el-descriptions-item>
        <el-descriptions-item label="后端构建时间">{{ formatDateTime(build.time) || '—' }}</el-descriptions-item>
        //@AI-GEN:2026-11-12 [FIX] by [GLM] ZR slice 截断未转时区（UTC 原样展示），统一 formatDateTime
        <el-descriptions-item label="配置更新时间">{{ updatedAt || '—' }}</el-descriptions-item>
      </el-descriptions>
      <div class="build-tip">构建时间在打包时自动写入，用于部署后确认各环境实际运行的产物版本。</div>
    </el-card>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue';
import { ElMessage } from 'element-plus';
import { getSystemConfig, saveSystemConfig } from '@/api/systemConfig';
import { useSystemConfigStore } from '@/store/systemConfig';
import { formatDateTime } from '@/utils/formatDate'; //@AI-GEN:2026-11-12 [NEW] by [GLM] ZR 构建时间统一本地时区格式
import defaultLogo from '@/assets/brand/state-grid-logo.png'; //@AI-GEN:2026-11-17 [NEW] by [GLM] ZR Logo 配置未设置时的预览兜底

const sysConfigStore = useSystemConfigStore();

// @AI-GEN:2026-11-12 [NEW] by [GLM] ZR 构建时刻由 vite define 注入（编译期字面量替换，不可用 typeof 自引用守卫）
const BUILD_TIME = __BUILD_TIME__ || '';

const formRef = ref(null);
const loading = ref(false);
const saving = ref(false);
const updatedAt = ref('');
const build = ref({ version: '', time: '' });

const KEYS = ['system.name', 'system.version', 'system.copyright', 'system.logo'];
const form = reactive({ 'system.name': '', 'system.version': '', 'system.copyright': '', 'system.logo': '' });

/** Logo 预览：配置了 data URI/URL 用配置值，否则展示内置默认图 */
const logoPreview = computed(() => form['system.logo'] || defaultLogo);

/** 图片类型白名单与前端大小上限（后端二次校验 data URI 格式与 200KB 字符上限） */
const LOGO_TYPES = new Set(['image/png', 'image/jpeg', 'image/webp', 'image/gif']);
const LOGO_MAX_BYTES = 100 * 1024;

function handleLogoChange(uploadFile) {
  const raw = uploadFile?.raw;
  if (!raw) return;
  if (!LOGO_TYPES.has(raw.type)) {
    ElMessage.error('Logo 仅支持 PNG/JPEG/WebP/GIF 图片');
    return;
  }
  if (raw.size > LOGO_MAX_BYTES) {
    ElMessage.error('Logo 图片不能超过 100KB');
    return;
  }
  const reader = new FileReader();
  reader.onload = () => {
    form['system.logo'] = String(reader.result || '');
  };
  reader.onerror = () => ElMessage.error('读取图片失败，请重试');
  reader.readAsDataURL(raw);
}

/**
 * 重置为内置默认 Logo：清空待保存值，预览立即回默认图；点击保存后侧边栏与浏览器页签同步生效。
 * @AI-GEN:2026-11-17 [NEW] by [GLM] ZR
 */
function resetLogo() {
  form['system.logo'] = '';
  ElMessage.success('已重置为默认 Logo，保存后生效');
}

const rules = {
  'system.name': [
    { required: true, message: '系统名称不能为空', trigger: 'blur' },
    { max: 50, message: '最长50个字符', trigger: 'blur' }
  ],
  'system.version': [{ max: 32, message: '最长32个字符', trigger: 'blur' }],
  'system.copyright': [{ max: 500, message: '最长500个字符', trigger: 'blur' }]
};

async function load() {
  loading.value = true;
  try {
    const res = await getSystemConfig();
    const data = res.data || {};
    KEYS.forEach(k => {
      form[k] = (data.configs || {})[k] || '';
    });
    build.value = data.build || {};
  } catch (e) {
    // 拦截器已提示
  } finally {
    loading.value = false;
  }
}

async function handleSave() {
  await formRef.value.validate();
  saving.value = true;
  try {
    const values = {};
    KEYS.forEach(k => {
      values[k] = form[k];
    });
    await saveSystemConfig(values);
    ElMessage.success('保存成功');
    // 2026-11-16 保存后立即重拉公开配置：侧栏左上角名称/浏览器标题无需刷新登录即可生效
    await sysConfigStore.reload();
    load();
  } catch (e) {
    // 拦截器已提示
  } finally {
    saving.value = false;
  }
}

onMounted(load);
</script>

<style scoped>
.page-container {
  padding: 4px;
}
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.header-tip {
  font-size: 12px;
  color: var(--ai-text-secondary);
}
.logo-editor {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.logo-preview {
  width: 64px;
  height: 64px;
  object-fit: contain;
  padding: 4px;
  background: #ffffff;
  border: 1px solid var(--ai-border-light);
  border-radius: 6px;
}
.logo-controls {
  display: flex;
  align-items: center;
  gap: 8px;
}
.logo-tip {
  font-size: 12px;
  color: var(--ai-text-secondary);
}
.build-tip {
  margin-top: 10px;
  font-size: 12px;
  color: var(--ai-text-secondary);
}
</style>
