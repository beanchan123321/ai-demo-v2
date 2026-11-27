<!--AI-GEN:2026-10-14 [NEW] by [GLM] ZR（需求 5.9 站内通知：全局提示条 + 弹窗通知 + 30s 轮询已读）-->
<template>
  <transition name="alert-banner-fade">
    <div v-if="bannerEvents.length" class="site-alert-banner">
      <div class="banner-inner">
        <el-icon class="banner-icon"><WarningFilled /></el-icon>
        <div class="banner-list">
          <div v-for="event in bannerEvents" :key="event.id" class="banner-item">
            <span class="banner-title">【{{ event.ruleName }}】</span>
            <span class="banner-text">{{ eventText(event) }}</span>
            <span class="banner-time">{{ formatTime(event.triggerTime) }}</span>
            <el-button link type="primary" size="small" @click="handleRead(event)">知道了</el-button>
          </div>
        </div>
        <el-button link size="small" class="banner-more" @click="goAlertManage">查看全部</el-button>
      </div>
    </div>
  </transition>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted } from 'vue';
import { formatDateTime } from '@/utils/formatDate';
import { useRouter } from 'vue-router';
import { ElNotification } from 'element-plus';
import { WarningFilled } from '@element-plus/icons-vue';
import { getUnreadAlertEvents, markAlertEventRead } from '@/api/monitor/index.js';
import { hasAnyPermissionPrefix, hasApiAccess } from '@/utils/permission';
import { getToken, getMustChangePwd } from '@/utils/authStorage';

const router = useRouter();

/** 站内未读告警事件（轮询结果） */
const unreadEvents = ref([]);
/** 已弹出过的弹窗事件 ID（避免轮询重复弹出） */
const shownPopupIds = new Set();

/** 全局提示条：勾选了 SITE_GLOBAL 的未读事件（最多展示 3 条） */
const bannerEvents = computed(() =>
  unreadEvents.value.filter(e => parseMethods(e.alertMethods).includes('SITE_GLOBAL')).slice(0, 3)
);

let pollTimer = null;
const POLL_INTERVAL = 30000;

function parseMethods(value) {
  if (Array.isArray(value)) return value;
  if (value === null || value === undefined || value === '') return [];
  try {
    const parsed = JSON.parse(value);
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

function formatTime(time) {
  return formatDateTime(time, '');
}

//AI-GEN:2026-10-24 [NEW] by [GLM] CHB
/** 横幅/弹窗文案：系统级告警（ruleId=0，如日志死信）显示真实内容摘要，
 *  指标类告警保持"指标/当前值/阈值"文案（此前 SYSTEM 告警硬编码占位文案无信息量） */
function eventText(event) {
  if (event.alertType === 'SYSTEM' && event.notificationContent) {
    const summary = String(event.notificationContent).split(' 原始消息:')[0];
    return summary.length > 120 ? summary.slice(0, 120) + '…' : summary;
  }
  return `指标 ${event.metricName || event.metricField} 当前值 ${event.triggerValue} ${event.operator} ${event.expectedValue}`;
}

async function pollUnread() {
  // 未登录不轮询（登录页等场景静默跳过）
  if (!getToken()) {
    unreadEvents.value = [];
    return;
  }
  //AI-GEN:2026-10-25 [MOD] by [GLM] CHB（强制改密期不轮询：mustChangePwd 下后端仅放行
  // 本人改密/登出/本人菜单，此接口必 403 弹"没有操作权限"，改密页无告警展示需求）
  if (getMustChangePwd()) {
    unreadEvents.value = [];
    return;
  }
  //AI-GEN:2026-10-25 [MOD] by [GLM] CHB（无监控权限的角色不轮询：站内告警对其无业务
  // 意义，轮询必然 403 且每 30s 刷一次"没有操作权限"弹窗；判定口径与后端鉴权一致）
  if (!hasAnyPermissionPrefix('monitor:') && !hasApiAccess('/api/monitor/alert-event/unread')) {
    unreadEvents.value = [];
    return;
  }
  try {
    const res = await getUnreadAlertEvents(20);
    const events = res.data || [];
    unreadEvents.value = events;
    // 弹窗通知：勾选 SITE_POPUP 的未读事件，按告警位置弹出
    for (const event of events) {
      const methods = parseMethods(event.alertMethods);
      if (!methods.includes('SITE_POPUP') || shownPopupIds.has(event.id)) continue;
      shownPopupIds.add(event.id);
      showPopup(event);
    }
  } catch {
    // 轮询失败静默忽略，等待下一轮
  }
}

function showPopup(event) {
  const positionMap = { TOP_RIGHT: 'top-right', BOTTOM_RIGHT: 'bottom-right', CENTER: 'top-right', TOP: 'top-right' };
  ElNotification({
    title: `告警：${event.ruleName}`,
    dangerouslyUseHTMLString: false,
    message: `${eventText(event)}\n${formatTime(event.triggerTime)}`,
    type: 'warning',
    duration: 0,
    position: positionMap[event.alertPosition] || 'top-right',
    onClose: () => handleRead(event, true)
  });
}

async function handleRead(event, silent = false) {
  try {
    await markAlertEventRead(event.id);
    unreadEvents.value = unreadEvents.value.filter(e => e.id !== event.id);
  } catch {
    if (!silent) unreadEvents.value = unreadEvents.value.filter(e => e.id !== event.id);
  }
}

function goAlertManage() {
  router.push('/monitor/alert-event');
}

onMounted(() => {
  pollUnread();
  pollTimer = setInterval(pollUnread, POLL_INTERVAL);
});

onUnmounted(() => {
  if (pollTimer) clearInterval(pollTimer);
});
</script>

<style scoped>
.site-alert-banner {
  position: fixed;
  top: 60px;
  left: 0;
  right: 0;
  z-index: 1500;
  background: var(--el-color-warning-light-9, #fdf6ec);
  border-bottom: 1px solid var(--el-color-warning-light-5, #f3d19e);
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.08);
}

.banner-inner {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  max-width: 1400px;
  margin: 0 auto;
  padding: 8px 24px;
}

.banner-icon {
  color: var(--el-color-warning, var(--el-color-warning));
  font-size: 18px;
  margin-top: 4px;
}

.banner-list {
  flex: 1;
  min-width: 0;
}

.banner-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 3px 0;
  font-size: 13px;
  color: var(--el-text-color-regular);
}

.banner-title {
  font-weight: 600;
  color: var(--el-color-warning-dark-2, #b88230);
  white-space: nowrap;
}

.banner-text {
  flex: 1;
  min-width: 0;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.banner-time {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  white-space: nowrap;
}

.banner-more {
  white-space: nowrap;
  margin-top: 3px;
}

.alert-banner-fade-enter-active,
.alert-banner-fade-leave-active {
  transition: all 0.3s ease;
}

.alert-banner-fade-enter-from,
.alert-banner-fade-leave-to {
  opacity: 0;
  transform: translateY(-100%);
}
</style>
