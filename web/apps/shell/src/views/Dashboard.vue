<template>
  
  <div v-if="homePanelData && showHomePanelView" class="home-panel-wrap">
    
    <div class="home-panel-stage">
      
      <PanelCanvasRenderer :key="String(homePanelData.id || 'none')" :panel="homePanelData" mode="fit" />
    </div>
  </div>

  <div v-else class="dashboard-container">
    
    <el-alert
      v-if="homePanelData && !showHomePanelView"
      type="info"
      :closable="false"
      show-icon
      style="margin-bottom: 12px"
    >
      <template #title>
        当前为工作台视图，您的首页驾驶舱是「{{ homePanelData.name }}」
        
        <el-button link type="primary" size="small" @click="backToHomePanel">返回首页驾驶舱</el-button>
      </template>
    </el-alert>

    <!-- 知识库统计卡片已移除（业务需求：不再调用 /api/rag/stats/overview） -->

    <!-- 当前用户获准查看的 BI 看板 -->
    <el-row :gutter="16" class="published-panels-row">
      <el-col :span="24">
        <el-card shadow="hover">
          <template #header>
            <div class="published-panels-header">
              
              <span style="font-weight: 600">我的驾驶舱</span>
              <el-button link type="primary" :loading="publishedPanelsLoading" @click="loadPublishedPanels"
                >刷新</el-button>
            </div>
          </template>
          <AiLoadingState
            v-if="publishedPanelsLoading"
            variant="card"
            :rows="3"
            label="正在加载驾驶舱"
          />
          <AiEmptyState v-else-if="publishedPanels.length === 0" description="暂无授权驾驶舱" :image-size="72" />
          <div v-else class="published-panel-grid">
            <a
              v-for="panel in publishedPanels"
              :key="panel.id"
              class="published-panel-item"
              :href="publishedPanelHref(panel)"
              target="_blank"
              rel="noopener noreferrer"
              @click="openPublishedPanel(panel, $event)"
            >
              <div class="published-panel-preview">
                <img v-if="panel.snapshot" :src="panel.snapshot" :alt="panel.name" />
                <div v-else class="published-panel-placeholder">
                  <el-icon :size="32"><Monitor /></el-icon>
                </div>
              </div>
              <div class="published-panel-name" :title="panel.name">
                <span class="published-panel-name-text">{{ panel.name }}</span>
                
                <el-tag v-if="currentHomeId === String(panel.id)" class="current-home-tag" size="small" type="success"
                  >当前首页</el-tag
                >
                <el-button
                  v-else
                  class="set-home-btn"
                  link
                  type="primary"
                  size="small"
                  :loading="setHomeLoadingId === String(panel.id)"
                  @click.stop="handleSetHome(panel)"
                  >设为首页</el-button>
              </div>
            </a>
          </div>
        </el-card>
      </el-col>
    </el-row>

    <!-- 底部信息 -->
    <el-row :gutter="16" style="margin-top: 16px">
      <el-col :span="24">
        <el-card shadow="hover">
          <template #header>
            <span style="font-weight: 600">当前用户</span>
          </template>
          <el-descriptions :column="2" border size="small">
            <el-descriptions-item label="用户名">{{ userStore.userInfo?.username }}</el-descriptions-item>
            <el-descriptions-item label="姓名">{{ userStore.userInfo?.realName }}</el-descriptions-item>
            <el-descriptions-item label="邮箱">{{ userStore.userInfo?.email || '-' }}</el-descriptions-item>
            <el-descriptions-item label="手机">{{ userStore.userInfo?.phone || '-' }}</el-descriptions-item>
            <el-descriptions-item label="上次登录" :span="2">{{
              formatDateTime(userStore.userInfo?.lastLoginTime) || '-'
            }}</el-descriptions-item>
          </el-descriptions>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup>
import { ref, watch, onMounted, onBeforeUnmount } from 'vue';
import { notifySuccess } from '@web/shared/utils/notify';
import { getMyPublishedPanels, getHomePanel, setPanelHomeScope } from '@web/shared/src/api/bi';
import PanelCanvasRenderer from '@web/shared/src/components/dashboard/PanelCanvasRenderer.vue';
import { mainFlush, exitCockpitTick } from '../layout/mainFlush';
import { useUserStore } from '@web/shared/src/store/user';
import { Monitor } from '@element-plus/icons-vue';
import AiEmptyState from '@web/shared/src/components/AiEmptyState.vue';
import AiLoadingState from '@web/shared/src/components/AiLoadingState.vue';
import { formatDateTime } from '@web/shared/src/utils/formatDate'; // Required for userInfo.lastLoginTime display
import { hasApiAccess } from '@web/shared/src/utils/permission';

const userStore = useUserStore();
const publishedPanels = ref([]);
const publishedPanelsLoading = ref(false);

const homePanelData = ref(null);
const showHomePanelView = ref(true);
// 当前首页 ID（看板卡片「当前首页」标签/按钮切换）；随 loadHomePanel 同一响应维护，不再单独调 panel/home
const currentHomeId = ref('');

const loadHomePanel = async () => {
  // panel/home 必 403 弹"没有操作权限"，直接走"我的看板"回退视图，其数据走豁免接口）
  if (!hasApiAccess('/api/bi/panel/home')) {
    homePanelData.value = null;
    currentHomeId.value = '';
    return;
  }
  try {
    const res = await getHomePanel();
    currentHomeId.value = res.data && res.data.id ? String(res.data.id) : '';
    if (res.data && res.data.id) {
      homePanelData.value = res.data;
      // PanelCanvasRenderer 需要 charts 字段（接口已含 charts+designs）
      if (!Array.isArray(homePanelData.value.charts)) homePanelData.value.charts = [];
      showHomePanelView.value = true;
    } else {
      homePanelData.value = null;
    }
  } catch (error) {
    console.error('加载首页驾驶舱失败:', error);
    homePanelData.value = null;
    currentHomeId.value = '';
  }
};

// 返回首页驾驶舱：重新拉取最新首页数据（个人设置可能已变更）
const backToHomePanel = async () => {
  await loadHomePanel();
  showHomePanelView.value = true;
};

// 驾驶舱视图通栏（去主内容区内边距），工作台视图恢复
watch(
  [homePanelData, showHomePanelView],
  ([data, show]) => {
    mainFlush.value = !!(data && show);
  },
  { immediate: true }
);

// 顶栏「进入工作台」按钮 → 切到工作台视图
watch(exitCockpitTick, () => {
  showHomePanelView.value = false;
});

const loadPublishedPanels = async () => {
  publishedPanelsLoading.value = true;
  try {
    const res = await getMyPublishedPanels();
    publishedPanels.value = Array.isArray(res.data) ? res.data : [];
  } catch (error) {
    console.error('加载授权看板失败:', error);
  } finally {
    publishedPanelsLoading.value = false;
  }
};

// 设为首页：写当前用户的 USER 级首页绑定
const setHomeLoadingId = ref('');
const handleSetHome = async panel => {
  setHomeLoadingId.value = String(panel.id);
  try {
    await setPanelHomeScope(panel.id, { scopeType: 'USER' });
    notifySuccess(`已将「${panel.name}」设为首页`);
    currentHomeId.value = String(panel.id);
    await loadPublishedPanels();
  } catch (e) {
    console.error(e);
  } finally {
    setHomeLoadingId.value = '';
  }
};

// 卡片改为原生 <a>（Sonar S6819）：href 供键盘/中键等原生行为，点击仍走原 window.open 逻辑（preventDefault 避免双开）
const publishedPanelHref = panel => `/bi/published/${panel.id}`;
const openPublishedPanel = (panel, event) => {
  event.preventDefault();
  window.open(`/bi/published/${panel.id}`, '_blank', 'noopener,noreferrer');
};

// 首页仅展示我的看板和当前用户信息；统计卡片、技术栈卡片已按需求移除。

onMounted(() => {
  loadHomePanel();
  loadPublishedPanels();
  // 设置个人驾驶舱（右上角弹窗）保存/恢复后刷新首页驾驶舱
  window.addEventListener('bi:home-changed', loadHomePanel);
});
onBeforeUnmount(() => {
  window.removeEventListener('bi:home-changed', loadHomePanel);
  mainFlush.value = false; // 离开页面复位通栏，避免其他页面丢失内边距
});
</script>

<style scoped>

.home-panel-wrap {
  display: flex;
  flex-direction: column;
  /* 高度随画布真实内容（画布按宽度等比缩放，超出视口时在主内容区内滚动），不再按视口截断 */
  min-height: calc(100vh - 130px);
  min-height: calc(100dvh - 130px);
}
/* 画布自带背景与留白（panelStyle），外层不加边框/内边距/裁剪；标题栏已移除，「进入工作台」在顶栏 */
.home-panel-stage {
  flex: none;
}
.dashboard-container {
  padding: 0;
}
.stat-row {
  margin-bottom: 0;
}
.published-panels-row {
  margin-top: var(--ai-space-4);
}
.published-panels-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.published-panel-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(190px, 1fr));
  gap: var(--ai-space-4);
}
.published-panel-item {
  display: block;
  min-width: 0;
  overflow: hidden;
  border: 1px solid var(--ai-border-light);
  border-radius: var(--ai-radius-md);
  cursor: pointer;
  text-decoration: none;
  color: inherit;
}

@media (prefers-reduced-motion: no-preference) {
  .published-panel-item {
    transition:
      box-shadow var(--ai-motion-base) var(--ai-ease-standard),
      transform var(--ai-motion-base) var(--ai-ease-standard);
  }
  .published-panel-item:hover,
  .published-panel-item:focus-visible {
    transform: translateY(-2px);
  }
}
.published-panel-item:hover,
.published-panel-item:focus-visible {
  outline: none;
  box-shadow: var(--ai-shadow-raised);
}
.published-panel-preview {
  height: 112px;
  overflow: hidden;
  background: var(--ai-canvas-bg-deep);
}
.published-panel-preview img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.published-panel-placeholder {
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--ai-color-primary);
}
.published-panel-name {
  position: relative;
  display: flex;
  align-items: center;
  gap: var(--ai-space-1);
  padding: var(--ai-space-2) var(--ai-space-3);
  font-size: var(--ai-font-size-md);
  font-weight: var(--ai-font-weight-medium);
  color: var(--ai-text-primary);
}
.published-panel-name-text {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.published-panel-name .current-home-tag {
  flex-shrink: 0;
}
.published-panel-name .set-home-btn {
  position: absolute;
  right: var(--ai-space-2);
  top: 50%;
  transform: translateY(-50%);
  padding: 2px var(--ai-space-1);
  background: var(--ai-bg-card);
  border-radius: var(--ai-radius-sm);
  opacity: 0;
  transition: opacity var(--ai-motion-base) var(--ai-ease-standard);
}
.published-panel-item:hover .set-home-btn {
  opacity: 1;
}
.stat-card {
  border-radius: var(--ai-radius-md);
}
.stat-card :deep(.el-card__body) {
  padding: var(--ai-space-5);
}
.stat-content {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.stat-info {
  flex: 1;
}
.stat-value {
  font-size: 28px;
  font-weight: var(--ai-font-weight-heavy);
  color: var(--ai-text-primary);
  line-height: var(--ai-line-height-tight);
}
.stat-label {
  font-size: var(--ai-font-size-md);
  color: var(--ai-text-secondary);
  margin-top: var(--ai-space-1);
}
@media (max-width: 767.98px) {
  .published-panel-grid {
    grid-template-columns: 1fr;
  }
  .published-panel-name .set-home-btn {
    position: static;
    transform: none;
    opacity: 1;
    flex-shrink: 0;
  }
}
</style>
