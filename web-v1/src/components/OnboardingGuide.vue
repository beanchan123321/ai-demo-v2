<!--@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar 整改：S9449 步骤圆点 transition 改明确属性-->
<!--AI-GEN:2026-11-13 [MOD] by [GLM] CHB 引导进度点蓝色改绿色（活跃 #409eff→var(--ai-color-primary)、已完成 #a0cfff→#86efac），对齐全站主色-->
<!--AI-GEN:2026-10-16 [NEW] by [GLM] ZR（新人引导：飞书产品文档 5.2，首次登录 4 步引导，[进入系统] 后回写完成状态不再弹出）-->
<template>
  <div class="onboarding-overlay">
    <div class="onboarding-card">
      <!-- 步骤指示 -->
      <div class="step-dots">
        <span
          v-for="(s, i) in steps"
          :key="i"
          class="dot"
          :class="{ active: i === current, passed: i < current }"
        ></span>
      </div>
      <div class="step-count">第 {{ current + 1 }} 步 / 共 {{ steps.length }} 步</div>

      <!-- 步骤内容 -->
      <div class="step-body">
        <div class="step-icon" :style="{ color: steps[current].color }">
          <el-icon :size="64"><component :is="steps[current].icon" /></el-icon>
        </div>
        <h2 class="step-title">{{ steps[current].title }}</h2>
        <p class="step-desc">{{ steps[current].desc }}</p>
      </div>

      <!-- 操作区 -->
      <div class="step-actions">
        <el-button v-if="current > 0" @click="current--">上一步</el-button>
        <el-button v-if="current < steps.length - 1" type="primary" @click="current++">下一步</el-button>
        <el-button v-else type="primary" :loading="finishing" @click="handleFinish">进入系统</el-button>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref } from 'vue';
import { Connection, DataAnalysis, DataBoard, SetUp } from '@element-plus/icons-vue';

const emit = defineEmits(['finish']);

const steps = [
  {
    title: '创建数据源',
    icon: Connection,
    color: '#409eff',
    desc: '介绍数据源管理功能，支持数据库和 API 的连接配置，为后续数据分析奠定数据基础。'
  },
  {
    title: '创建数据集',
    icon: DataAnalysis,
    color: 'var(--el-color-success)',
    desc: '介绍如何基于数据源创建数据集，作为后续驾驶舱组件的数据来源。'
  },
  {
    title: '驾驶舱管理',
    icon: DataBoard,
    color: 'var(--el-color-warning)',
    desc: '介绍驾驶舱的新建、管理及"设为首页"功能，让重要看板一键直达。'
  },
  {
    title: '驾驶舱设计',
    icon: SetUp,
    color: 'var(--el-color-danger)',
    desc: '介绍拖拽式快速布局、组件配置及数据绑定，轻松搭建专属驾驶舱。'
  }
];

const current = ref(0);
const finishing = ref(false);

/** 第 4 步点击 [进入系统]：通知父组件关闭遮罩并回写完成状态 */
const handleFinish = () => {
  if (finishing.value) return;
  finishing.value = true;
  emit('finish');
};
</script>

<style scoped>
.onboarding-overlay {
  position: fixed;
  inset: 0;
  z-index: 3000;
  background: rgba(0, 0, 0, 0.55);
  display: flex;
  align-items: center;
  justify-content: center;
}
.onboarding-card {
  width: 480px;
  background: var(--ai-bg-card);
  border-radius: 12px;
  padding: 32px 40px 28px;
  box-shadow: 0 12px 40px rgba(0, 0, 0, 0.25);
  text-align: center;
}
.step-dots {
  display: flex;
  justify-content: center;
  gap: 10px;
  margin-bottom: 10px;
}
.dot {
  width: 10px;
  height: 10px;
  border-radius: 50%;
  background: var(--ai-border-light);
  /* 明确过渡属性（Sonar S9449）：active 态仅变化背景/缩放 */
  transition:
    background 0.25s,
    transform 0.25s;
}
.dot.active {
  background: var(--ai-color-primary);
  transform: scale(1.25);
}
.dot.passed {
  background: var(--ai-color-primary-soft);
}
.step-count {
  font-size: 12px;
  color: var(--ai-text-secondary);
  margin-bottom: 22px;
}
.step-body {
  min-height: 190px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 14px;
}
.step-title {
  margin: 0;
  font-size: 22px;
  color: var(--ai-text-primary);
}
.step-desc {
  margin: 0;
  font-size: 14px;
  line-height: 1.8;
  color: #606266;
  max-width: 360px;
}
.step-actions {
  margin-top: 26px;
  display: flex;
  justify-content: center;
  gap: 12px;
}
</style>
