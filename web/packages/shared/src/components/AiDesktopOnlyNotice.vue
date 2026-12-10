<template>
  <div class="ai-desktop-only">
    <el-icon :size="48" class="ai-desktop-only__icon"><Monitor /></el-icon>
    <h3 class="ai-desktop-only__title">{{ title }}</h3>
    <p class="ai-desktop-only__desc">{{ description }}</p>
    <div class="ai-desktop-only__actions">
      <el-button v-if="allowReadonly" class="ai-btn-secondary" @click="emit('continue-readonly')">
        继续只读浏览
      </el-button>
      <el-button class="ai-btn-primary" @click="goBack">返回上一页</el-button>
      <el-button @click="goHome">返回首页</el-button>
    </div>
  </div>
</template>

<script setup>
import { useRouter } from 'vue-router';
import { Monitor } from '@element-plus/icons-vue';

defineProps({
  title: { type: String, default: '建议在桌面端使用' },
  description: {
    type: String,
    default: '当前页面包含复杂画布、拓扑或专业配置操作，移动端暂不支持完整编辑，请在桌面端（≥768px）打开。'
  },
  allowReadonly: { type: Boolean, default: false }
});

const emit = defineEmits(['continue-readonly']);
const router = useRouter();

function goBack() {
  if (window.history.length > 1) router.back();
  else router.push('/dashboard');
}

function goHome() {
  router.push('/dashboard');
}
</script>

<style scoped>
.ai-desktop-only {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  text-align: center;
  padding: 40px 20px;
  margin: 16px 0;
  background: var(--ai-bg-card);
  border: 1px solid var(--ai-border-card);
  border-radius: var(--ai-radius-card, 0);
}

.ai-desktop-only__icon {
  color: var(--ai-color-primary);
  margin-bottom: 16px;
}

.ai-desktop-only__title {
  margin: 0 0 8px;
  font-size: 18px;
  font-weight: 600;
  color: var(--ai-text-primary);
}

.ai-desktop-only__desc {
  margin: 0 0 20px;
  font-size: 14px;
  line-height: 22px;
  color: var(--ai-text-secondary);
  max-width: 320px;
}

.ai-desktop-only__actions {
  display: flex;
  flex-direction: column;
  gap: 10px;
  width: 100%;
  max-width: 260px;
}

.ai-desktop-only__actions :deep(.el-button) {
  width: 100%;
  margin-left: 0;
  min-height: 44px;
}
</style>
