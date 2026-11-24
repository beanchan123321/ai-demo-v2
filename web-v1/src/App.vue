<!-- @AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S1874：移除与前述 overflow-wrap:anywhere 并置的弃用 word-break:break-word（anywhere 断行更强，渲染不变） -->
<script setup>
import { onMounted, onBeforeUnmount } from 'vue';
import ErrorBoundary from '@/components/ErrorBoundary.vue';
import { getToken, clearAuth, getMustChangePwd } from '@/utils/authStorage';

//AI-GEN:2026-10-25 [NEW] by [GLM] CHB
// 等保2.0 会话空闲超时：30 分钟无操作自动登出并回登录页
// （鼠标/键盘/点击均视为活动；强制改密页除外——改密页自身有独立流程）
const IDLE_TIMEOUT_MS = 30 * 60 * 1000;
let lastActive = Date.now();
let idleTimer = null;

function markActive() {
  lastActive = Date.now();
}

function checkIdle() {
  if (getMustChangePwd()) return;
  if (!getToken()) return;
  if (Date.now() - lastActive > IDLE_TIMEOUT_MS) {
    clearAuth();
    window.location.href = '/login';
  }
}

onMounted(() => {
  for (const ev of ['mousemove', 'keydown', 'click', 'scroll']) {
    window.addEventListener(ev, markActive, { passive: true });
  }
  idleTimer = setInterval(checkIdle, 60 * 1000);
});
onBeforeUnmount(() => {
  for (const ev of ['mousemove', 'keydown', 'click', 'scroll']) {
    window.removeEventListener(ev, markActive);
  }
  if (idleTimer) clearInterval(idleTimer);
});
</script>

<template>
  <ErrorBoundary>
    <router-view />
  </ErrorBoundary>
</template>

<style>
* {
  margin: 0;
  padding: 0;
  box-sizing: border-box;
}

/* 兼容旧内核：建立 html→body→#app 的高度链，保证 100vh/百分比布局不坍塌 */
html,
body,
#app {
  height: 100%;
}

body {
  font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif;
}

/* ========== 表格长文本兜底 ========== */
/* 表单允许录入超长文本（Excel 导入的名称/描述、URL、哈希等无空格长串），
   列表里必须由单元格裁切，不能撑破列宽或把相邻列挤变形 */
/* 原 word-break:break-word 已弃用；anywhere 断行强度更高，删除后渲染不变（Sonar S1874） */
.el-table .cell {
  overflow-wrap: anywhere;
}

/* 单元格内的自定义 flex/块级容器也要受列宽约束，否则长串会把列撑开 */
.el-table .cell > * {
  max-width: 100%;
}

/* show-overflow-tooltip 的浮层：Element Plus 2.x 的 tooltip 内容直接放在 .el-popper 里
   （没有 .el-popper__content），必须命中 .el-popper.is-dark，否则几千字符的无空格长串
   会生成一个铺满屏幕、盖住表头和相邻列的浮层 */
/* 原 word-break:break-word 已弃用；anywhere 断行强度更高，删除后渲染不变（Sonar S1874） */
.el-popper.is-dark {
  max-width: 480px;
  white-space: normal;
  overflow-wrap: anywhere;
  line-height: 1.5;
}

/* ========== 全局响应式适配 ========== */

/* 平板横屏及以下: 侧边栏自动折叠 + 表格横向滚动 */
@media (max-width: 1024px) {
  .el-table {
    overflow-x: auto;
  }
  .el-dialog {
    /* Sonar S9423 豁免说明：EP el-dialog 以内联样式写入宽度，类选择器必须 !important 才能实现窄屏响应式覆盖 */
    width: 90% !important; /* NOSONAR S9423 EP 组件以内联样式写入该属性，类选择器仅 !important 可覆盖（见上方豁免说明） */
  }
  .el-form--inline .el-form-item {
    width: 100%;
    margin-right: 0;
  }
}

/* 笔记本屏幕 */
@media (min-width: 1280px) {
  .el-dialog {
    max-width: 900px;
  }
}

/* 桌面屏幕 */
@media (min-width: 1440px) {
  .el-dialog {
    max-width: 1000px;
  }
}

/* 大屏 */
@media (min-width: 1920px) {
  .el-dialog {
    max-width: 1200px;
  }
}
</style>
